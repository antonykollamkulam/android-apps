package app.sightline.core.search

import app.sightline.core.geo.LatLon
import app.sightline.core.geo.inverseGeodesic
import java.text.Normalizer
import kotlin.math.min

enum class PlaceKind(val label: String) {
    HOME("Home"),
    PEAK("Peak"),
    PLACE("Place"),
    VIEWPOINT("Viewpoint"),
    WATER("Water"),
    PIN("Pin"),
}

data class IndexedPlace(
    val id: String,
    val name: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double? = null,
    val kind: PlaceKind = PlaceKind.PLACE,
    val source: String = "offline",
    val prominenceM: Double? = null,
    val isFavorite: Boolean = false,
    val isHome: Boolean = false,
    val visited: Boolean = false,
    val wikipedia: String? = null,
)

data class SearchHit(
    val place: IndexedPlace,
    val score: Double,
    val distanceM: Double?,
    val bearingDeg: Double?,
)

object FuzzySearch {
    private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{Nd} ]+")
    private val MULTI_SPACE = Regex("\\s+")

    /** Normalize diacritics, case, and South-Indian / general vowel spelling variants. */
    fun fold(raw: String): String {
        return Normalizer.normalize(raw, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase()
            .replace(NON_ALNUM, " ")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    /**
     * Phonetic skeleton that makes spelling variants like "Pezhathamavu" / "Pezhathumavu" /
     * "Poonjar" / "Punjar" / "Illikal" / "Illikkal" match cleanly even with typos or voice dictation!
     */
    fun phonetic(raw: String): String {
        val f = fold(raw).replace(" ", "")
        if (f.isEmpty()) return ""
        val sb = StringBuilder(f.length)
        var i = 0
        while (i < f.length) {
            val c = f[i]
            // Collapse common transliteration digraphs (zh/th/ph/kh/bh/dh/gh)
            val mapped = when {
                c == 'h' && sb.isNotEmpty() && sb.last() in "zptkbgdc" -> null
                c in "aeiou" && sb.isNotEmpty() -> 'a' // normalize interior vowels so a/u/e/o swap easily
                c == 'y' -> 'i'
                c == 'w' -> 'v'
                else -> c
            }
            // Collapse doubled consonants/vowels AFTER mapping (so oo/ee/uu/ll/kk all collapse!)
            if (mapped != null && (sb.isEmpty() || sb.last() != mapped)) {
                sb.append(mapped)
            }
            i++
        }
        return sb.toString()
    }

    fun editDistance(a: String, b: String, maxLimit: Int = 4): Int {
        if (a == b) return 0
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > maxLimit) return maxLimit + 1
        var prev = IntArray(lb + 1) { it }
        var curr = IntArray(lb + 1)
        for (i in 1..la) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..lb) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxLimit) return maxLimit + 1
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[lb]
    }

    /**
     * Rank [places] against [query] with prefix, word-boundary, substring, phonetic,
     * and typo-tolerant scoring, gently boosted by proximity to [observer] and Home/Pin priority.
     */
    fun search(
        query: String,
        places: List<IndexedPlace>,
        observer: LatLon?,
        limit: Int = 40,
    ): List<SearchHit> {
        val rawTrimmed = query.trim()
        val qFold = fold(rawTrimmed)
        val qPhon = phonetic(rawTrimmed)
        val results = ArrayList<SearchHit>()

        for (place in places) {
            val geo = observer?.let { inverseGeodesic(it, LatLon(place.latitude, place.longitude)) }
            val distM = geo?.distanceM?.takeIf { it.isFinite() }
            val bearing = geo?.bearingDeg?.takeIf { it.isFinite() }
            val safeElev = place.elevationM?.takeIf { it.isFinite() } ?: 0.0

            if (rawTrimmed.isEmpty()) {
                val baseScore = when {
                    place.isHome -> 1000.0
                    place.isFavorite -> 700.0
                    place.kind == PlaceKind.PIN -> 550.0
                    place.kind == PlaceKind.PEAK -> 300.0 + safeElev * 0.05
                    else -> 200.0
                } - ((distM ?: 50_000.0) / 1000.0) * 1.5
                results += SearchHit(place, baseScore, distM, bearing)
                continue
            }
            if (qFold.isEmpty()) continue

            val nameFold = fold(place.name)
            val subFold = fold(place.subtitle)
            val namePhon = phonetic(place.name)
            val nameWords = nameFold.split(' ')
            var matchScore = 0.0

            when {
                nameFold == qFold -> matchScore = 100.0
                nameFold.startsWith(qFold) -> matchScore = 88.0
                nameWords.any { it.startsWith(qFold) } -> matchScore = 76.0
                nameFold.contains(qFold) -> matchScore = 64.0
                qPhon.length >= 3 && namePhon.startsWith(qPhon) -> matchScore = 72.0
                qPhon.length >= 3 && namePhon.contains(qPhon) -> matchScore = 58.0
                subFold.contains(qFold) -> matchScore = 44.0
                qFold.length >= 4 -> {
                    val prefixLen = min(nameFold.length, qFold.length + 1)
                    var best = editDistance(qFold, nameFold.substring(0, prefixLen), maxLimit = 2)
                    if (best > 1) {
                        for (w in nameWords) {
                            if (w.length >= 3) {
                                val wl = min(w.length, qFold.length + 1)
                                best = min(best, editDistance(qFold, w.substring(0, wl), maxLimit = 2))
                            }
                        }
                    }
                    if (best > 1 && qPhon.length >= 3) {
                        val pLen = min(namePhon.length, qPhon.length + 1)
                        best = min(best, editDistance(qPhon, namePhon.substring(0, pLen), maxLimit = 2))
                    }
                    if (best <= 2) matchScore = 50.0 - best * 12.0
                }
            }

            // Also match special shortcut words like "home"
            if (matchScore == 0.0 && place.isHome && ("home".startsWith(qFold) || qFold == "my home")) {
                matchScore = 95.0
            }

            if (matchScore > 0.0) {
                if (place.isHome) matchScore += 22.0
                if (place.isFavorite) matchScore += 10.0
                if (place.kind == PlaceKind.PIN) matchScore += 6.0
                if (place.kind == PlaceKind.PEAK) matchScore += 4.0
                // Gentle proximity bonus (closer places win ties)
                if (distM != null) {
                    matchScore += (15.0 / (1.0 + distM / 15_000.0))
                }
                results += SearchHit(place, matchScore, distM, bearing)
            }
        }

        return results.sortedByDescending { it.score }.take(limit)
    }
}

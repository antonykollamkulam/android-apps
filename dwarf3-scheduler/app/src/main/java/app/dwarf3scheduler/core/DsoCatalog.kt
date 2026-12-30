package app.dwarf3scheduler.core

import org.json.JSONArray
import java.io.InputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DsoEntry(
    val designation: String,
    val displayName: String,
    val friendlyName: String,
    val alternateNames: String,
    val raHours: Double,
    val decDeg: Double,
    val raHms: String,
    val decDms: String,
    val type: String,
    val typeCategory: String,
    val constellation: String,
    val magnitude: Double?,
    val size: String,
    val sizeMaxArcmin: Double,
    val showcase: Boolean
)

object DsoCatalogParser {
    val COMMON_ALIASES: Map<String, String> = mapOf(
        "rosette" to "NGC 2237",
        "rosetta" to "NGC 2237",
        "rosette nebula" to "NGC 2237",
        "rosetta nebula" to "NGC 2237",
        "caldwell 49" to "NGC 2237",
        "c49" to "NGC 2237",
        "c 49" to "NGC 2237",
        "christmas tree" to "NGC 2264",
        "christmas tree cluster" to "NGC 2264",
        "christmas tree nebula" to "NGC 2264",
        "cone nebula" to "NGC 2264",
        "cone" to "NGC 2264",
        "fox fur" to "NGC 2264",
        "andromeda" to "M 31",
        "andromeda galaxy" to "M 31",
        "pleiades" to "M 45",
        "seven sisters" to "M 45",
        "subaru" to "M 45",
        "orion" to "M 42",
        "orion nebula" to "M 42",
        "great orion nebula" to "M 42",
        "running man" to "NGC 1977",
        "horsehead" to "IC 434",
        "horsehead nebula" to "IC 434",
        "flame nebula" to "NGC 2024",
        "flame" to "NGC 2024",
        "crab" to "M 1",
        "crab nebula" to "M 1",
        "lagoon" to "M 8",
        "lagoon nebula" to "M 8",
        "trifid" to "M 20",
        "trifid nebula" to "M 20",
        "eagle" to "M 16",
        "eagle nebula" to "M 16",
        "pillars of creation" to "M 16",
        "omega nebula" to "M 17",
        "swan nebula" to "M 17",
        "triangulum" to "M 33",
        "triangulum galaxy" to "M 33",
        "whirlpool" to "M 51",
        "whirlpool galaxy" to "M 51",
        "pinwheel" to "M 101",
        "pinwheel galaxy" to "M 101",
        "sombrero" to "M 104",
        "sombrero galaxy" to "M 104",
        "bode" to "M 81",
        "bodes galaxy" to "M 81",
        "bode's galaxy" to "M 81",
        "cigar" to "M 82",
        "cigar galaxy" to "M 82",
        "ring" to "M 57",
        "ring nebula" to "M 57",
        "dumbbell" to "M 27",
        "dumbbell nebula" to "M 27",
        "hercules" to "M 13",
        "hercules cluster" to "M 13",
        "great globular" to "M 13",
        "sunflower" to "M 63",
        "sunflower galaxy" to "M 63",
        "black eye" to "M 64",
        "black eye galaxy" to "M 64",
        "owl nebula" to "M 97",
        "owl" to "M 97",
        "leo triplet" to "M 65",
        "hamburger galaxy" to "NGC 3628",
        "heart" to "IC 1805",
        "heart nebula" to "IC 1805",
        "soul" to "IC 1848",
        "soul nebula" to "IC 1848",
        "california" to "NGC 1499",
        "california nebula" to "NGC 1499",
        "north america" to "NGC 7000",
        "north america nebula" to "NGC 7000",
        "north american nebula" to "NGC 7000",
        "pelican" to "IC 5070",
        "pelican nebula" to "IC 5070",
        "veil" to "NGC 6992",
        "eastern veil" to "NGC 6992",
        "western veil" to "NGC 6960",
        "witch's broom" to "NGC 6960",
        "witches broom" to "NGC 6960",
        "pacman" to "NGC 281",
        "pacman nebula" to "NGC 281",
        "bubble" to "NGC 7635",
        "bubble nebula" to "NGC 7635",
        "wizard" to "NGC 7380",
        "wizard nebula" to "NGC 7380",
        "elephant trunk" to "IC 1396",
        "elephant's trunk" to "IC 1396",
        "carina" to "NGC 3372",
        "eta carinae" to "NGC 3372",
        "carina nebula" to "NGC 3372",
        "tarantula" to "NGC 2070",
        "tarantula nebula" to "NGC 2070",
        "omega centauri" to "NGC 5139",
        "sculptor" to "NGC 253",
        "sculptor galaxy" to "NGC 253",
        "helix" to "NGC 7293",
        "helix nebula" to "NGC 7293",
        "flaming star" to "IC 405",
        "flaming star nebula" to "IC 405",
        "tadpole" to "IC 410",
        "tadpole nebula" to "IC 410",
        "jellyfish" to "IC 443",
        "jellyfish nebula" to "IC 443",
        "monkey head" to "NGC 2174",
        "monkey head nebula" to "NGC 2174",
        "thor's helmet" to "NGC 2359",
        "thors helmet" to "NGC 2359",
        "seagull" to "IC 2177",
        "seagull nebula" to "IC 2177",
        "witch head" to "IC 2118",
        "double cluster" to "NGC 869",
        "beehive" to "M 44",
        "beehive cluster" to "M 44",
        "centaurus a" to "NGC 5128",
        "iris" to "NGC 7023",
        "iris nebula" to "NGC 7023",
        "cocoon" to "IC 5146",
        "cocoon nebula" to "IC 5146",
        "crescent" to "NGC 6888",
        "crescent nebula" to "NGC 6888",
        "tulip" to "SH2-101",
        "cave nebula" to "C 9",
        "shark nebula" to "LDN 1235"
    )

    val SHOWCASE_DESIGNATIONS: Set<String> = setOf(
        "M 31", "M 33", "M 42", "M 45", "M 1", "M 8", "M 13", "M 16", "M 17", "M 20",
        "M 27", "M 44", "M 51", "M 57", "M 63", "M 64", "M 65", "M 81", "M 82", "M 97",
        "M 101", "M 104", "NGC 2237", "NGC 2264", "IC 434", "NGC 2024", "NGC 1499",
        "IC 1805", "IC 1848", "NGC 7000", "IC 5070", "NGC 6992", "NGC 6960", "NGC 281",
        "NGC 7635", "NGC 7380", "IC 1396", "NGC 3372", "NGC 253", "NGC 7293", "NGC 2174",
        "IC 443", "IC 405", "IC 2177", "NGC 2359", "NGC 869", "NGC 5128", "NGC 5139",
        "NGC 6888", "NGC 7023"
    )

    private val raRe = Regex("""^\s*(\d+(?:\.\d+)?)\s*[h:]\s*(\d+(?:\.\d+)?)?\s*[m:]?\s*(\d+(?:\.\d+)?)?\s*s?\s*$""", RegexOption.IGNORE_CASE)
    private val decRe = Regex("""^\s*([+-]?)\s*(\d+(?:\.\d+)?)\s*[°d:]\s*(\d+(?:\.\d+)?)?\s*['′m:]?\s*(\d+(?:\.\d+)?)?\s*["″s]?\s*$""", RegexOption.IGNORE_CASE)
    private val numRe = Regex("""\d+(?:\.\d+)?""")
    private val normDesigRe = Regex("""^([A-Z]+)\s*[- ]?\s*0*(\d+[A-Z]?)$""")

    fun parseRaHours(raStr: String?): Double? {
        val s = raStr?.trim() ?: return null
        if (s.isEmpty()) return null
        raRe.matchEntire(s)?.let { m ->
            val h = m.groupValues[1].toDouble()
            val mi = m.groupValues[2].toDoubleOrNull() ?: 0.0
            val sec = m.groupValues[3].toDoubleOrNull() ?: 0.0
            return ((h + mi / 60.0 + sec / 3600.0) % 24.0 + 24.0) % 24.0
        }
        return s.toDoubleOrNull()?.let { ((it % 24.0) + 24.0) % 24.0 }
    }

    fun parseDecDeg(decStr: String?): Double? {
        val s = decStr?.trim() ?: return null
        if (s.isEmpty()) return null
        val clean = s.replace("−", "-").replace("–", "-")
        decRe.matchEntire(clean)?.let { m ->
            val sign = if (m.groupValues[1] == "-") -1.0 else 1.0
            val d = m.groupValues[2].toDouble()
            val mi = m.groupValues[3].toDoubleOrNull() ?: 0.0
            val sec = m.groupValues[4].toDoubleOrNull() ?: 0.0
            return max(-90.0, min(90.0, sign * (d + mi / 60.0 + sec / 3600.0)))
        }
        return clean.toDoubleOrNull()?.let { max(-90.0, min(90.0, it)) }
    }

    fun formatRaHms(raHours: Double): String {
        val wrapped = ((raHours % 24.0) + 24.0) % 24.0
        val totalTenths = (wrapped * 36000.0).roundToInt() % (24 * 36000)
        val h = totalTenths / 36000
        val rem = totalTenths % 36000
        val m = rem / 600
        val s = (rem % 600) / 10.0
        return String.format(Locale.US, "%02dh %02dm %04.1fs", h, m, s)
    }

    fun formatDecDms(decDeg: Double): String {
        val sign = if (decDeg >= 0) "+" else "-"
        val totalSec = (abs(decDeg) * 3600.0).roundToInt()
        val d = totalSec / 3600
        val rem = totalSec % 3600
        val m = rem / 60
        val s = rem % 60
        return String.format(Locale.US, "%s%02d° %02d′ %02d″", sign, d, m, s)
    }

    fun parseSizeArcmin(sizeStr: String?): Double {
        if (sizeStr.isNullOrBlank()) return 0.0
        return numRe.findAll(sizeStr).mapNotNull { it.value.toDoubleOrNull() }.maxOrNull() ?: 0.0
    }

    fun normalizeDesignation(raw: String): String {
        val s = raw.trim().uppercase()
        val m = normDesigRe.matchEntire(s) ?: return s
        val prefix = m.groupValues[1]
        val num = m.groupValues[2]
        return if (prefix == "SH") "SH2-$num" else "$prefix $num"
    }

    fun buildFriendlyName(designation: String, displayName: String, alternateNames: String): String {
        if (" - " in displayName) {
            val common = displayName.substringAfter(" - ").split(",").firstOrNull()?.trim().orEmpty()
            if (common.isNotEmpty() && !common.equals(designation, ignoreCase = true)) {
                return "$common ($designation)"
            }
        }
        val firstAlt = alternateNames.split(",").firstOrNull()?.trim().orEmpty()
        if (firstAlt.isNotEmpty() && !firstAlt.equals(designation, ignoreCase = true)) {
            return "$firstAlt ($designation)"
        }
        return designation
    }

    fun builtinExtras(): List<DsoEntry> {
        data class RawExtra(
            val designation: String,
            val displayName: String,
            val alternateNames: String,
            val ra: String,
            val dec: String,
            val type: String,
            val typeCategory: String,
            val constellation: String,
            val magnitude: Double?,
            val size: String
        )
        val raw = listOf(
            RawExtra("NGC 2237", "NGC 2237 - Rosette Nebula", "Rosette Nebula, Rosetta, C 49, Caldwell 49, NGC 2244", "6h 31m 55s", "+04° 56' 34\"", "HII Emission Nebula", "nebulae", "Monoceros", 6.0, "80'x60'"),
            RawExtra("NGC 2264", "NGC 2264 - Christmas Tree & Cone Nebula", "Christmas Tree Cluster, Cone Nebula, Fox Fur Nebula", "6h 40m 58s", "+09° 53' 44\"", "HII Emission Nebula & Cluster", "nebulae", "Monoceros", 3.9, "40'x20'"),
            RawExtra("IC 434", "IC 434 - Horsehead Nebula", "Horsehead Nebula, Barnard 33", "5h 40m 59s", "-02° 27' 30\"", "HII Emission Nebula", "nebulae", "Orion", 7.3, "60'x10'"),
            RawExtra("NGC 2024", "NGC 2024 - Flame Nebula", "Flame Nebula", "5h 41m 43s", "-01° 50' 30\"", "HII Emission Nebula", "nebulae", "Orion", 7.2, "30'x30'"),
            RawExtra("IC 2177", "IC 2177 - Seagull Nebula", "Seagull Nebula", "7h 04m 25s", "-10° 27' 18\"", "HII Emission Nebula", "nebulae", "Monoceros", 7.0, "120'x40'"),
            RawExtra("NGC 2359", "NGC 2359 - Thor's Helmet", "Thor's Helmet, Duck Nebula", "7h 18m 30s", "-13° 13' 48\"", "HII Emission Nebula", "nebulae", "Canis Major", 11.4, "10'x8'"),
            RawExtra("NGC 2174", "NGC 2174 - Monkey Head Nebula", "Monkey Head Nebula, NGC 2175", "6h 09m 40s", "+20° 30' 00\"", "HII Emission Nebula", "nebulae", "Orion", 6.8, "40'x30'"),
            RawExtra("IC 443", "IC 443 - Jellyfish Nebula", "Jellyfish Nebula", "6h 16m 58s", "+22° 34' 00\"", "Supernova Remnant", "nebulae", "Gemini", 12.0, "50'x40'"),
            RawExtra("IC 405", "IC 405 - Flaming Star Nebula", "Flaming Star Nebula, C 31", "5h 16m 12s", "+34° 16' 00\"", "HII Emission Nebula", "nebulae", "Auriga", 6.0, "37'x19'")
        )
        return raw.map { r ->
            val raH = parseRaHours(r.ra)!!
            val decD = parseDecDeg(r.dec)!!
            DsoEntry(
                designation = r.designation,
                displayName = r.displayName,
                friendlyName = buildFriendlyName(r.designation, r.displayName, r.alternateNames),
                alternateNames = r.alternateNames,
                raHours = raH,
                decDeg = decD,
                raHms = formatRaHms(raH),
                decDms = formatDecDms(decD),
                type = r.type,
                typeCategory = r.typeCategory,
                constellation = r.constellation,
                magnitude = r.magnitude,
                size = r.size,
                sizeMaxArcmin = parseSizeArcmin(r.size),
                showcase = true
            )
        }
    }
}

class DsoCatalog(val entries: List<DsoEntry>) {
    private val byDesig: Map<String, DsoEntry> = buildMap {
        for (e in this@DsoCatalog.entries) {
            put(e.designation.uppercase(), e)
            put(e.designation.uppercase().replace(" ", ""), e)
        }
    }

    private val parenRe = Regex("""\(([^)]+)\)""")
    private val desigRe = Regex("""\b(M|NGC|IC|C|SH2)\s*[- ]?\s*(\d+[A-Z]?)\b""", RegexOption.IGNORE_CASE)
    private val stripWordsRe = Regex("""\b(the|nebula|galaxy|cluster|star|object)\b""")

    fun getByDesignation(raw: String): DsoEntry? {
        val norm = DsoCatalogParser.normalizeDesignation(raw)
        return byDesig[norm] ?: byDesig[norm.replace(" ", "")]
    }

    fun resolve(query: String?): Pair<DsoEntry?, Double> {
        val qClean = query?.trim().orEmpty()
        if (qClean.isEmpty()) return null to 0.0

        // 1. Direct designation
        getByDesignation(qClean)?.let { return it to 1.0 }

        // 2. Parenthetical designation e.g. "Andromeda (M31)"
        for (m in parenRe.findAll(qClean)) {
            getByDesignation(m.groupValues[1])?.let { return it to 1.0 }
        }

        // 3. Direct designation anywhere in string
        for (m in desigRe.findAll(qClean)) {
            getByDesignation("${m.groupValues[1]} ${m.groupValues[2]}")?.let { return it to 1.0 }
        }

        // 4. Exact alias match
        val qNoParen = parenRe.replace(qClean, "").trim().lowercase()
        for (cand in listOf(qNoParen, qClean.lowercase())) {
            DsoCatalogParser.COMMON_ALIASES[cand]?.let { target ->
                getByDesignation(target)?.let { return it to 0.99 }
            }
            val stripped = stripWordsRe.replace(cand, "").replace(Regex("""\s+"""), " ").trim()
            DsoCatalogParser.COMMON_ALIASES[stripped]?.let { target ->
                getByDesignation(target)?.let { return it to 0.97 }
            }
        }

        // 5. Word-boundary substring match on common aliases (longest alias wins)
        var bestAliasLen = 0
        var bestAliasHit: DsoEntry? = null
        for ((alias, targetDesig) in DsoCatalogParser.COMMON_ALIASES) {
            if (alias.length >= 4) {
                val re = Regex("""\b${Regex.escape(alias)}\b""")
                if (re.containsMatchIn(qNoParen) && alias.length > bestAliasLen) {
                    getByDesignation(targetDesig)?.let {
                        bestAliasLen = alias.length
                        bestAliasHit = it
                    }
                }
            }
        }
        if (bestAliasHit != null) return bestAliasHit to 0.95

        // 6. Substring match against catalog displayName & alternateNames
        if (qNoParen.length >= 3) {
            val hits = entries.filter { e ->
                qNoParen in e.displayName.lowercase() || qNoParen in e.alternateNames.lowercase()
            }
            if (hits.isNotEmpty()) {
                val best = hits.maxBy { if (it.showcase) 1 else 0 }
                return best to 0.88
            }
        }

        // 7. Fuzzy similarity against common aliases (Levenshtein ratio)
        var bestFuzzyScore = 0.0
        var bestFuzzyHit: DsoEntry? = null
        for ((alias, targetDesig) in DsoCatalogParser.COMMON_ALIASES) {
            val score = similarityRatio(qNoParen, alias)
            if (score > bestFuzzyScore && score >= 0.78) {
                getByDesignation(targetDesig)?.let {
                    bestFuzzyScore = score
                    bestFuzzyHit = it
                }
            }
        }
        if (bestFuzzyHit != null) return bestFuzzyHit to min(0.89, bestFuzzyScore)

        return null to 0.0
    }

    fun search(query: String, limit: Int = 20): List<DsoEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries.filter { it.showcase }.take(limit)
        val exact = resolve(query).first
        val matches = entries.filter { e ->
            q in e.designation.lowercase() ||
                q in e.displayName.lowercase() ||
                q in e.alternateNames.lowercase() ||
                q in e.constellation.lowercase()
        }.sortedByDescending { if (it.showcase) 1 else 0 }
        val result = LinkedHashSet<DsoEntry>()
        if (exact != null) result.add(exact)
        for (m in matches) {
            if (result.size >= limit) break
            result.add(m)
        }
        return result.toList()
    }

    private fun similarityRatio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(a, b)
        return 1.0 - dist.toDouble() / maxLen.toDouble()
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    companion object {
        fun fromJsonString(jsonStr: String): DsoCatalog {
            val map = LinkedHashMap<String, DsoEntry>()
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val desigRaw = obj.optString("designation", "").trim()
                if (desigRaw.isEmpty()) continue
                val desig = DsoCatalogParser.normalizeDesignation(desigRaw)
                val raH = DsoCatalogParser.parseRaHours(obj.optString("ra", "")) ?: continue
                val decD = DsoCatalogParser.parseDecDeg(obj.optString("dec", "")) ?: continue
                val disp = obj.optString("displayName", desig)
                val alt = obj.optString("alternateNames", "")
                val mag = if (obj.isNull("magnitude")) null else obj.optDouble("magnitude").takeIf { !it.isNaN() }
                val sizeStr = obj.optString("size", "")
                val entry = DsoEntry(
                    designation = desig,
                    displayName = disp,
                    friendlyName = DsoCatalogParser.buildFriendlyName(desig, disp, alt),
                    alternateNames = alt,
                    raHours = raH,
                    decDeg = decD,
                    raHms = DsoCatalogParser.formatRaHms(raH),
                    decDms = DsoCatalogParser.formatDecDms(decD),
                    type = obj.optString("type", ""),
                    typeCategory = obj.optString("typeCategory", ""),
                    constellation = obj.optString("constellation", ""),
                    magnitude = mag,
                    size = sizeStr,
                    sizeMaxArcmin = DsoCatalogParser.parseSizeArcmin(sizeStr),
                    showcase = desig in DsoCatalogParser.SHOWCASE_DESIGNATIONS
                )
                map[desig] = entry
            }
            // Built-in extras override / supplement catalog (matches Python catalog.py)
            for (extra in DsoCatalogParser.builtinExtras()) {
                map[extra.designation] = extra
            }
            return DsoCatalog(map.values.toList())
        }

        fun fromStream(input: InputStream): DsoCatalog {
            return fromJsonString(input.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
    }
}

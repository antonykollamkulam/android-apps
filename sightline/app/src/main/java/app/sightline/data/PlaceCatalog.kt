package app.sightline.data

import android.content.Context
import app.sightline.core.dem.ElevationSource
import app.sightline.core.geo.Canon
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Unified offline + dynamically cached place & peak catalog.
 * Loads bundled Central Kerala curated places, OSM places/peaks, AND any locally cached
 * worldwide Overpass OSM packs downloaded as the user travels!
 */
class PlaceCatalog(private val context: Context) {

    fun loadBundled(dem: ElevationSource?): List<IndexedPlace> {
        val list = ArrayList<IndexedPlace>(256)
        val seenByName = HashMap<String, MutableList<Pair<Double, Double>>>()
        val seenIds = HashSet<String>()
        var idSeq = 0

        fun addUnique(p: IndexedPlace) {
            if (!p.latitude.isFinite() || !p.longitude.isFinite()) return
            val normName = p.name.trim().lowercase()
            if (normName.isBlank()) return
            val existingCoords = seenByName[normName]
            if (existingCoords != null && existingCoords.any { (la, lo) ->
                    kotlin.math.abs(la - p.latitude) < 0.0025 && kotlin.math.abs(lo - p.longitude) < 0.0025
                }
            ) {
                return
            }
            seenByName.getOrPut(normName) { ArrayList(2) }.add(p.latitude to p.longitude)
            val safeId = if (seenIds.add(p.id)) p.id else "${p.id}-${++idSeq}".also { seenIds.add(it) }
            val safeElev = p.elevationM?.takeIf { it.isFinite() }
            val safeProm = p.prominenceM?.takeIf { it.isFinite() }
            list += p.copy(id = safeId, elevationM = safeElev, prominenceM = safeProm)
        }

        // Canonical Illikkal Kallu peak (with published summit height)
        addUnique(
            IndexedPlace(
                id = "canon-illikkal",
                name = "Illikkal Kallu",
                subtitle = "Peak · Kottayam, Kerala",
                latitude = Canon.ILLIKKAL_LAT,
                longitude = Canon.ILLIKKAL_LON,
                elevationM = Canon.ILLIKKAL_PUBLISHED_M,
                kind = PlaceKind.PEAK,
                source = "curated",
                prominenceM = 340.0,
            )
        )

        // 1. Curated places (per-element fault tolerance)
        runCatching {
            val raw = context.assets.open("places/curated.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    val lat = o.optDouble("lat", Double.NaN)
                    val lon = o.optDouble("lon", Double.NaN)
                    val name = o.optCleanString("name") ?: return@runCatching
                    if (!lat.isFinite() || !lon.isFinite()) return@runCatching
                    val subtitle = o.optCleanString("subtitle").orEmpty()
                    val kindStr = (o.optCleanString("kind") ?: "place").lowercase()
                    val kind = when (kindStr) {
                        "peak" -> PlaceKind.PEAK
                        "viewpoint" -> PlaceKind.VIEWPOINT
                        "water" -> PlaceKind.WATER
                        else -> PlaceKind.PLACE
                    }
                    val elev = o.optFiniteDouble("ele") ?: dem?.sample(lat, lon)
                    addUnique(IndexedPlace("curated-$i", name, subtitle, lat, lon, elev, kind, "curated"))
                }
            }
        }

        // 2. Bundled OSM elements
        runCatching {
            val raw = context.assets.open("places/osm.json").bufferedReader().use { it.readText() }
            parseOsmJson(raw, dem, "offline-osm").forEach(::addUnique)
        }

        // 3. Cached worldwide Overpass packs from disk
        val cacheDir = File(context.filesDir, "osm_cache")
        if (cacheDir.isDirectory) {
            cacheDir.listFiles { f -> f.extension == "json" }?.forEach { file ->
                runCatching {
                    parseOsmJson(file.readText(), dem, "cached-osm").forEach(::addUnique)
                }
            }
        }

        return list
    }

    companion object {
        private fun JSONObject.optCleanString(key: String): String? {
            if (isNull(key)) return null
            return optString(key, "").trim().takeIf { it.isNotEmpty() }
        }

        private fun JSONObject.optFiniteDouble(key: String): Double? {
            if (isNull(key)) return null
            val v = optDouble(key, Double.NaN)
            return v.takeIf { it.isFinite() }
        }

        fun parseOsmJson(rawJson: String, dem: ElevationSource?, source: String): List<IndexedPlace> {
            val result = ArrayList<IndexedPlace>()
            val root = JSONObject(rawJson)
            val elements = root.optJSONArray("elements") ?: return result
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val name = tags.optCleanString("name:en")
                    ?: tags.optCleanString("name")
                    ?: continue
                val lat = el.optFiniteDouble("lat") ?: el.optJSONObject("center")?.optFiniteDouble("lat") ?: continue
                val lon = el.optFiniteDouble("lon") ?: el.optJSONObject("center")?.optFiniteDouble("lon") ?: continue

                val natural = tags.optCleanString("natural").orEmpty()
                val placeTag = tags.optCleanString("place").orEmpty()
                val tourism = tags.optCleanString("tourism").orEmpty()
                val waterway = tags.optCleanString("waterway").orEmpty()

                val kind = when {
                    natural == "peak" || natural == "volcano" || natural == "saddle" -> PlaceKind.PEAK
                    tourism == "viewpoint" -> PlaceKind.VIEWPOINT
                    natural == "water" || waterway == "waterfall" -> PlaceKind.WATER
                    else -> PlaceKind.PLACE
                }

                val eleTag = tags.optCleanString("ele")?.replace("m", "", ignoreCase = true)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
                val elev = eleTag ?: dem?.sample(lat, lon)
                val prom = tags.optCleanString("prominence")?.replace("m", "", ignoreCase = true)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

                val typeLabel = when {
                    natural == "peak" -> "Peak"
                    natural == "volcano" -> "Volcano"
                    natural == "saddle" -> "Pass"
                    tourism == "viewpoint" -> "Viewpoint"
                    waterway == "waterfall" -> "Waterfall"
                    natural == "water" -> "Lake"
                    placeTag.isNotBlank() -> placeTag.replaceFirstChar { it.uppercase() }
                    else -> "Place"
                }
                val district = tags.optCleanString("is_in:district")?.replaceFirstChar { it.uppercase() }
                val subtitle = if (district != null) "$typeLabel · $district" else typeLabel
                val wiki = tags.optCleanString("wikipedia")
                val osmId = el.optLong("id", -1L)
                val id = if (osmId > 0) "osm-$osmId" else "osm-$source-$i"

                result += IndexedPlace(
                    id = id,
                    name = name,
                    subtitle = subtitle,
                    latitude = lat,
                    longitude = lon,
                    elevationM = elev,
                    kind = kind,
                    source = source,
                    prominenceM = prom,
                    wikipedia = wiki,
                )
            }
            return result
        }
    }
}

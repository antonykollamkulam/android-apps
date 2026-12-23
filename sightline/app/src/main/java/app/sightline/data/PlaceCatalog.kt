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
        val seen = HashSet<String>()

        fun addUnique(p: IndexedPlace) {
            val key = "${p.name.lowercase()}_${(p.latitude * 1000).toInt()}_${(p.longitude * 1000).toInt()}"
            if (seen.add(key)) list += p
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

        // 1. Curated places
        runCatching {
            val raw = context.assets.open("places/curated.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val lat = o.getDouble("lat")
                val lon = o.getDouble("lon")
                val name = o.getString("name")
                val subtitle = o.optString("subtitle", "")
                val kindStr = o.optString("kind", "place").lowercase()
                val kind = when (kindStr) {
                    "peak" -> PlaceKind.PEAK
                    "viewpoint" -> PlaceKind.VIEWPOINT
                    "water" -> PlaceKind.WATER
                    else -> PlaceKind.PLACE
                }
                val elev = if (o.has("ele")) o.optDouble("ele") else dem?.sample(lat, lon)
                addUnique(IndexedPlace("curated-$i", name, subtitle, lat, lon, elev, kind, "curated"))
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
        fun parseOsmJson(rawJson: String, dem: ElevationSource?, source: String): List<IndexedPlace> {
            val result = ArrayList<IndexedPlace>()
            val root = JSONObject(rawJson)
            val elements = root.optJSONArray("elements") ?: return result
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val name = tags.optString("name:en").takeIf { it.isNotBlank() }
                    ?: tags.optString("name").takeIf { it.isNotBlank() }
                    ?: continue
                val lat = if (el.has("lat")) el.optDouble("lat") else el.optJSONObject("center")?.optDouble("lat") ?: Double.NaN
                val lon = if (el.has("lon")) el.optDouble("lon") else el.optJSONObject("center")?.optDouble("lon") ?: Double.NaN
                if (!lat.isFinite() || !lon.isFinite()) continue

                val natural = tags.optString("natural")
                val placeTag = tags.optString("place")
                val tourism = tags.optString("tourism")
                val waterway = tags.optString("waterway")

                val kind = when {
                    natural == "peak" || natural == "volcano" || natural == "saddle" -> PlaceKind.PEAK
                    tourism == "viewpoint" -> PlaceKind.VIEWPOINT
                    natural == "water" || waterway == "waterfall" -> PlaceKind.WATER
                    else -> PlaceKind.PLACE
                }

                val eleTag = tags.optString("ele").replace("m", "", ignoreCase = true).trim().toDoubleOrNull()
                val elev = eleTag ?: dem?.sample(lat, lon)
                val prom = tags.optString("prominence").replace("m", "", ignoreCase = true).trim().toDoubleOrNull()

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
                val district = tags.optString("is_in:district").takeIf { it.isNotBlank() }
                    ?.replaceFirstChar { it.uppercase() }
                val subtitle = if (district != null) "$typeLabel · $district" else typeLabel
                val wiki = tags.optString("wikipedia").takeIf { it.isNotBlank() }
                val id = "osm-${el.optLong("id", i.toLong())}"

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

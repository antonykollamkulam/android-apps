package app.sightline.net

import android.content.Context
import android.graphics.BitmapFactory
import app.sightline.core.dem.DemSet
import app.sightline.core.dem.TerrariumTile
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.data.PlaceCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.cos

data class GoogleSuggestion(
    val placeId: String,
    val primary: String,
    val secondary: String,
    val fullText: String,
)

/**
 * Hardened network services for Sightline v2.0:
 * - Worldwide AWS Mapzen Terrarium elevation tile downloader + persistent disk cache
 * - Worldwide Overpass OSM peaks/viewpoints/villages fetcher + persistent disk cache
 * - Nominatim global geocoding search
 * - Optional Google Places API autocomplete + details
 * - Short URL resolver for shared Google Maps links (maps.app.goo.gl)
 */
class SightlineNetwork(private val context: Context) {

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val demCacheDir = File(context.filesDir, "dem_cache").apply { mkdirs() }
    private val osmCacheDir = File(context.filesDir, "osm_cache").apply { mkdirs() }

    /** Load all previously cached worldwide Terrarium tiles from disk into [demSet] on app startup. */
    suspend fun hydrateCachedTerrariumTiles(demSet: DemSet): Int = withContext(Dispatchers.IO) {
        var loaded = 0
        demCacheDir.listFiles { f -> f.extension == "png" }?.forEach { file ->
            val parts = file.nameWithoutExtension.split('_')
            if (parts.size == 3) {
                val z = parts[0].toIntOrNull()
                val x = parts[1].toIntOrNull()
                val y = parts[2].toIntOrNull()
                if (z != null && x != null && y != null && !demSet.hasTerrariumTile(z, x, y)) {
                    decodeTerrariumPng(file, z, x, y)?.let {
                        demSet.addTerrariumTile(it)
                        loaded++
                    }
                }
            }
        }
        loaded
    }

    /**
     * Fetches and caches worldwide AWS Terrarium elevation tiles around (lat, lon) so PeakFinder
     * silhouettes, LOS, and raycasting work ANYWHERE on Earth!
     * At zoom 11, each 256x256 tile covers ~19 km x 19 km (~75 m/px); a 3x3 ring covers ~57 km!
     */
    suspend fun ensureTerrariumArea(
        lat: Double,
        lon: Double,
        demSet: DemSet,
        zoom: Int = 11,
        ringRadiusTiles: Int = 1,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val (cx, cy) = TerrariumTile.latLonToTile(lat, lon, zoom)
        val maxIdx = (1 shl zoom) - 1
        val coords = ArrayList<Pair<Int, Int>>()
        for (dx in -ringRadiusTiles..ringRadiusTiles) {
            for (dy in -ringRadiusTiles..ringRadiusTiles) {
                val tx = ((cx + dx) % (maxIdx + 1) + (maxIdx + 1)) % (maxIdx + 1)
                val ty = (cy + dy).coerceIn(0, maxIdx)
                coords += tx to ty
            }
        }

        var loadedCount = 0
        var totalBytes = 0L
        coords.forEachIndexed { idx, (tx, ty) ->
            val file = File(demCacheDir, "${zoom}_${tx}_${ty}.png")
            if (demSet.hasTerrariumTile(zoom, tx, ty)) {
                loadedCount++
                totalBytes += file.length()
                onProgress?.invoke(idx + 1, coords.size)
                return@forEachIndexed
            }

            val ok = if (file.exists() && file.length() > 200) {
                true
            } else {
                downloadTerrariumTile(zoom, tx, ty, file)
            }
            if (ok) {
                decodeTerrariumPng(file, zoom, tx, ty)?.let {
                    demSet.addTerrariumTile(it)
                    loadedCount++
                    totalBytes += file.length()
                }
            }
            onProgress?.invoke(idx + 1, coords.size)
        }
        loadedCount to totalBytes
    }

    private fun downloadTerrariumTile(z: Int, x: Int, y: Int, dest: File): Boolean {
        val url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$z/$x/$y.png"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Sightline/2.0 (Android AR Peak Finder)")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val bytes = resp.body?.bytes() ?: return false
                if (bytes.size < 100) return false
                dest.writeBytes(bytes)
                true
            }
        }.getOrDefault(false)
    }

    private fun decodeTerrariumPng(file: File, z: Int, x: Int, y: Int): TerrariumTile? = runCatching {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        if (bmp.width != 256 || bmp.height != 256) {
            bmp.recycle()
            return null
        }
        val pixels = IntArray(256 * 256)
        bmp.getPixels(pixels, 0, 256, 0, 0, 256, 256)
        bmp.recycle()
        val elevs = FloatArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            elevs[i] = TerrariumTile.decodeRgb(r, g, b)
        }
        TerrariumTile(z, x, y, elevs)
    }.getOrNull()

    /**
     * Fetches nearby peaks, saddles, viewpoints, lakes, waterfalls, and towns via Overpass API
     * and persists them to disk for offline use!
     */
    suspend fun fetchOverpassRegion(
        lat: Double,
        lon: Double,
        radiusKm: Int,
        demSet: DemSet,
    ): List<IndexedPlace> = withContext(Dispatchers.IO) {
        val key = "osm_${(lat * 10).toInt()}_${(lon * 10).toInt()}_${radiusKm}km.json"
        val cacheFile = File(osmCacheDir, key)
        if (cacheFile.exists() && System.currentTimeMillis() - cacheFile.lastModified() < 7 * 86_400_000L) {
            return@withContext runCatching {
                PlaceCatalog.parseOsmJson(cacheFile.readText(), demSet, "cached-osm")
            }.getOrDefault(emptyList())
        }

        val dLat = radiusKm / 111.32
        val dLon = radiusKm / (111.32 * cos(Math.toRadians(lat)).coerceAtLeast(0.1))
        val south = (lat - dLat).coerceIn(-89.0, 89.0)
        val north = (lat + dLat).coerceIn(-89.0, 89.0)
        val west = (lon - dLon).coerceIn(-180.0, 180.0)
        val east = (lon + dLon).coerceIn(-180.0, 180.0)

        val query = """
            [out:json][timeout:18];
            (
              node["natural"~"peak|volcano|saddle"]["name"]($south,$west,$north,$east);
              node["tourism"="viewpoint"]["name"]($south,$west,$north,$east);
              node["waterway"="waterfall"]["name"]($south,$west,$north,$east);
              node["place"~"city|town|village"]["name"]($south,$west,$north,$east);
            );
            out body 350;
        """.trimIndent()

        val req = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "Sightline/2.0 (Android AR Peak Finder)")
            .post("data=${URLEncoder.encode(query, "UTF-8")}".toRequestBody())
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                cacheFile.writeText(body)
                PlaceCatalog.parseOsmJson(body, demSet, "cached-osm")
            }
        }.getOrDefault(emptyList())
    }

    /** Online Nominatim search biased near the observer's current location. */
    suspend fun searchNominatim(query: String, biasLat: Double?, biasLon: Double?): List<IndexedPlace> =
        withContext(Dispatchers.IO) {
            if (query.trim().length < 2) return@withContext emptyList()
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val viewbox = if (biasLat != null && biasLon != null) {
                "&viewbox=${biasLon - 1.2},${biasLat + 1.2},${biasLon + 1.2},${biasLat - 1.2}&bounded=0"
            } else ""
            val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=8&q=$q$viewbox"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Sightline/2.0 (Android AR Peak Finder)")
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val arr = JSONArray(resp.body?.string() ?: "[]")
                    val list = ArrayList<IndexedPlace>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val lat = o.optString("lat").toDoubleOrNull() ?: continue
                        val lon = o.optString("lon").toDoubleOrNull() ?: continue
                        val display = o.optString("display_name")
                        val name = o.optString("name").takeIf { it.isNotBlank() }
                            ?: display.substringBefore(',').trim()
                        val sub = display.substringAfter(',', "").trim().take(65)
                        val type = o.optString("type")
                        val kind = when (type) {
                            "peak", "volcano", "saddle" -> PlaceKind.PEAK
                            "viewpoint" -> PlaceKind.VIEWPOINT
                            "water", "lake", "waterfall" -> PlaceKind.WATER
                            else -> PlaceKind.PLACE
                        }
                        list += IndexedPlace(
                            id = "nom-${o.optLong("place_id", i.toLong())}",
                            name = name,
                            subtitle = sub.ifBlank { type.replaceFirstChar { it.uppercase() } },
                            latitude = lat,
                            longitude = lon,
                            kind = kind,
                            source = "nominatim",
                        )
                    }
                    list
                }
            }.getOrDefault(emptyList())
        }

    /** Optional Google Places Autocomplete (stays hidden unless user enters their own API key in Settings). */
    suspend fun searchGooglePlaces(
        apiKey: String,
        query: String,
        biasLat: Double?,
        biasLon: Double?,
    ): List<GoogleSuggestion> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || query.trim().length < 2) return@withContext emptyList()
        val payload = JSONObject().apply {
            put("input", query.trim())
            if (biasLat != null && biasLon != null) {
                put(
                    "locationBias",
                    JSONObject().put(
                        "circle",
                        JSONObject()
                            .put("center", JSONObject().put("latitude", biasLat).put("longitude", biasLon))
                            .put("radius", 50_000.0)
                    )
                )
            }
        }
        val req = Request.Builder()
            .url("https://places.googleapis.com/v1/places:autocomplete")
            .header("X-Goog-Api-Key", apiKey.trim())
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody())
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val root = JSONObject(resp.body?.string() ?: "{}")
                val arr = root.optJSONArray("suggestions") ?: return@withContext emptyList()
                val list = ArrayList<GoogleSuggestion>()
                for (i in 0 until arr.length()) {
                    val pred = arr.optJSONObject(i)?.optJSONObject("placePrediction") ?: continue
                    val id = pred.optString("placeId").takeIf { it.isNotBlank() } ?: continue
                    val sf = pred.optJSONObject("structuredFormat")
                    val main = sf?.optJSONObject("mainText")?.optString("text")
                        ?: pred.optJSONObject("text")?.optString("text") ?: continue
                    val sec = sf?.optJSONObject("secondaryText")?.optString("text").orEmpty()
                    val full = pred.optJSONObject("text")?.optString("text") ?: "$main, $sec"
                    list += GoogleSuggestion(id, main, sec, full)
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchGooglePlaceDetails(apiKey: String, placeId: String): IndexedPlace? =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank() || placeId.isBlank()) return@withContext null
            val req = Request.Builder()
                .url("https://places.googleapis.com/v1/places/$placeId")
                .header("X-Goog-Api-Key", apiKey.trim())
                .header("X-Goog-FieldMask", "id,displayName,formattedAddress,location")
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val o = JSONObject(resp.body?.string() ?: "{}")
                    val loc = o.optJSONObject("location") ?: return@withContext null
                    val lat = loc.optDouble("latitude", Double.NaN)
                    val lon = loc.optDouble("longitude", Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite()) return@withContext null
                    val name = o.optJSONObject("displayName")?.optString("text") ?: "Place"
                    val addr = o.optString("formattedAddress", "")
                    IndexedPlace("g-$placeId", name, addr, lat, lon, kind = PlaceKind.PLACE, source = "google")
                }
            }.getOrNull()
        }

    /** Resolve short Google Maps redirect URLs (maps.app.goo.gl/...) to extract exact coordinates. */
    suspend fun resolveRedirectUrl(shortUrl: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(shortUrl)
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) Sightline/2.0")
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrNull()
    }

    /**
     * Downloads a compact offline flight corridor along great-circle [waypoints] using coarse z9
     * Terrarium tiles (~78 km/tile) so terrain & mountain ranges work 100% offline in Airplane Mode!
     */
    suspend fun downloadFlightCorridor(
        waypoints: List<app.sightline.core.geo.LatLon>,
        demSet: DemSet,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val zoom = 9
        val maxIdx = (1 shl zoom) - 1
        val uniqueTiles = LinkedHashSet<Pair<Int, Int>>()
        for (wp in waypoints) {
            val (cx, cy) = TerrariumTile.latLonToTile(wp.latitude, wp.longitude, zoom)
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = ((cx + dx) % (maxIdx + 1) + (maxIdx + 1)) % (maxIdx + 1)
                    val ty = (cy + dy).coerceIn(0, maxIdx)
                    uniqueTiles += tx to ty
                }
            }
        }
        val list = uniqueTiles.toList().take(36) // Keep compact (~3-6 MB total!)
        var loaded = 0
        var totalBytes = 0L
        list.forEachIndexed { idx, (tx, ty) ->
            val file = File(demCacheDir, "${zoom}_${tx}_${ty}.png")
            val ok = if (demSet.hasTerrariumTile(zoom, tx, ty)) {
                true
            } else if (file.exists() && file.length() > 200) {
                true
            } else {
                downloadTerrariumTile(zoom, tx, ty, file)
            }
            if (ok) {
                if (!demSet.hasTerrariumTile(zoom, tx, ty)) {
                    decodeTerrariumPng(file, zoom, tx, ty)?.let { demSet.addTerrariumTile(it) }
                }
                loaded++
                totalBytes += file.length()
            }
            onProgress?.invoke(idx + 1, list.size)
        }
        loaded to totalBytes
    }
}

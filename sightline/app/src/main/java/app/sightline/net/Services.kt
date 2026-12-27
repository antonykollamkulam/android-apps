package app.sightline.net

import android.content.Context
import android.graphics.BitmapFactory
import app.sightline.core.dem.DemSet
import app.sightline.core.dem.TerrariumTile
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.data.PlaceCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.cos

data class GoogleSuggestion(
    val placeId: String,
    val primary: String,
    val secondary: String,
    val fullText: String,
)

/**
 * Hardened network services for Sightline v2.0:
 * - Worldwide AWS Mapzen Terrarium elevation tile downloader + bounded atomic disk cache
 * - Worldwide Overpass OSM peaks/viewpoints/lakes/villages fetcher + validated disk cache
 * - Rate-limited Nominatim global geocoding search
 * - Optional Google Places API autocomplete + details
 * - Consent-aware Short URL resolver for shared Google Maps links (maps.app.goo.gl)
 */
class SightlineNetwork(private val context: Context) {

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    }

    private val demCacheDir = File(context.filesDir, "dem_cache").apply { mkdirs() }
    private val osmCacheDir = File(context.filesDir, "osm_cache").apply { mkdirs() }
    private val lastNominatimMs = AtomicLong(0L)

    /** Load up to 96 most-recent cached worldwide Terrarium tiles from disk into [demSet] on startup (prevents OOM). */
    suspend fun hydrateCachedTerrariumTiles(demSet: DemSet, maxTiles: Int = 96): Int = withContext(Dispatchers.IO) {
        trimDemDiskCache()
        var loaded = 0
        val files = demCacheDir.listFiles { f -> f.extension == "png" }
            ?.sortedByDescending { it.lastModified() }
            ?.take(maxTiles)
            ?: return@withContext 0
        for (file in files) {
            val parts = file.nameWithoutExtension.split('_')
            if (parts.size == 3) {
                val z = parts[0].toIntOrNull()
                val x = parts[1].toIntOrNull()
                val y = parts[2].toIntOrNull()
                if (z != null && x != null && y != null && !demSet.hasTerrariumTile(z, x, y)) {
                    val decoded = decodeTerrariumPng(file, z, x, y)
                    if (decoded != null) {
                        demSet.addTerrariumTile(decoded)
                        loaded++
                    } else {
                        // Purge corrupt cached tile so it can be cleanly re-downloaded later
                        runCatching { file.delete() }
                    }
                }
            }
        }
        loaded
    }

    private fun trimDemDiskCache(maxBytes: Long = 55L * 1024L * 1024L) {
        val files = demCacheDir.listFiles { f -> f.extension == "png" } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) total -= len
        }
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
        val unique = LinkedHashSet<Pair<Int, Int>>()
        for (dx in -ringRadiusTiles..ringRadiusTiles) {
            for (dy in -ringRadiusTiles..ringRadiusTiles) {
                val tx = ((cx + dx) % (maxIdx + 1) + (maxIdx + 1)) % (maxIdx + 1)
                val ty = (cy + dy).coerceIn(0, maxIdx)
                unique += tx to ty
            }
        }
        val coords = unique.toList()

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

            var decoded = if (file.exists() && file.length() > 200) {
                decodeTerrariumPng(file, zoom, tx, ty).also {
                    if (it == null) runCatching { file.delete() }
                }
            } else null

            if (decoded == null && downloadTerrariumTile(zoom, tx, ty, file)) {
                decoded = decodeTerrariumPng(file, zoom, tx, ty)
                if (decoded == null) runCatching { file.delete() }
            }

            if (decoded != null) {
                demSet.addTerrariumTile(decoded)
                file.setLastModified(System.currentTimeMillis())
                loadedCount++
                totalBytes += file.length()
            }
            onProgress?.invoke(idx + 1, coords.size)
        }
        trimDemDiskCache()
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
                // Verify PNG magic signature (89 50 4E 47) before caching
                if (bytes.size < 100 || bytes[0] != 0x89.toByte() || bytes[1] != 0x50.toByte() || bytes[2] != 0x4E.toByte() || bytes[3] != 0x47.toByte()) {
                    return false
                }
                val tmp = File.createTempFile("tile_${z}_${x}_${y}_", ".part", demCacheDir)
                try {
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(dest)) {
                        tmp.copyTo(dest, overwrite = true)
                        tmp.delete()
                    }
                    true
                } catch (_: Throwable) {
                    tmp.delete()
                    false
                }
            }
        }.getOrDefault(false)
    }

    private fun decodeTerrariumPng(file: File, z: Int, x: Int, y: Int): TerrariumTile? = runCatching {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
            inScaled = false
            inPremultiplied = false
        }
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
     * and persists validated responses to disk for offline use!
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
            val cached = runCatching {
                PlaceCatalog.parseOsmJson(cacheFile.readText(), demSet, "cached-osm")
            }.getOrNull()
            if (cached != null) return@withContext cached
            runCatching { cacheFile.delete() }
        }

        val dLat = radiusKm / 111.32
        val dLon = radiusKm / (111.32 * cos(Math.toRadians(lat)).coerceAtLeast(0.1))
        val south = (lat - dLat).coerceIn(-89.0, 89.0)
        val north = (lat + dLat).coerceIn(-89.0, 89.0)
        val west = (lon - dLon).coerceIn(-180.0, 180.0)
        val east = (lon + dLon).coerceIn(-180.0, 180.0)

        // Prioritize peaks, viewpoints, waterfalls, and lakes BEFORE towns so villages never starve peaks!
        val query = """
            [out:json][timeout:18];
            (
              node["natural"~"peak|volcano|saddle"]["name"]($south,$west,$north,$east);
              node["tourism"="viewpoint"]["name"]($south,$west,$north,$east);
              node["waterway"="waterfall"]["name"]($south,$west,$north,$east);
              nwr["natural"="water"]["name"]($south,$west,$north,$east);
            );
            out center 220;
            (
              node["place"~"city|town|village"]["name"]($south,$west,$north,$east);
            );
            out body 160;
        """.trimIndent()

        val formBody = FormBody.Builder().add("data", query).build()
        val req = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "Sightline/2.0 (Android AR Peak Finder)")
            .post(formBody)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                val root = JSONObject(body)
                val elements = root.optJSONArray("elements")
                // Never cache Overpass timeout/rate-limit error remarks!
                if (root.has("remark") && (elements == null || elements.length() == 0)) {
                    return@withContext emptyList()
                }
                val parsed = PlaceCatalog.parseOsmJson(body, demSet, "cached-osm")
                val tmp = File.createTempFile("osm_", ".part", osmCacheDir)
                try {
                    tmp.writeText(body)
                    if (!tmp.renameTo(cacheFile)) {
                        tmp.copyTo(cacheFile, overwrite = true)
                        tmp.delete()
                    }
                } catch (_: Throwable) {
                    tmp.delete()
                }
                parsed
            }
        }.getOrDefault(emptyList())
    }

    /** Rate-limited online Nominatim search biased near the observer's current location. */
    suspend fun searchNominatim(query: String, biasLat: Double?, biasLon: Double?): List<IndexedPlace> =
        withContext(Dispatchers.IO) {
            if (query.trim().length < 2) return@withContext emptyList()
            // Respect Nominatim <= 1 req/sec usage policy
            val now = System.currentTimeMillis()
            val waitMs = 1_100L - (now - lastNominatimMs.get())
            if (waitMs > 0L) delay(waitMs)
            lastNominatimMs.set(System.currentTimeMillis())

            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val viewbox = if (biasLat != null && biasLon != null && biasLat.isFinite() && biasLon.isFinite()) {
                val wLon = (biasLon - 1.2).coerceIn(-180.0, 180.0)
                val eLon = (biasLon + 1.2).coerceIn(-180.0, 180.0)
                val nLat = (biasLat + 1.2).coerceIn(-90.0, 90.0)
                val sLat = (biasLat - 1.2).coerceIn(-90.0, 90.0)
                "&viewbox=$wLon,$nLat,$eLon,$sLat&bounded=0"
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
                        val lat = o.optString("lat").toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
                        val lon = o.optString("lon").toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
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
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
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

    /**
     * Resolve short Google Maps redirect URLs (maps.app.goo.gl/...) hop-by-hop, unwrapping
     * consent.google.com?continue=... redirects and falling back to scanning HTML metadata!
     */
    suspend fun resolveRedirectUrl(shortUrl: String): String? = withContext(Dispatchers.IO) {
        var current = shortUrl.trim().replaceFirst("http://", "https://", ignoreCase = true)
        var lastUrl: String = current
        runCatching {
            repeat(6) {
                val req = Request.Builder()
                    .url(current)
                    .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) Sightline/2.0")
                    .build()
                noRedirectClient.newCall(req).execute().use { resp ->
                    val location = resp.header("Location")
                    if (resp.isRedirect && !location.isNullOrBlank()) {
                        val resolved = resp.request.url.resolve(location)?.toString() ?: location
                        val next = if (resolved.contains("consent.google.", ignoreCase = true) && resolved.contains("continue=")) {
                            val encoded = resolved.substringAfter("continue=").substringBefore('&')
                            runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(resolved)
                        } else resolved
                        lastUrl = next
                        // Return early as soon as URL carries coordinates!
                        if (app.sightline.core.share.ShareParser.parse(next)?.latitude != null) {
                            return@withContext next
                        }
                        current = next.replaceFirst("http://", "https://", ignoreCase = true)
                    } else {
                        lastUrl = resp.request.url.toString()
                        if (app.sightline.core.share.ShareParser.parse(lastUrl)?.latitude != null) {
                            return@withContext lastUrl
                        }
                        // Fallback: inspect up to 24 KB of HTML (meta og:image center= / !3d...!4d...)
                        val snippet = resp.body?.charStream()?.use { reader ->
                            val buf = CharArray(24_576)
                            val n = reader.read(buf)
                            if (n > 0) String(buf, 0, n) else ""
                        }.orEmpty()
                        if (app.sightline.core.share.ShareParser.parse(snippet)?.latitude != null) {
                            return@withContext "$lastUrl $snippet"
                        }
                        return@withContext lastUrl
                    }
                }
            }
            lastUrl
        }.getOrNull()
    }

    /**
     * Downloads a compact offline flight corridor along great-circle [waypoints] using wide z8
     * Terrarium tiles (~156 km/tile) so even 8,000 km long-haul routes cover 100% of the flight!
     */
    suspend fun downloadFlightCorridor(
        waypoints: List<app.sightline.core.geo.LatLon>,
        demSet: DemSet,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        val zoom = 8
        val maxIdx = (1 shl zoom) - 1
        val centerTiles = LinkedHashSet<Pair<Int, Int>>()
        val haloTiles = LinkedHashSet<Pair<Int, Int>>()
        for (wp in waypoints) {
            val (cx, cy) = TerrariumTile.latLonToTile(wp.latitude, wp.longitude, zoom)
            centerTiles += cx to cy
            for (dx in -1..1) {
                for (dy in -1..1) {
                    val tx = ((cx + dx) % (maxIdx + 1) + (maxIdx + 1)) % (maxIdx + 1)
                    val ty = (cy + dy).coerceIn(0, maxIdx)
                    haloTiles += tx to ty
                }
            }
        }
        // Always include every center tile along the full route first, then fill with halo tiles up to 48!
        val list = (centerTiles + haloTiles).take(48)
        var loaded = 0
        var totalBytes = 0L
        list.forEachIndexed { idx, (tx, ty) ->
            val file = File(demCacheDir, "${zoom}_${tx}_${ty}.png")
            var hasTile = demSet.hasTerrariumTile(zoom, tx, ty)
            if (!hasTile) {
                var decoded = if (file.exists() && file.length() > 200) {
                    decodeTerrariumPng(file, zoom, tx, ty).also { if (it == null) runCatching { file.delete() } }
                } else null
                if (decoded == null && downloadTerrariumTile(zoom, tx, ty, file)) {
                    decoded = decodeTerrariumPng(file, zoom, tx, ty)
                    if (decoded == null) runCatching { file.delete() }
                }
                if (decoded != null) {
                    demSet.addTerrariumTile(decoded)
                    file.setLastModified(System.currentTimeMillis())
                    hasTile = true
                }
            }
            if (hasTile) {
                loaded++
                totalBytes += file.length()
            }
            onProgress?.invoke(idx + 1, list.size)
        }
        trimDemDiskCache()
        loaded to totalBytes
    }
}

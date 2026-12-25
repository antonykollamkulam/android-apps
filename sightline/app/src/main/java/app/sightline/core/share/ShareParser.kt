package app.sightline.core.share

import java.net.URLDecoder

data class ParsedShare(
    val latitude: Double?,
    val longitude: Double?,
    val label: String?,
    val shortUrlToResolve: String? = null,
)

/**
 * Parses shared locations from Google Maps, WhatsApp, OpenStreetMap, Apple Maps,
 * geo: URIs, or plain lat/lon text so Sightline can lock onto any shared spot in one tap!
 */
object ShareParser {
    private val AT_COORDS = Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)""")
    private val Q_COORDS = Regex("""[?&](?:q|ll|destination|center|query)=(-?\d{1,2}\.\d+)(?:,|%2C)(-?\d{1,3}\.\d+)""")
    private val BANG_COORDS = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val GEO_URI = Regex("""geo:(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)(?:\?q=([^&]+))?""")
    private val OSM_HASH = Regex("""#map=\d+/(-?\d{1,2}\.\d+)/(-?\d{1,3}\.\d+)""")
    private val PLAIN_COORDS = Regex("""(-?\d{1,2}\.\d+)\s*°?\s*([NSns])?\s*[,;\s]\s*(-?\d{1,3}\.\d+)\s*°?\s*([EWew])?""")
    private val PLACE_NAME = Regex("""/maps/place/([^/@?]+)""")
    private val SHORT_URL = Regex("""https?://(?:maps\.app\.goo\.gl|goo\.gl/maps|g\.co/kgs)/\S+""")

    fun parse(rawInput: String?): ParsedShare? {
        if (rawInput.isNullOrBlank()) return null
        val text = rawInput.trim()

        // Extract human-readable place label if present in Google Maps URL
        val urlLabel = PLACE_NAME.find(text)?.groupValues?.getOrNull(1)?.let { enc ->
            runCatching { URLDecoder.decode(enc.replace('+', ' '), "UTF-8") }.getOrNull()
        }

        // 1. geo: URI
        GEO_URI.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            val q = m.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }?.let {
                runCatching { URLDecoder.decode(it.replace('+', ' '), "UTF-8") }.getOrNull()
            }
            if (isValidLatLon(lat, lon)) {
                val cleanedLabel = q?.substringAfter('(')?.substringBefore(')')?.takeIf { it.isNotBlank() } ?: q
                return ParsedShare(lat, lon, cleanedLabel)
            }
        }

        // 2. Google Maps !3dLAT!4dLON (exact pin coordinates!)
        BANG_COORDS.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 3. Google Maps ?q=lat,lon or ?ll=lat,lon
        Q_COORDS.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 4. Google Maps /@lat,lon
        AT_COORDS.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 5. OpenStreetMap #map=z/lat/lon
        OSM_HASH.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 6. Short Google Maps URL needing HTTP redirect resolution
        SHORT_URL.find(text)?.let { m ->
            val beforeUrl = text.substringBefore(m.value).trim().trimEnd('-', ':').takeIf { it.length in 2..80 }
            return ParsedShare(null, null, beforeUrl, shortUrlToResolve = m.value)
        }

        // 7. Plain decimal coordinates ("9.57103, 76.7756" or "9.571° N, 76.775° E")
        PLAIN_COORDS.find(text)?.let { m ->
            var lat = m.groupValues[1].toDoubleOrNull()
            val ns = m.groupValues[2].uppercase()
            var lon = m.groupValues[3].toDoubleOrNull()
            val ew = m.groupValues[4].uppercase()
            if (lat != null && ns == "S") lat = -kotlin.math.abs(lat)
            if (lon != null && ew == "W") lon = -kotlin.math.abs(lon)
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, null)
        }

        return null
    }

    private fun isValidLatLon(lat: Double?, lon: Double?): Boolean =
        lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
}

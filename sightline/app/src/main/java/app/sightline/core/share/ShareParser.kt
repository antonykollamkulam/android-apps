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
    private val AT_COORDS = Regex("""@(-?\d{1,2}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)""")
    private val Q_COORDS = Regex(
        """[?&](?:q|ll|sll|daddr|destination|center|query)=(?:loc:)?(-?\d{1,2}(?:\.\d+)?)(?:,|%2[Cc]|\+|%20)+(-?\d{1,3}(?:\.\d+)?)(?:\(([^)&]+)\)|%28([^)&]+)%29)?""",
    )
    private val OSM_MLAT = Regex("""[?&]mlat=(-?\d{1,2}(?:\.\d+)?)""")
    private val OSM_MLON = Regex("""[?&]mlon=(-?\d{1,3}(?:\.\d+)?)""")
    private val BANG_COORDS = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val GEO_URI = Regex("""^geo:(-?\d{1,2}(?:\.\d+)?),(-?\d{1,3}(?:\.\d+)?)(?:,[^?]+)?(?:\?(.*))?$""", RegexOption.IGNORE_CASE)
    private val GEO_Q_COORDS = Regex("""^(-?\d{1,2}(?:\.\d+)?),\s*(-?\d{1,3}(?:\.\d+)?)(?:\s*\((.+)\))?$""")
    private val OSM_HASH = Regex("""#map=\d+/(-?\d{1,2}\.\d+)/(-?\d{1,3}\.\d+)""")
    private val PLAIN_COORDS = Regex("""(?<![\d°'.])(-?\d{1,2}\.\d+)\s*°?\s*([NSns])?\s*[,;\s]\s*(-?\d{1,3}\.\d+)\s*°?\s*([EWew])?(?![\d'])""")
    private val PLACE_NAME = Regex("""/maps/place/([^/@?]+)""")
    private val SHORT_URL = Regex("""https?://(?:maps\.app\.goo\.gl|goo\.gl/maps|g\.co/(?:kgs|maps))/[^\s"'<>]+""")

    fun parse(rawInput: String?): ParsedShare? {
        if (rawInput.isNullOrBlank()) return null
        val text = rawInput.trim()

        // Extract human-readable place label if present in Google Maps URL
        val urlLabel = PLACE_NAME.find(text)?.groupValues?.getOrNull(1)?.let { enc ->
            runCatching { URLDecoder.decode(enc.replace('+', ' '), "UTF-8") }.getOrNull()
        }

        // 1. geo: URI (handles geo:0,0?q=lat,lon(Label) and geo:lat,lon?z=15&q=...)
        GEO_URI.find(text)?.let { m ->
            val baseLat = m.groupValues[1].toDoubleOrNull()
            val baseLon = m.groupValues[2].toDoubleOrNull()
            val queryStr = m.groupValues.getOrNull(3).orEmpty()
            val qParam = queryStr.split('&')
                .firstOrNull { it.startsWith("q=", ignoreCase = true) }
                ?.substringAfter('=')
                ?.let { runCatching { URLDecoder.decode(it.replace('+', ' '), "UTF-8") }.getOrNull() }
                ?.trim()

            if (!qParam.isNullOrBlank()) {
                val qMatch = GEO_Q_COORDS.find(qParam)
                if (qMatch != null) {
                    val qLat = qMatch.groupValues[1].toDoubleOrNull()
                    val qLon = qMatch.groupValues[2].toDoubleOrNull()
                    val qLbl = qMatch.groupValues.getOrNull(3)?.trim()?.takeIf { it.isNotBlank() }
                    if (isValidLatLon(qLat, qLon)) {
                        return ParsedShare(qLat, qLon, qLbl)
                    }
                }
            }
            if (isValidLatLon(baseLat, baseLon) && !(baseLat == 0.0 && baseLon == 0.0)) {
                return ParsedShare(baseLat, baseLon, qParam?.takeIf { it.isNotBlank() })
            }
        }

        // 2. Google Maps !3dLAT!4dLON (last match is exact selected pin / destination!)
        BANG_COORDS.findAll(text).lastOrNull()?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 3. Google / Apple Maps ?q=lat,lon(Label) or ?ll= / ?sll= / ?center=
        Q_COORDS.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            val qLbl = (m.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }
                ?: m.groupValues.getOrNull(4)?.takeIf { it.isNotBlank() })
                ?.let { runCatching { URLDecoder.decode(it.replace('+', ' '), "UTF-8") }.getOrNull() }
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, qLbl ?: urlLabel)
        }

        // 4. OpenStreetMap ?mlat=...&mlon=...
        val mLat = OSM_MLAT.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val mLon = OSM_MLON.find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (isValidLatLon(mLat, mLon)) return ParsedShare(mLat, mLon, urlLabel)

        // 5. Google Maps /@lat,lon
        AT_COORDS.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 6. OpenStreetMap #map=z/lat/lon
        OSM_HASH.find(text)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, urlLabel)
        }

        // 7. Short Google Maps URL needing HTTP redirect resolution (upgrade http -> https, trim punctuation)
        SHORT_URL.find(text)?.let { m ->
            val cleanUrl = m.value
                .trimEnd('.', ',', ')', ']', ';', '!', '?')
                .replaceFirst("http://", "https://", ignoreCase = true)
            val beforeUrl = text.substringBefore(m.value).trim().trimEnd('-', ':').takeIf { it.length in 2..80 }
            return ParsedShare(null, null, beforeUrl, shortUrlToResolve = cleanUrl)
        }

        // 8. Plain decimal coordinates ("9.57103, 76.7756" or "9.571° N, 76.775° E")
        if (!text.contains('\'')) { // avoid misparsing degrees-decimal-minutes like 9° 34.26' N
            PLAIN_COORDS.find(text)?.let { m ->
                var lat = m.groupValues[1].toDoubleOrNull()
                val ns = m.groupValues[2].uppercase()
                var lon = m.groupValues[3].toDoubleOrNull()
                val ew = m.groupValues[4].uppercase()
                if (lat != null && ns == "S") lat = -kotlin.math.abs(lat)
                if (lon != null && ew == "W") lon = -kotlin.math.abs(lon)
                if (isValidLatLon(lat, lon)) return ParsedShare(lat, lon, null)
            }
        }

        return null
    }

    private fun isValidLatLon(lat: Double?, lon: Double?): Boolean =
        lat != null && lon != null && lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0
}

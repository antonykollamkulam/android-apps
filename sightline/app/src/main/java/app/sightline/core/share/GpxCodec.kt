package app.sightline.core.share

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class GpxWaypoint(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevationM: Double? = null,
    val description: String = "",
    val category: String = "Pin",
)

/**
 * Standard GPX 1.1 importer & exporter so users can back up, restore, or transfer pins
 * and summited peaks across devices and hiking apps!
 */
object GpxCodec {
    private val WPT_REGEX = Regex("""<wpt\s+([^>]+)>(.*?)</wpt>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val LAT_ATTR = Regex("""lat\s*=\s*["'](-?\d+(?:\.\d+)?)["']""")
    private val LON_ATTR = Regex("""lon\s*=\s*["'](-?\d+(?:\.\d+)?)["']""")
    private val NAME_TAG = Regex("""<name>(.*?)</name>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val ELE_TAG = Regex("""<ele>(-?\d+(?:\.\d+)?)</ele>""", RegexOption.IGNORE_CASE)
    private val DESC_TAG = Regex("""<desc>(.*?)</desc>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val TYPE_TAG = Regex("""<type>(.*?)</type>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun exportGpx(waypoints: List<GpxWaypoint>, creator: String = "Sightline 2.0"): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val sb = StringBuilder(2048)
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<gpx version="1.1" creator="${xmlEsc(creator)}" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        sb.append("  <metadata><name>Sightline Saved Pins</name><time>$iso</time></metadata>\n")
        for (w in waypoints) {
            sb.append(String.format(Locale.US, """  <wpt lat="%.6f" lon="%.6f">""", w.latitude, w.longitude)).append('\n')
            w.elevationM?.let { sb.append(String.format(Locale.US, "    <ele>%.1f</ele>\n", it)) }
            sb.append("    <name>${xmlEsc(w.name)}</name>\n")
            if (w.description.isNotBlank()) sb.append("    <desc>${xmlEsc(w.description)}</desc>\n")
            if (w.category.isNotBlank()) sb.append("    <type>${xmlEsc(w.category)}</type>\n")
            sb.append("  </wpt>\n")
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun importGpx(gpxText: String): List<GpxWaypoint> {
        val result = ArrayList<GpxWaypoint>()
        for (m in WPT_REGEX.findAll(gpxText)) {
            val attrs = m.groupValues[1]
            val body = m.groupValues[2]
            val lat = LAT_ATTR.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            val lon = LON_ATTR.find(attrs)?.groupValues?.get(1)?.toDoubleOrNull() ?: continue
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            val name = NAME_TAG.find(body)?.groupValues?.get(1)?.let(::xmlUnesc)?.trim().takeUnless { it.isNullOrBlank() }
                ?: "Imported Pin"
            val ele = ELE_TAG.find(body)?.groupValues?.get(1)?.toDoubleOrNull()
            val desc = DESC_TAG.find(body)?.groupValues?.get(1)?.let(::xmlUnesc)?.trim().orEmpty()
            val type = TYPE_TAG.find(body)?.groupValues?.get(1)?.let(::xmlUnesc)?.trim().takeUnless { it.isNullOrBlank() }
                ?: "Pin"
            result += GpxWaypoint(name, lat, lon, ele, desc, type)
        }
        return result
    }

    private fun xmlEsc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun xmlUnesc(s: String): String = s
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
}

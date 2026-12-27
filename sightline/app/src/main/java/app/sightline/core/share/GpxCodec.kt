package app.sightline.core.share

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory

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

    fun exportGpx(waypoints: List<GpxWaypoint>, creator: String = "Sightline 2.0"): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val sb = StringBuilder(2048)
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<gpx version="1.1" creator="${xmlEsc(creator)}" xmlns="http://www.topografix.com/GPX/1/1">""").append('\n')
        sb.append("  <metadata><name>Sightline Saved Pins</name><time>$iso</time></metadata>\n")
        for (w in waypoints) {
            if (!w.latitude.isFinite() || !w.longitude.isFinite()) continue
            sb.append(String.format(Locale.US, """  <wpt lat="%.6f" lon="%.6f">""", w.latitude, w.longitude)).append('\n')
            w.elevationM?.takeIf { it.isFinite() }?.let { sb.append(String.format(Locale.US, "    <ele>%.1f</ele>\n", it)) }
            sb.append("    <name>${xmlEsc(w.name)}</name>\n")
            if (w.description.isNotBlank()) sb.append("    <desc>${xmlEsc(w.description)}</desc>\n")
            if (w.category.isNotBlank()) sb.append("    <type>${xmlEsc(w.category)}</type>\n")
            sb.append("  </wpt>\n")
        }
        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun importGpx(gpxText: String): List<GpxWaypoint> {
        if (gpxText.isBlank()) return emptyList()
        return runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(gpxText.trim())))
            val nodes = doc.getElementsByTagName("wpt")
            val result = ArrayList<GpxWaypoint>(nodes.length)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val lat = el.getAttribute("lat").trim().toDoubleOrNull() ?: continue
                val lon = el.getAttribute("lon").trim().toDoubleOrNull() ?: continue
                if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

                fun childText(tag: String): String? {
                    val list = el.getElementsByTagName(tag)
                    if (list.length == 0) return null
                    return list.item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }
                }

                val name = childText("name") ?: "Imported Pin"
                val ele = childText("ele")?.toDoubleOrNull()?.takeIf { it.isFinite() }
                val desc = childText("desc").orEmpty()
                val type = childText("type") ?: "Pin"
                result += GpxWaypoint(name, lat, lon, ele, desc, type)
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun xmlEsc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

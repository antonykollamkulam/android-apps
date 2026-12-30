package app.dwarf3scheduler.core

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Content-based schedule parser (v1.0.2).
 *
 * Every value in a row is recognised by what it looks like, never by its column
 * position, so header-less, misaligned-header, reordered-column and free-text
 * pastes all parse the same way. Ambiguous times (e.g. ":35", a missing hour)
 * are never guessed: the row is flagged and marked pushBlocked.
 */
object ContentScheduleParser {

    class Clock(
        val raw: String,
        val hour: Int?,
        val minute: Int,
        val meridiem: String?,
        val invalid: String? = null
    )

    class Row {
        var raw = ""
        var start: Clock? = null
        var end: Clock? = null
        var durationMin: Int? = null
        var target = ""
        var filter: String? = null
        var shutter: String? = null
        var gain: String? = null
        var frames: String? = null
        var gainFromBare = false
        var framesFromBare = false
        var mosaic = false
        var hScale = 100
        var vScale = 100
        val errors = mutableListOf<String>()
        var blocked = false
    }

    private const val MER = """(?:[ap]\.?\s?m\.?)"""
    private const val SEP = """(?:\s*(?:-|to|till|until|thru|through)\s*|\s*~\s*)"""
    private const val TOK = """(?:[:.]\d{2}(?!\d)(?:\s?MERX)?|\d{1,2}[:.]\d{2}(?!\d)(?:\s?MERX)?|\d{1,2}\s?MERX|\d{1,2}(?![\d:.]|\s*/))"""

    private fun rx(p: String): String = p
        .replace("TOKX", TOK.replace("MERX", MER))
        .replace("SEPX", SEP)
        .replace("MERX", MER)

    private val rangeRe = Regex(rx("""(?<![\w:.])(?:from\s+)?(TOKX)SEPX(TOKX)(?![\w:])"""), RegexOption.IGNORE_CASE)
    private val singleRe = Regex(rx("""(?<![\w:.])(?:(from|at|starting|start|till|until|to|by)\s+)?([:.]\d{2}(?!\d)(?:\s?MERX)?|\d{1,2}[:.]\d{2}(?!\d)(?:\s?MERX)?|\d{1,2}\s?MERX)"""), RegexOption.IGNORE_CASE)
    private val bareWordRe = Regex("""\b(from|at|starting|start|till|until|to|by)\s+(\d{1,2})(?![\d:.]|\s?[ap]\.?\s?m\b)""", RegexOption.IGNORE_CASE)
    private val compactRangeRe = Regex("""(?<![\w:.])(\d{4})\s*(?:-|to)\s*(\d{4})(?![\w:])""", RegexOption.IGNORE_CASE)

    private val DURATION_RE = Regex("""\bfor\s+(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|m)\b""", RegexOption.IGNORE_CASE)
    private val DURATION2_RE = Regex("""(?<![\w.])(\d+(?:\.\d+)?)\s*(hours?|hrs?)\b""", RegexOption.IGNORE_CASE)
    private val SHUTTER_RE = Regex("""(?<![\w./:])(\d+\s*/\s*\d+|\d+(?:\.\d+)?)\s*(?:seconds|second|secs|sec|s|"|″|”)(?![a-z])""", RegexOption.IGNORE_CASE)
    private val MIN_TOKEN_RE = Regex("""(?<![\w./:])(\d+(?:\.\d+)?)\s*(?:minutes|minute|mins|min)\b""", RegexOption.IGNORE_CASE)
    private val GAIN_RE = Regex("""\b(?:gain|iso)\s*[:=]?\s*(\d+)\b|\bg\s?(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val FRAMES_RE = Regex("""\b(\d+)\s*(?:frames?|shots?|subs?|exposures?|imgs?|images?|qty|count)\b|(?<![\w.])[x×]\s?(\d+)\b|\b(\d+)\s*[x×](?![\w\d])""", RegexOption.IGNORE_CASE)
    private val FILTER_HO_RE = Regex("""\bHO\b""")
    private val FILTER_CI_RE = Regex(
        """\b(?:duo[\s-]?band|dual[\s-]?band|narrow[\s-]?band|astro|uv\s*/?\s*ir[\s-]?cut|ir[\s-]?cut|vis(?:ible)?|clear)(?:\s+filter)?\b""",
        RegexOption.IGNORE_CASE
    )
    private val MOSAIC_RE = Regex("""\bmosaic\b\s*(?:(\d+(?:\.\d+)?)\s*%?\s*[x×]\s*(\d+(?:\.\d+)?)\s*%?)?""", RegexOption.IGNORE_CASE)
    private val MD_SEP_RE = Regex("""^[\s|:\-+]+$""")
    private val HEADER_WORDS = setOf(
        "time", "window", "slot", "start", "end", "target", "object", "dso", "name", "filter", "mode",
        "shutter", "exposure", "exp", "sub", "subs", "gain", "iso", "frames", "frame", "count", "qty", "shots", "mosaic", "ra", "dec", "duration"
    )
    private val INT_RE = Regex("""(?<![\w./:])\d+(?![\w/:])""")
    private val DESIG_BEFORE_RE = Regex(
        """\b(M|Messier|NGC|IC|C|Caldwell|SH2?|Sharpless|B|Barnard|Cr|Collinder|Mel|Melotte|Tr|Trumpler|Stock|LDN|LBN|UGC|PGC|ARP|Abell|Part|Session|Round)\s*-?$""",
        RegexOption.IGNORE_CASE
    )
    private val LABEL_LEFTOVER_RE = Regex("""\b(filter|shutter|exposure|exp|gain|iso|frames?|subs?|count|qty|time|target|start|end|from|at)\b\s*[:=]?""", RegexOption.IGNORE_CASE)
    private val AGAIN_WORDS = Regex("""\b(again|same|repeat|cont\.?|part\s*\d+|session\s*\d+|round\s*\d+)\b""", RegexOption.IGNORE_CASE)
    private val PAREN_CONT_RE = Regex("""^\s*\((?:M|NGC|IC|C|SH2?)\s*[-]?\s*\d+[A-Z]?\)""", RegexOption.IGNORE_CASE)

    private val HHMM = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    private fun normMer(s: String?): String? {
        if (s.isNullOrBlank()) return null
        val c = s.lowercase().replace(".", "").replace(" ", "")
        return if (c.startsWith("p")) "pm" else if (c.startsWith("a")) "am" else null
    }

    fun normalizeText(text: String): String {
        var s = text.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ')
            .replace('\u2009', ' ').replace("\u200B", "")
        s = s.replace('–', '-').replace('—', '-').replace('−', '-').replace('‑', '-').replace('‒', '-')
        s = s.replace(Regex("""\b([apAP])\.\s?[mM]\.?""")) { it.groupValues[1].lowercase() + "m" }
        return s
    }

    private fun parseClock(tokIn: String): Clock {
        val t = tokIn.trim()
        val merMatch = Regex("""\s?(MERX)$""".replace("MERX", MER), RegexOption.IGNORE_CASE).find(t)
        val mer = normMer(merMatch?.groupValues?.get(1))
        val core = if (merMatch != null) t.substring(0, merMatch.range.first).trim() else t
        if (core.startsWith(":") || core.startsWith(".")) {
            val mm = core.drop(1).toIntOrNull() ?: 0
            return Clock(t, null, mm, mer)
        }
        if (core.contains(':') || core.contains('.')) {
            val parts = core.split(':', '.')
            val h = parts[0].toInt()
            val m = parts[1].toInt()
            val bad = when {
                h > 23 -> "hour " + parts[0] + " is not a valid hour"
                m > 59 -> "minute " + parts[1] + " is not valid"
                mer != null && (h > 12 || h == 0) -> "hour $h cannot be combined with $mer"
                else -> null
            }
            return Clock(t, h, m, mer, bad)
        }
        if (core.length == 4 && core.all { it.isDigit() }) {
            val h = core.substring(0, 2).toInt()
            val m = core.substring(2).toInt()
            val bad = if (h > 23 || m > 59) "'$core' is not a valid time" else null
            return Clock(t, h, m, null, bad)
        }
        val h = core.toIntOrNull() ?: return Clock(t, null, 0, mer, "'$t' is not a valid time")
        val bad = if (h > 23 || (mer != null && (h > 12 || h == 0))) "hour $h is not a valid hour" else null
        return Clock(t, h, 0, mer, bad)
    }

    private fun hasTime(line: String): Boolean =
        rangeRe.containsMatchIn(line) || compactRangeRe.containsMatchIn(line) || singleRe.containsMatchIn(line) || bareWordRe.containsMatchIn(line)

    private fun isHeader(line: String): Boolean {
        val l = line.lowercase()
        if (hasTime(l)) return false
        val words = l.split(Regex("""[^\p{L}]+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val hits = words.count { it in HEADER_WORDS }
        return hits >= 2 && hits >= words.size - 1
    }

    private fun stripBullet(line: String): String =
        line.replace(Regex("""^\s*(?:[-*•●▪◦‣·]+\s+|\(?\d{1,2}[.)]\s+)"""), "").trim()

    private val UNIT_WORDS = setOf(
        "s", "sec", "secs", "second", "seconds", "min", "mins", "h", "hr", "hrs", "hour", "hours",
        "frames", "frame", "subs", "sub", "shots", "gain", "iso", "filter", "to", "from", "till", "until", "for", "pm", "am",
        "duo", "band", "duo-band", "duoband", "dual", "dual-band", "astro", "vis", "visible", "clear",
        "uv", "ir", "cut", "ho", "ha", "oiii", "x", "and", "then", "narrowband", "mosaic"
    )

    private fun isContinuation(line: String): Boolean {
        if (hasTime(line) || isHeader(line)) return false
        if (PAREN_CONT_RE.containsMatchIn(line)) return true
        val words = line.lowercase().split(Regex("""[^\p{L}\-]+""")).filter { it.isNotEmpty() }
        return words.all { it in UNIT_WORDS }
    }

    private fun splitSentences(line: String): List<String> {
        val out = mutableListOf<String>()
        val thenParts = line.split(Regex("""\s*(?:\bthen\b|\bafter that\b)\s*""", RegexOption.IGNORE_CASE))
        for (tp in thenParts) {
            val semis = tp.split(';').map { it.trim(' ', ',', '.') }.filter { it.isNotEmpty() }
            if (semis.size <= 1) {
                if (tp.trim(' ', ',', '.').isNotEmpty()) out.add(tp.trim(' ', ',', '.'))
                continue
            }
            // ';' separates targets only when more than one piece carries its own time
            if (semis.count { hasTime(it) } >= 2) out.addAll(semis) else out.add(semis.joinToString(" "))
        }
        return out
    }

    fun splitRows(text: String): List<String> {
        val norm = normalizeText(text)
        val out = mutableListOf<String>()
        for (rawLine in norm.lines()) {
            var line = rawLine.trim()
            if (line.isEmpty()) continue
            if (MD_SEP_RE.matches(line) && line.contains('-')) continue
            line = stripBullet(line)
            line = line.replace('|', '\t')
            if (line.isBlank()) continue
            if (isHeader(line.replace('\t', ' '))) continue
            val pieces = splitSentences(line)
            for (p in pieces) {
                if (out.isNotEmpty() && isContinuation(p)) {
                    out[out.size - 1] = out.last() + " " + p
                } else {
                    out.add(p)
                }
            }
        }
        return out
    }

    private fun cut(s: String, r: IntRange): String =
        s.substring(0, r.first) + " ".repeat(r.last - r.first + 1) + s.substring(r.last + 1)

    /** Column roles from a header, used only to disambiguate bare Gain vs Frames. */
    private fun headerHints(text: String): List<String>? {
        for (rawLine in normalizeText(text).lines()) {
            val line = rawLine.trim().replace('|', '\t')
            if (line.isEmpty() || !isHeader(line.replace('\t', ' '))) continue
            val cells = when {
                '\t' in line -> line.split('\t')
                line.count { it == ',' } >= 2 -> line.split(',')
                line.count { it == ';' } >= 2 -> line.split(';')
                else -> line.split(Regex("""\s{2,}"""))
            }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (cells.size < 3) return null
            return cells.map { c ->
                val w = c.split(Regex("""[^\p{L}]+""")).filter { it.isNotEmpty() }
                when {
                    w.any { it in setOf("time", "window", "slot", "start") } -> "time"
                    w.any { it in setOf("target", "object", "dso", "name") } -> "target"
                    w.any { it in setOf("filter", "mode") } -> "filter"
                    w.any { it in setOf("shutter", "exposure", "exp") } -> "shutter"
                    w.any { it in setOf("gain", "iso") } -> "gain"
                    w.any { it in setOf("frames", "frame", "count", "subs", "qty", "shots") } -> "frames"
                    else -> "other"
                }
            }
        }
        return null
    }

    private fun applyHeaderHints(row: Row, rowText: String, hints: List<String>?) {
        if (hints == null) return
        val gi = hints.indexOf("gain")
        val fi = hints.indexOf("frames")
        if (gi < 0 || fi < 0 || gi < fi) return
        if (row.gainFromBare && row.framesFromBare && row.gain != null && row.frames != null) {
            val tmp = row.gain
            row.gain = row.frames
            row.frames = tmp
            return
        }
        val line = rowText.replace('|', '\t')
        val cells = when {
            '\t' in line -> line.split('\t')
            line.count { it == ',' } >= 2 -> line.split(',')
            else -> line.split(Regex("""\s{2,}"""))
        }.map { it.trim() }.filter { it.isNotEmpty() }
        if (cells.size != hints.size) return
        val g = cells[gi]
        val f = cells[fi]
        if (Regex("""^\d+$""").matches(g) && Regex("""^\d+$""").matches(f)) {
            row.gain = g
            row.frames = f
        }
    }

    fun extractRow(rowText: String): Row {
        val row = Row()
        row.raw = rowText
        var s = rowText.replace('\t', ' ').replace('|', ' ')
        s = s.replace(',', ' ')

        MOSAIC_RE.find(s)?.let { m ->
            row.mosaic = true
            val g1 = m.groupValues[1].toDoubleOrNull()
            val g2 = m.groupValues[2].toDoubleOrNull()
            if (g1 != null && g2 != null) {
                row.hScale = max(100, min(180, (if (g1 <= 3.0) g1 * 100.0 else g1).roundToInt()))
                row.vScale = max(100, min(180, (if (g2 <= 3.0) g2 * 100.0 else g2).roundToInt()))
            } else {
                row.hScale = 130
                row.vScale = 130
            }
            s = cut(s, m.range)
        }

        val cr = compactRangeRe.find(s)
        val rm = rangeRe.find(s)
        if (cr != null && (rm == null || cr.range.first <= rm.range.first)) {
            row.start = parseClock(cr.groupValues[1])
            row.end = parseClock(cr.groupValues[2])
            s = cut(s, cr.range)
        } else if (rm != null) {
            row.start = parseClock(rm.groupValues[1])
            row.end = parseClock(rm.groupValues[2])
            s = cut(s, rm.range)
        } else {
            val sm = singleRe.find(s) ?: bareWordRe.find(s)
            if (sm != null) {
                val word = sm.groupValues[1].lowercase()
                val c = parseClock(sm.groupValues[2])
                if (word == "till" || word == "until" || word == "to" || word == "by") row.end = c else row.start = c
                s = cut(s, sm.range)
                val sm2 = singleRe.find(s)
                if (sm2 != null && row.end == null && row.start != null) {
                    row.end = parseClock(sm2.groupValues[2])
                    s = cut(s, sm2.range)
                }
            }
        }

        DURATION_RE.find(s)?.let { m ->
            val v = m.groupValues[1].toDouble()
            val u = m.groupValues[2].lowercase()
            row.durationMin = if (u.startsWith("h")) (v * 60).toInt() else v.toInt()
            s = cut(s, m.range)
        }
        if (row.durationMin == null) {
            DURATION2_RE.find(s)?.let { m ->
                row.durationMin = (m.groupValues[1].toDouble() * 60).toInt()
                s = cut(s, m.range)
            }
        }

        (FILTER_CI_RE.find(s) ?: FILTER_HO_RE.find(s))?.let { m ->
            row.filter = m.value
            s = cut(s, m.range)
        }
        SHUTTER_RE.find(s)?.let { m ->
            row.shutter = m.groupValues[1].replace(" ", "")
            s = cut(s, m.range)
        }
        // Minutes token: <= 2 min is a shutter (60s/90s/120s max on DWARF 3); >= 3 min is a session duration
        for (m in MIN_TOKEN_RE.findAll(s).toList()) {
            val valMin = m.groupValues[1].toDouble()
            if (valMin <= 2.0 && row.shutter == null) {
                val v = valMin * 60
                row.shutter = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
                s = cut(s, m.range)
            } else if (valMin >= 3.0 && row.durationMin == null) {
                row.durationMin = valMin.roundToInt()
                s = cut(s, m.range)
            }
        }
        GAIN_RE.find(s)?.let { m ->
            row.gain = m.groupValues[1].ifBlank { m.groupValues[2] }
            s = cut(s, m.range)
        }
        FRAMES_RE.find(s)?.let { m ->
            row.frames = m.groupValues.drop(1).first { it.isNotBlank() }
            s = cut(s, m.range)
        }

        val ints = INT_RE.findAll(s).filter { m ->
            val before = s.substring(0, m.range.first).trimEnd()
            !DESIG_BEFORE_RE.containsMatchIn(before)
        }.toList()
        val nums = ints.map { it.value }.toMutableList()
        for (m in ints.reversed()) s = cut(s, m.range)
        if (row.gain == null && row.frames == null) {
            if (nums.size >= 2) {
                row.gain = nums.removeAt(0)
                row.frames = nums.removeAt(0)
                row.gainFromBare = true
                row.framesFromBare = true
            } else if (nums.size == 1) {
                val n = nums[0].toIntOrNull() ?: 0
                if (n > 240) {
                    row.frames = nums.removeAt(0)
                    row.framesFromBare = true
                } else {
                    row.gain = nums.removeAt(0)
                    row.gainFromBare = true
                }
            }
        } else if (row.gain == null && nums.isNotEmpty()) {
            row.gain = nums.removeAt(0)
            row.gainFromBare = true
        } else if (row.frames == null && nums.isNotEmpty()) {
            row.frames = nums.removeAt(0)
            row.framesFromBare = true
        }

        s = LABEL_LEFTOVER_RE.replace(s, " ")
        row.target = s.replace(Regex("""\s+"""), " ")
            .trim(' ', '-', ',', '.', ':', ';', '/', '×')
            .replace(Regex("""^(?:shoot|capture|image|please|the)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        return row
    }

    private fun to24(h: Int, m: Int, mer: String?): Pair<Int, Int> {
        var hh = h
        if (mer == "pm" && hh != 12) hh += 12
        if (mer == "am" && hh == 12) hh = 0
        return hh to m
    }

    private fun evening(h: Int, m: Int): Pair<Int, Int> = when {
        h >= 13 || h == 0 -> h to m
        h == 12 -> 0 to m
        h in 6..11 -> (h + 12) to m
        else -> h to m
    }

    private fun resolvePair(a: Clock, b: Clock?): Pair<Pair<Int, Int>, Pair<Int, Int>?> {
        val ah = a.hour!!
        if (b == null) {
            val st = if (a.meridiem != null) to24(ah, a.minute, a.meridiem) else evening(ah, a.minute)
            return st to null
        }
        val bh = b.hour!!
        var am = a.meridiem
        var bm = b.meridiem
        val aRaw = a.raw.trim()
        val bRaw = b.raw.trim()
        val a24 = am == null && (ah >= 13 || ah == 0 || (aRaw.length == 4 && aRaw.all { it.isDigit() }))
        val b24 = bm == null && (bh >= 13 || bh == 0 || (bRaw.length == 4 && bRaw.all { it.isDigit() }))

        if (am == null && bm == null) {
            if (a24 || b24) {
                val st = if (a24) ah to a.minute else evening(ah, a.minute)
                val en = if (b24) bh to b.minute else if (bh == 12) 0 to b.minute else {
                    val e1 = bh to b.minute
                    val e2 = (bh + 12) to b.minute
                    if (bh in 6..11 && e1.first <= st.first) e2 else e1
                }
                return st to en
            }
            return evening(ah, a.minute) to evening(bh, b.minute)
        }
        if (am == null && bm != null) {
            if (a24) return (ah to a.minute) to to24(bh, b.minute, bm)
            am = if (bm == "pm") {
                if (ah <= bh || ah == 12) "pm" else "am"
            } else {
                if (ah in 6..11) "pm" else "am"
            }
        } else if (am != null && bm == null) {
            if (b24) return to24(ah, a.minute, am) to (bh to b.minute)
            bm = if (am == "pm") {
                if (bh == 12 || bh < ah) "am" else "pm"
            } else {
                if (bh >= ah && bh != 12) "am" else "pm"
            }
        }
        return to24(ah, a.minute, am) to to24(bh, b.minute, bm)
    }

    private fun clockProblem(c: Clock, which: String): String? {
        val label = which.replaceFirstChar { it.uppercase() }
        if (c.hour == null) return "$label time '" + c.raw.trim() + "' is missing its hour — please edit"
        if (c.invalid != null) return "$label time '" + c.raw.trim() + "': " + c.invalid + " — please edit"
        return null
    }

    private class Slot(var start: ZonedDateTime? = null, var end: ZonedDateTime? = null, var endDerived: String? = null)

    fun parse(
        text: String,
        nightDateStr: String,
        tzName: String,
        latDeg: Double,
        lonDeg: Double,
        minAltDeg: Double,
        mountMode: String,
        catalog: DsoCatalog
    ): ParseResult? {
        val hints = headerHints(text)
        val rows = splitRows(text).map { r -> extractRow(r).also { applyHeaderHints(it, r, hints) } }
            .filter { r -> r.start != null || r.end != null || r.target.isNotBlank() }
            .toMutableList()
        if (rows.none { it.start != null || it.end != null }) return null
        rows.removeAll { r -> r.start == null && r.end == null && catalog.resolve(r.target).first == null }

        val tz = try { ZoneId.of(tzName) } catch (_: Exception) { ZoneOffset.UTC }
        val nightDate = LocalDate.parse(nightDateStr, DATE)

        for (r in rows) {
            r.start?.let { c -> clockProblem(c, "start")?.let { r.errors.add(it); r.blocked = true } }
            r.end?.let { c -> clockProblem(c, "end")?.let { r.errors.add(it); r.blocked = true } }
            if (r.start == null && r.end == null) {
                r.errors.add("No start time found for this row — please edit")
                r.blocked = true
            }
        }

        fun place(hm: Pair<Int, Int>, after: ZonedDateTime?): ZonedDateTime {
            var d = nightDate
            if (hm.first < 12) d = d.plusDays(1)
            var dt = d.atTime(hm.first, hm.second).atZone(tz)
            if (after != null && dt.isBefore(after.minusHours(6))) dt = dt.plusDays(1)
            return dt
        }

        val slots = rows.map { Slot() }
        var prevEnd: ZonedDateTime? = null
        for (i in rows.indices) {
            val r = rows[i]
            if (r.blocked) continue
            val st = r.start
            val en = r.end
            if (st != null) {
                val (s24, e24) = resolvePair(st, en)
                val sdt = place(s24, prevEnd)
                slots[i].start = sdt
                if (e24 != null) {
                    var edt = sdt.toLocalDate().atTime(e24.first, e24.second).atZone(tz)
                    if (!edt.isAfter(sdt)) edt = edt.plusDays(1)
                    slots[i].end = edt
                } else if (r.durationMin != null) {
                    slots[i].end = sdt.plusMinutes(r.durationMin!!.toLong())
                }
                prevEnd = slots[i].end ?: sdt
            } else if (en != null) {
                val e24 = resolvePair(en, null).first
                val sdt = prevEnd
                if (sdt == null) {
                    r.errors.add("End time given without a start time — please edit")
                    r.blocked = true
                    continue
                }
                var edt = sdt.toLocalDate().atTime(e24.first, e24.second).atZone(tz)
                if (!edt.isAfter(sdt)) edt = edt.plusDays(1)
                slots[i].start = sdt
                slots[i].end = edt
                prevEnd = edt
            }
        }
        for (i in rows.indices) {
            val r = rows[i]
            if (r.blocked || slots[i].end != null || slots[i].start == null) continue
            val sdt = slots[i].start!!
            val next = (i + 1 until rows.size).firstOrNull { slots[it].start != null && !rows[it].blocked }
            if (next != null && slots[next].start!!.isAfter(sdt)) {
                slots[i].end = slots[next].start
                slots[i].endDerived = "End time assumed from the next row's start"
            } else {
                val shut = r.shutter?.let { DwarfTables.normalizeShutter(it).seconds } ?: 15.0
                val fr = r.frames?.toIntOrNull()
                if (fr != null && fr > 0) {
                    val mins = DwarfTables.estimateDurationMin(fr, shut)
                    slots[i].end = sdt.plusMinutes(mins.toLong())
                    slots[i].endDerived = "End time assumed from $fr frames × " + (r.shutter ?: "15") + " s"
                } else {
                    slots[i].end = sdt.plusMinutes(60)
                    slots[i].endDerived = "End time assumed: 60 min (no end, frames or next row)"
                }
            }
        }

        val tasks = mutableListOf<PlannedTask>()
        var lastDso: DsoEntry? = null
        var prevEndDt: ZonedDateTime? = null
        for (i in rows.indices) {
            val r = rows[i]
            val warns = mutableListOf<String>()
            warns.addAll(r.errors)

            val rawTarget = r.target
            val res = catalog.resolve(rawTarget)
            var dso: DsoEntry? = res.first
            val conf = res.second
            val cleanedRef = AGAIN_WORDS.replace(rawTarget, "").trim()
            if (dso == null && cleanedRef.isEmpty() && lastDso != null) dso = lastDso
            if (dso != null && cleanedRef.isNotEmpty() && conf < 0.9) {
                warns.add("Interpreted '$rawTarget' as " + dso.friendlyName + " (fuzzy match) — please check")
            }
            if (dso != null) lastDso = dso
            if (dso == null) warns.add("Could not find '$rawTarget' in DSO catalog — please pick target or enter RA/Dec.")

            val sdt = slots[i].start
            val edt = slots[i].end
            var startEp = 0L
            var endEp = 0L
            var durMin = 0
            var dateStr = nightDateStr
            var startStr = "?"
            var endStr = "?"
            if (!r.blocked && sdt != null && edt != null) {
                startEp = sdt.toEpochSecond().let { it - it % 60 }
                endEp = edt.toEpochSecond().let { it - it % 60 }
                durMin = max(1, ((endEp - startEp) / 60).toInt())
                dateStr = sdt.format(DATE)
                startStr = sdt.format(HHMM)
                endStr = edt.format(HHMM)
                slots[i].endDerived?.let { warns.add("$it (assumed)") }
                if (prevEndDt != null) {
                    val gap = (Duration.between(prevEndDt, sdt).seconds / 60).toInt()
                    if (gap < 0) warns.add("Overlaps previous target by ${-gap} min — DWARF 3 requires at least ${DwarfTables.TASK_GAP_MIN} min gap.")
                    else if (gap < DwarfTables.TASK_GAP_MIN) warns.add("Only ${gap} min gap after previous target (DWARF 3 recommends ≥ ${DwarfTables.TASK_GAP_MIN} min).")
                }
                prevEndDt = edt
                warns.addAll(AstronomyEngine.daylightWindowWarnings(latDeg, lonDeg, tzName, startEp, endEp))
            } else {
                r.blocked = true
                r.end?.takeIf { it.hour != null && it.invalid == null }?.let { c ->
                    val e = resolvePair(c, null).first
                    endStr = "%02d:%02d".format(e.first, e.second)
                }
                r.start?.takeIf { it.hour != null && it.invalid == null }?.let { c ->
                    val e = resolvePair(c, null).first
                    startStr = "%02d:%02d".format(e.first, e.second)
                }
                if (r.errors.isEmpty()) warns.add("Time could not be read for this row — please edit")
            }

            val ev = if (dso != null && !r.blocked) AstronomyEngine.evaluateTargetWindow(
                dso = dso, latDeg = latDeg, lonDeg = lonDeg, tzName = tzName,
                windowStartS = startEp, windowEndS = endEp, minAltDeg = minAltDeg, mountMode = mountMode
            ) else null
            if (ev != null && !ev.viable) warns.addAll(ev.issues)

            val rec = dso?.let { DwarfTables.recommendSettings(it, durationMin = max(1, durMin), mountMode = mountMode) }
            val fRes = if (!r.filter.isNullOrBlank()) DwarfTables.normalizeFilter(r.filter).also { x -> x.warning?.let { warns.add(it) } }
                else (if (rec != null) FilterResult(rec.filter, rec.filterModeIndex) else DwarfTables.normalizeFilter("Astro Filter"))
                    .also { warns.add("Filter not given — assumed " + it.name) }
            val shRes = if (!r.shutter.isNullOrBlank()) DwarfTables.normalizeShutter(r.shutter).also { x -> x.warning?.let { warns.add(it) } }
                else (if (rec != null) ShutterResult(rec.shutter, rec.shutterIndex, rec.shutterSeconds) else DwarfTables.normalizeShutter("15"))
                    .also { warns.add("Shutter not given — assumed " + it.name + "s") }
            val gRes = if (!r.gain.isNullOrBlank()) DwarfTables.normalizeGain(r.gain).also { x -> x.warning?.let { warns.add(it) } }
                else (if (rec != null) GainResult(rec.gain, rec.gainIndex) else DwarfTables.normalizeGain("60"))
                    .also { warns.add("Gain not given — assumed " + it.name) }
            val frames = r.frames?.toIntOrNull() ?: DwarfTables.estimateFrames(max(1, durMin), shRes.seconds)
                .also { warns.add("Frames not given — assumed $it") }

            var name = dso?.friendlyName ?: rawTarget
            if (dso != null && Regex("""\bagain\b""", RegexOption.IGNORE_CASE).containsMatchIn(rawTarget)) name = name + " (Part 2)"

            tasks.add(
                PlannedTask(
                    name = name,
                    rawTarget = rawTarget,
                    designation = dso?.designation.orEmpty(),
                    raHours = dso?.raHours,
                    decDeg = dso?.decDeg,
                    raHms = dso?.raHours?.let { DsoCatalogParser.formatRaHms(it) }.orEmpty(),
                    decDms = dso?.decDeg?.let { DsoCatalogParser.formatDecDms(it) }.orEmpty(),
                    type = dso?.type.orEmpty(),
                    date = dateStr,
                    startTime = startStr,
                    endTime = endStr,
                    startEpoch = startEp,
                    endEpoch = endEp,
                    durationMin = durMin,
                    filter = fRes.name,
                    filterIndex = fRes.index,
                    shutter = shRes.name,
                    shutterIndex = shRes.index,
                    gain = gRes.name,
                    gainIndex = gRes.index,
                    frames = frames,
                    mosaic = r.mosaic,
                    horizontalScale = r.hScale,
                    verticalScale = r.vScale,
                    maxAltDeg = ev?.maxAltDeg,
                    verdict = ev?.verdict ?: "fair",
                    reasoning = rec?.reasoning.orEmpty(),
                    highlights = ev?.highlights.orEmpty(),
                    issues = ev?.issues.orEmpty(),
                    warnings = warns,
                    pushBlocked = r.blocked
                )
            )
        }
        if (tasks.isEmpty()) return null
        val blocked = tasks.count { it.pushBlocked }
        val summary = "Parsed ${tasks.size} scheduled target(s) from your text. Review & confirm before syncing to DWARF 3." +
            if (blocked > 0) " $blocked row(s) need a time fix before pushing." else ""
        return ParseResult(mode = "table_schedule", summary = summary, tasks = tasks)
    }
}

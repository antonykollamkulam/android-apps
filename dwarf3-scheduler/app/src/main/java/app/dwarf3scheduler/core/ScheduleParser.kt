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

data class ParseResult(
    val mode: String, // "empty", "table_schedule", "smart_request", "auto_plan"
    val summary: String,
    val tasks: List<PlannedTask>,
    val requestedReports: List<TargetEvaluation> = emptyList(),
    val recommendations: List<TargetEvaluation> = emptyList(),
    val warnings: List<String> = emptyList()
)

object ScheduleParser {
    private const val TIME_TOKEN = """(\d{1,2})(?::(\d{2}))?\s*(am|pm)?"""
    private val TIME_RANGE_RE = Regex("""${TIME_TOKEN}\s*(?:–|—|-|\bto\b)\s*${TIME_TOKEN}""", RegexOption.IGNORE_CASE)
    private val DURATION_RE = Regex("""\b(?:for\s+)?(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|minutes?|mins?|m)\b""", RegexOption.IGNORE_CASE)
    private val SHUTTER_RE = Regex("""\b(\d+(?:/\d+|\.\d+)?)\s*(?:sec(?:ond)?s?|s)\b""", RegexOption.IGNORE_CASE)
    private val GAIN_RE = Regex("""\bgain\s*[:=]?\s*(\d+)\b""", RegexOption.IGNORE_CASE)
    private val FRAMES_RE = Regex("""\b(\d+)\s*(?:frames?|shots?|subs?|exposures?|imgs?)\b""", RegexOption.IGNORE_CASE)
    private val MOSAIC_RE = Regex("""\bmosaic\s*(?:(\d+(?:\.\d+)?)\s*%?\s*[x×]\s*(\d+(?:\.\d+)?)\s*%?)?""", RegexOption.IGNORE_CASE)
    private val FILTER_RE = Regex("""\b(duo[- ]?band(?:\s+filter)?|dual[- ]?band|astro(?:\s+filter)?|vis(?:ible)?(?:\s+filter)?|ir[- ]?cut)\b""", RegexOption.IGNORE_CASE)
    private val MD_SEP_RE = Regex("""^[\|\-\s:]+$""")
    private val MULTI_SPACE_RE = Regex("""\s{2,}""")
    private val DIGITS_ONLY_RE = Regex("""\d+""")
    private val AGAIN_RE = Regex("""\b(again|same|repeat|cont\.?|part\s*\d+)\b""", RegexOption.IGNORE_CASE)
    private val WORD_AGAIN_RE = Regex("""\bagain\b""", RegexOption.IGNORE_CASE)
    private val DESIG_RE = Regex("""\b(M|NGC|IC|C|SH2)\s*[- ]?\s*(\d+[A-Z]?)\b""", RegexOption.IGNORE_CASE)
    private val BOILERPLATE_RE = Regex(
        """\b(i\s+want\s+to|i\s+need\s+to|please|can\s+you|let'?s|shoot|capture|image|photograph|schedule|plan|observe|target|point\s+to|today|tonight|this\s+evening|for\s+me|the|a|an|with|using|filter|shutter|gain|frames?|shots?|hours?|hrs?|mins?|minutes?|at|from|to|until)\b""",
        RegexOption.IGNORE_CASE
    )
    private val CHUNK_SPLIT_RE = Regex("""\b(?:and|then|plus)\b|[,+&;/]""", RegexOption.IGNORE_CASE)
    private val HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    private fun safeZone(tzName: String): ZoneId = try {
        ZoneId.of(tzName)
    } catch (_: Exception) {
        ZoneOffset.UTC
    }

    private fun to24h(hour: Int, minute: Int, meridiem: String?): Pair<Int, Int> {
        var h = hour
        if (!meridiem.isNullOrBlank()) {
            val m = meridiem.lowercase()
            if (m == "pm" && h != 12) h += 12
            else if (m == "am" && h == 12) h = 0
        }
        return (h % 24) to (minute % 60)
    }

    fun parseTimeRange(text: String): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
        val m = TIME_RANGE_RE.find(text) ?: return null
        val sh = m.groupValues[1].toInt()
        val sm = m.groupValues[2].toIntOrNull() ?: 0
        var sAmPm = m.groupValues[3].ifBlank { null }
        val eh = m.groupValues[4].toInt()
        val em = m.groupValues[5].toIntOrNull() ?: 0
        var eAmPm = m.groupValues[6].ifBlank { null }

        if (sAmPm == null && eAmPm != null) {
            sAmPm = if (sh <= eh || (eh == 12 && eAmPm.lowercase() == "pm")) {
                eAmPm
            } else {
                if (eAmPm.lowercase() == "am") "pm" else "am"
            }
        } else if (sAmPm != null && eAmPm == null) {
            eAmPm = sAmPm
        }
        return to24h(sh, sm, sAmPm) to to24h(eh, em, eAmPm)
    }

    private fun isHeaderRow(cells: List<String>): Boolean {
        val joined = cells.joinToString(" ") { it.lowercase().trim() }
        val words = listOf("time", "target", "object", "filter", "shutter", "exposure", "gain", "frames", "count", "mode")
        val count = words.count { w -> Regex("""\b$w\b""").containsMatchIn(joined) }
        return count >= 2 && !TIME_RANGE_RE.containsMatchIn(joined)
    }

    private fun splitTableRow(line: String): List<String>? {
        val s = line.trim()
        if (s.isEmpty()) return null
        if (MD_SEP_RE.matches(s)) return emptyList()
        if ('\t' in s) {
            return s.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
        }
        if ('|' in s && s.count { it == '|' } >= 2) {
            return s.trim('|').split('|').map { it.trim() }
        }
        if (s.count { it == ',' } >= 3) {
            return s.split(',').map { it.trim() }
        }
        val parts = MULTI_SPACE_RE.split(s).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 3) return parts
        return null
    }

    private fun resolveNightDatetimes(
        startHm: Pair<Int, Int>,
        endHm: Pair<Int, Int>,
        nightDate: LocalDate,
        tz: ZoneId,
        prevEndDt: ZonedDateTime?
    ): Pair<ZonedDateTime, ZonedDateTime> {
        var baseDate = nightDate
        if (startHm.first < 12) baseDate = baseDate.plusDays(1)
        var startDt = baseDate.atTime(startHm.first, startHm.second).atZone(tz)
        if (prevEndDt != null && startDt.isBefore(prevEndDt.minusHours(6))) {
            startDt = startDt.plusDays(1)
        }
        var endDt = startDt.toLocalDate().atTime(endHm.first, endHm.second).atZone(tz)
        if (!endDt.isAfter(startDt)) {
            endDt = endDt.plusDays(1)
        }
        return startDt to endDt
    }

    private fun parseTabularSchedule(
        text: String,
        nightDateStr: String,
        tzName: String,
        latDeg: Double,
        lonDeg: Double,
        minAltDeg: Double,
        mountMode: String,
        catalog: DsoCatalog
    ): ParseResult? {
        val tz = safeZone(tzName)
        val nightDate = LocalDate.parse(nightDateStr, DATE_FMT)
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return null

        var colMap = mutableMapOf<String, Int>()
        val tasks = mutableListOf<PlannedTask>()
        val globalWarnings = mutableListOf<String>()
        var prevEndDt: ZonedDateTime? = null
        var lastResolvedDso: DsoEntry? = null
        val seenNamedDsos = mutableMapOf<String, DsoEntry>()
        var timedRowsFound = 0

        for (line in lines) {
            val cells = splitTableRow(line)
            if (cells != null && cells.isEmpty()) continue
            if (cells != null && isHeaderRow(cells)) {
                colMap = mutableMapOf()
                cells.forEachIndexed { idx, h ->
                    val hl = h.lowercase()
                    when {
                        "time" in hl || "window" in hl -> colMap["time"] = idx
                        "target" in hl || "object" in hl || "dso" in hl || "name" in hl -> colMap["target"] = idx
                        "filter" in hl || "mode" in hl -> colMap["filter"] = idx
                        "shutter" in hl || "exp" in hl -> colMap["shutter"] = idx
                        "gain" in hl -> colMap["gain"] = idx
                        "frame" in hl || "count" in hl || "shot" in hl || "sub" in hl -> colMap["frames"] = idx
                        "mosaic" in hl -> colMap["mosaic"] = idx
                        hl == "ra" -> colMap["ra"] = idx
                        hl == "dec" -> colMap["dec"] = idx
                    }
                }
                continue
            }

            var timeRange = parseTimeRange(line)
            if (timeRange == null && !(cells != null && colMap.isNotEmpty())) {
                continue
            }
            timedRowsFound++
            val rowWarnings = mutableListOf<String>()

            var rawTarget = ""
            var rawFilter: String? = null
            var rawShutter: String? = null
            var rawGain: String? = null
            var rawFrames: String? = null
            var rawMosaic: String? = null
            var rawRa: String? = null
            var rawDec: String? = null

            if (cells != null && cells.size >= 2) {
                if (colMap.isNotEmpty()) {
                    fun getCol(k: String): String? = colMap[k]?.let { i -> cells.getOrNull(i) }
                    val timeCell = getCol("time") ?: line
                    timeRange = parseTimeRange(timeCell) ?: timeRange
                    rawTarget = getCol("target").orEmpty()
                    rawFilter = getCol("filter")
                    rawShutter = getCol("shutter")
                    rawGain = getCol("gain")
                    rawFrames = getCol("frames")
                    rawMosaic = getCol("mosaic")
                    rawRa = getCol("ra")
                    rawDec = getCol("dec")
                } else {
                    val timeIdx = cells.indexOfFirst { parseTimeRange(it) != null }.let { if (it >= 0) it else 0 }
                    val otherCells = cells.filterIndexed { i, _ -> i != timeIdx }
                    if (otherCells.isNotEmpty()) rawTarget = otherCells[0]
                    for (c in otherCells.drop(1)) {
                        when {
                            FILTER_RE.containsMatchIn(c) && rawFilter == null -> rawFilter = c
                            (SHUTTER_RE.containsMatchIn(c) || "/" in c) && rawShutter == null -> rawShutter = c
                            MOSAIC_RE.containsMatchIn(c) && rawMosaic == null -> rawMosaic = c
                            DIGITS_ONLY_RE.matches(c.trim()) -> {
                                val num = c.trim().toInt()
                                if (rawGain == null && num <= 240) rawGain = c
                                else if (rawFrames == null) rawFrames = c
                            }
                            GAIN_RE.containsMatchIn(c) -> rawGain = GAIN_RE.find(c)?.groupValues?.get(1)
                            FRAMES_RE.containsMatchIn(c) -> rawFrames = FRAMES_RE.find(c)?.groupValues?.get(1)
                        }
                    }
                }
            } else {
                var rem = TIME_RANGE_RE.replace(line, " ")
                FILTER_RE.find(rem)?.let { m ->
                    rawFilter = m.groupValues[1]
                    rem = rem.removeRange(m.range)
                }
                GAIN_RE.find(rem)?.let { m ->
                    rawGain = m.groupValues[1]
                    rem = rem.removeRange(m.range)
                }
                FRAMES_RE.find(rem)?.let { m ->
                    rawFrames = m.groupValues[1]
                    rem = rem.removeRange(m.range)
                }
                SHUTTER_RE.find(rem)?.let { m ->
                    rawShutter = m.groupValues[1]
                    rem = rem.removeRange(m.range)
                }
                MOSAIC_RE.find(rem)?.let { m ->
                    rawMosaic = m.value
                    rem = rem.removeRange(m.range)
                }
                rawTarget = rem.replace(Regex("""[,;|]+"""), " ").trim(' ', '-', '–', '—', ',', ':', ';')
            }

            if (timeRange == null) {
                rowWarnings.add("Could not parse time range for this line.")
                continue
            }

            val (startDt, endDt) = resolveNightDatetimes(timeRange.first, timeRange.second, nightDate, tz, prevEndDt)
            var startEp = startDt.toEpochSecond()
            var endEp = endDt.toEpochSecond()
            startEp -= startEp % 60L
            endEp -= endEp % 60L
            val durMin = max(1, ((endEp - startEp) / 60L).toInt())

            if (prevEndDt != null) {
                val gapMin = (Duration.between(prevEndDt, startDt).seconds / 60L).toInt()
                if (gapMin < 0) {
                    rowWarnings.add("Overlaps previous target by ${-gapMin} min — DWARF 3 requires at least ${DwarfTables.TASK_GAP_MIN} min gap.")
                } else if (gapMin < DwarfTables.TASK_GAP_MIN) {
                    rowWarnings.add("Only $gapMin min gap after previous target (DWARF 3 recommends ≥ ${DwarfTables.TASK_GAP_MIN} min).")
                }
            }
            prevEndDt = endDt

            var (dso, _) = catalog.resolve(rawTarget)
            if (dso == null) {
                val cleanedRef = AGAIN_RE.replace(rawTarget, "").trim().lowercase()
                if (cleanedRef.isEmpty() && lastResolvedDso != null) {
                    dso = lastResolvedDso
                } else if (cleanedRef.isNotEmpty()) {
                    for ((prevLabel, prevDso) in seenNamedDsos) {
                        if (cleanedRef in prevLabel || prevLabel in cleanedRef) {
                            dso = prevDso
                            break
                        }
                    }
                }
            }

            val raH = if (!rawRa.isNullOrBlank()) DsoCatalogParser.parseRaHours(rawRa) else dso?.raHours
            val decD = if (!rawDec.isNullOrBlank()) DsoCatalogParser.parseDecDeg(rawDec) else dso?.decDeg

            if (dso != null) {
                lastResolvedDso = dso
                seenNamedDsos[rawTarget.lowercase()] = dso
                seenNamedDsos[dso.friendlyName.lowercase()] = dso
            } else {
                rowWarnings.add("Could not find '$rawTarget' in DSO catalog — please pick target or enter RA/Dec.")
            }

            val rec = dso?.let { DwarfTables.recommendSettings(it, durationMin = durMin, mountMode = mountMode) }

            val filterRes = when {
                !rawFilter.isNullOrBlank() -> DwarfTables.normalizeFilter(rawFilter).also { r -> r.warning?.let { rowWarnings.add(it) } }
                rec != null -> FilterResult(rec.filter, rec.filterModeIndex)
                else -> DwarfTables.normalizeFilter("Astro Filter")
            }
            val shutterRes = when {
                !rawShutter.isNullOrBlank() -> DwarfTables.normalizeShutter(rawShutter).also { r -> r.warning?.let { rowWarnings.add(it) } }
                rec != null -> ShutterResult(rec.shutter, rec.shutterIndex, rec.shutterSeconds)
                else -> DwarfTables.normalizeShutter("15")
            }
            val gainRes = when {
                !rawGain.isNullOrBlank() -> DwarfTables.normalizeGain(rawGain).also { r -> r.warning?.let { rowWarnings.add(it) } }
                rec != null -> GainResult(rec.gain, rec.gainIndex)
                else -> DwarfTables.normalizeGain("60")
            }

            val frames = rawFrames?.let { DIGITS_ONLY_RE.find(it)?.value?.toIntOrNull() }
                ?: DwarfTables.estimateFrames(durMin, shutterRes.seconds)

            var mosaic = false
            var hScale = 100
            var vScale = 100
            if (!rawMosaic.isNullOrBlank()) {
                MOSAIC_RE.find(rawMosaic)?.let { mm ->
                    mosaic = true
                    val g1 = mm.groupValues[1].toDoubleOrNull()
                    val g2 = mm.groupValues[2].toDoubleOrNull()
                    if (g1 != null && g2 != null) {
                        hScale = max(100, min(180, (if (g1 <= 3.0) g1 * 100.0 else g1).roundToInt()))
                        vScale = max(100, min(180, (if (g2 <= 3.0) g2 * 100.0 else g2).roundToInt()))
                    } else {
                        hScale = 130
                        vScale = 130
                    }
                }
            }

            rowWarnings.addAll(AstronomyEngine.daylightWindowWarnings(latDeg, lonDeg, tzName, startEp, endEp))

            val ev = dso?.let {
                AstronomyEngine.evaluateTargetWindow(
                    dso = it,
                    latDeg = latDeg,
                    lonDeg = lonDeg,
                    tzName = tzName,
                    windowStartS = startEp,
                    windowEndS = endEp,
                    minAltDeg = minAltDeg,
                    mountMode = mountMode
                )
            }
            if (ev != null && !ev.viable) {
                rowWarnings.addAll(ev.issues)
            }

            var cleanName = dso?.friendlyName ?: rawTarget
            if (dso != null && WORD_AGAIN_RE.containsMatchIn(rawTarget)) {
                cleanName = "${dso.friendlyName} (Part 2)"
            }

            tasks.add(
                PlannedTask(
                    name = cleanName,
                    rawTarget = rawTarget,
                    designation = dso?.designation.orEmpty(),
                    raHours = raH,
                    decDeg = decD,
                    raHms = raH?.let { DsoCatalogParser.formatRaHms(it) }.orEmpty(),
                    decDms = decD?.let { DsoCatalogParser.formatDecDms(it) }.orEmpty(),
                    type = dso?.type.orEmpty(),
                    date = startDt.format(DATE_FMT),
                    startTime = startDt.format(HHMM_FMT),
                    endTime = endDt.format(HHMM_FMT),
                    startEpoch = startEp,
                    endEpoch = endEp,
                    durationMin = durMin,
                    filter = filterRes.name,
                    filterIndex = filterRes.index,
                    shutter = shutterRes.name,
                    shutterIndex = shutterRes.index,
                    gain = gainRes.name,
                    gainIndex = gainRes.index,
                    frames = frames,
                    mosaic = mosaic,
                    horizontalScale = hScale,
                    verticalScale = vScale,
                    maxAltDeg = ev?.maxAltDeg,
                    verdict = ev?.verdict ?: "fair",
                    reasoning = rec?.reasoning.orEmpty(),
                    highlights = ev?.highlights.orEmpty(),
                    issues = ev?.issues.orEmpty(),
                    warnings = rowWarnings
                )
            )
        }

        if (timedRowsFound == 0 || tasks.isEmpty()) return null
        return ParseResult(
            mode = "table_schedule",
            summary = "Parsed ${tasks.size} scheduled target(s) from your text. Review & confirm before syncing to DWARF 3.",
            tasks = tasks,
            warnings = globalWarnings
        )
    }

    private fun extractNlTargets(text: String, catalog: DsoCatalog): List<DsoEntry> {
        val found = mutableListOf<DsoEntry>()
        val seen = mutableSetOf<String>()

        for (m in DESIG_RE.findAll(text)) {
            val dso = catalog.getByDesignation("${m.groupValues[1]} ${m.groupValues[2]}")
            if (dso != null && seen.add(dso.designation)) {
                found.add(dso)
            }
        }

        var cleaned = BOILERPLATE_RE.replace(text, " ")
        cleaned = TIME_RANGE_RE.replace(cleaned, " ")
        cleaned = SHUTTER_RE.replace(cleaned, " ")
        cleaned = GAIN_RE.replace(cleaned, " ")
        cleaned = FRAMES_RE.replace(cleaned, " ")
        cleaned = FILTER_RE.replace(cleaned, " ")
        cleaned = DURATION_RE.replace(cleaned, " ")
        cleaned = Regex("""\b\d+\b""").replace(cleaned, " ")

        val chunks = CHUNK_SPLIT_RE.split(cleaned)
            .map { it.trim(' ', '.', '!', '?', ',', ';', ':', '-') }
            .filter { it.length >= 3 }

        for (chunk in chunks) {
            val (dso, conf) = catalog.resolve(chunk)
            if (dso != null && conf >= 0.72 && seen.add(dso.designation)) {
                found.add(dso)
            } else {
                val words = chunk.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                for (n in listOf(3, 2, 1)) {
                    for (i in 0..(words.size - n)) {
                        val gram = words.subList(i, i + n).joinToString(" ")
                        if (gram.length < 4) continue
                        val (dso2, conf2) = catalog.resolve(gram)
                        if (dso2 != null && conf2 >= 0.76 && seen.add(dso2.designation)) {
                            found.add(dso2)
                        }
                    }
                }
            }
        }
        return found
    }

    fun parseUserRequest(
        text: String,
        nightDateStr: String,
        tzName: String,
        latDeg: Double,
        lonDeg: Double,
        windowStartS: Long,
        windowEndS: Long,
        catalog: DsoCatalog,
        minAltDeg: Double = 25.0,
        mountMode: String = "alt_az"
    ): ParseResult {
        val raw = text.trim()
        if (raw.isEmpty()) {
            return ParseResult(
                mode = "empty",
                summary = "Enter a schedule table or type what you want to shoot (e.g. 'Shoot Rosetta tonight').",
                tasks = emptyList()
            )
        }

        ContentScheduleParser.parse(
            text = raw,
            nightDateStr = nightDateStr,
            tzName = tzName,
            latDeg = latDeg,
            lonDeg = lonDeg,
            minAltDeg = minAltDeg,
            mountMode = mountMode,
            catalog = catalog
        )?.let { return it }

        parseTabularSchedule(
            text = raw,
            nightDateStr = nightDateStr,
            tzName = tzName,
            latDeg = latDeg,
            lonDeg = lonDeg,
            minAltDeg = minAltDeg,
            mountMode = mountMode,
            catalog = catalog
        )?.let { return it }

        val targets = extractNlTargets(raw, catalog)
        val plan = AstronomyEngine.buildTonightPlan(
            latDeg = latDeg,
            lonDeg = lonDeg,
            tzName = tzName,
            windowStartS = windowStartS,
            windowEndS = windowEndS,
            catalog = catalog,
            mountMode = mountMode,
            minAltDeg = minAltDeg,
            maxTargets = if (targets.isNotEmpty()) targets.size else 4,
            requestedDsos = targets.ifEmpty { null }
        )

        val summary = if (targets.isEmpty()) {
            "No specific target named — built an automatic tonight plan with ${plan.tasks.size} top target(s)."
        } else {
            val unviable = plan.requestedReports.filter { !it.viable }
            if (unviable.isNotEmpty() && plan.tasks.isEmpty()) {
                val names = unviable.joinToString(", ") { it.dso.friendlyName }
                "$names will not work well tonight from your location. See top alternatives below."
            } else if (unviable.isNotEmpty()) {
                val bad = unviable.joinToString(", ") { it.dso.friendlyName }
                "Scheduled ${plan.tasks.size} viable target(s). Warning: $bad will not work well tonight."
            } else {
                "Planned ${plan.tasks.size} target(s) in ${if (mountMode == "eq") "EQ" else "Alt-Az"} mode. Review & confirm before pushing."
            }
        }

        return ParseResult(
            mode = if (targets.isNotEmpty()) "smart_request" else "auto_plan",
            summary = summary,
            tasks = plan.tasks,
            requestedReports = plan.requestedReports,
            recommendations = plan.recommendations
        )
    }
}

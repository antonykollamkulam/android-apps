package app.dwarf3scheduler.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ExposureStep(val index: Int, val name: String, val seconds: Double)
data class FilterOption(val index: Int, val name: String, val shortName: String)

data class ShutterResult(
    val name: String,
    val index: Int,
    val seconds: Double,
    val warning: String? = null
)

data class GainResult(
    val name: String,
    val index: Int,
    val warning: String? = null
)

data class FilterResult(
    val name: String,
    val index: Int,
    val warning: String? = null
)

data class RecommendedSettings(
    val filter: String,
    val filterModeIndex: Int,
    val shutter: String,
    val shutterIndex: Int,
    val shutterSeconds: Double,
    val gain: String,
    val gainIndex: Int,
    val frames: Int,
    val mosaic: Boolean,
    val horizontalScale: Int,
    val verticalScale: Int,
    val mountMode: String,
    val reasoning: String
)

object DwarfTables {
    val ALLOWED_EXPOSURES_D3: List<ExposureStep> = listOf(
        ExposureStep(0, "1/10000", 1.0 / 10000.0),
        ExposureStep(3, "1/8000", 1.0 / 8000.0),
        ExposureStep(6, "1/6400", 1.0 / 6400.0),
        ExposureStep(9, "1/5000", 1.0 / 5000.0),
        ExposureStep(12, "1/4000", 1.0 / 4000.0),
        ExposureStep(15, "1/3200", 1.0 / 3200.0),
        ExposureStep(18, "1/2500", 1.0 / 2500.0),
        ExposureStep(21, "1/2000", 1.0 / 2000.0),
        ExposureStep(24, "1/1600", 1.0 / 1600.0),
        ExposureStep(27, "1/1250", 1.0 / 1250.0),
        ExposureStep(30, "1/1000", 1.0 / 1000.0),
        ExposureStep(33, "1/800", 1.0 / 800.0),
        ExposureStep(36, "1/640", 1.0 / 640.0),
        ExposureStep(39, "1/500", 1.0 / 500.0),
        ExposureStep(42, "1/400", 1.0 / 400.0),
        ExposureStep(45, "1/320", 1.0 / 320.0),
        ExposureStep(48, "1/250", 1.0 / 250.0),
        ExposureStep(51, "1/200", 1.0 / 200.0),
        ExposureStep(54, "1/160", 1.0 / 160.0),
        ExposureStep(57, "1/125", 1.0 / 125.0),
        ExposureStep(60, "1/100", 1.0 / 100.0),
        ExposureStep(63, "1/80", 1.0 / 80.0),
        ExposureStep(66, "1/60", 1.0 / 60.0),
        ExposureStep(69, "1/50", 1.0 / 50.0),
        ExposureStep(72, "1/40", 1.0 / 40.0),
        ExposureStep(75, "1/30", 1.0 / 30.0),
        ExposureStep(78, "1/25", 1.0 / 25.0),
        ExposureStep(81, "1/20", 1.0 / 20.0),
        ExposureStep(84, "1/15", 1.0 / 15.0),
        ExposureStep(87, "1/13", 1.0 / 13.0),
        ExposureStep(90, "1/10", 1.0 / 10.0),
        ExposureStep(93, "1/8", 1.0 / 8.0),
        ExposureStep(96, "1/6", 1.0 / 6.0),
        ExposureStep(99, "1/5", 1.0 / 5.0),
        ExposureStep(102, "1/4", 1.0 / 4.0),
        ExposureStep(105, "1/3", 1.0 / 3.0),
        ExposureStep(108, "0.4", 0.4),
        ExposureStep(111, "0.5", 0.5),
        ExposureStep(114, "0.6", 0.6),
        ExposureStep(117, "0.8", 0.8),
        ExposureStep(120, "1", 1.0),
        ExposureStep(123, "1.3", 1.3),
        ExposureStep(126, "1.6", 1.6),
        ExposureStep(129, "2", 2.0),
        ExposureStep(132, "2.5", 2.5),
        ExposureStep(135, "3.2", 3.2),
        ExposureStep(138, "4", 4.0),
        ExposureStep(141, "5", 5.0),
        ExposureStep(144, "6", 6.0),
        ExposureStep(147, "8", 8.0),
        ExposureStep(150, "10", 10.0),
        ExposureStep(153, "13", 13.0),
        ExposureStep(156, "15", 15.0),
        ExposureStep(159, "30", 30.0),
        ExposureStep(160, "45", 45.0),
        ExposureStep(162, "60", 60.0),
        ExposureStep(163, "90", 90.0),
        ExposureStep(165, "120", 120.0)
    )

    val ASTRO_SHUTTER_OPTIONS: List<String> = listOf("5", "8", "10", "13", "15", "30", "45", "60", "90", "120")

    val ALLOWED_GAINS_D3: List<Int> = listOf(0, 2, 5) + (10..240 step 10).toList()

    val ALLOWED_FILTERS_D3: List<FilterOption> = listOf(
        FilterOption(0, "VIS Filter", "VIS"),
        FilterOption(1, "Astro Filter", "Astro"),
        FilterOption(2, "Duo-Band Filter", "Duo-Band")
    )

    const val DWARF3_FRAME_OVERHEAD_S = 2.1
    const val TASK_GAP_MIN = 5
    const val DWARF3_TELE_FOV_W_ARCMIN = 144.0
    const val DWARF3_TELE_FOV_H_ARCMIN = 81.0

    val SCHEDULE_ERROR_CODES: Map<Int, String> = mapOf(
        0 to "OK",
        -16300 to "Device ID mismatch (verify DWARF 3 model ID)",
        -16301 to "Invalid shooting duration (window must be whole minutes in the future)",
        -16302 to "Time conflict with an existing schedule on the DWARF 3",
        -16305 to "DWARF 3 database error while saving schedule",
        -16306 to "Schedule password error",
        -16307 to "DWARF 3 is currently shooting a scheduled session",
        -16308 to "Start time is more than 12 hours away (DWARF 3 rejects >12h advance sync)",
        -16309 to "DWARF 3 is busy with another task",
        -16310 to "Scheduled session was interrupted",
        -16311 to "Schedule not synced"
    )

    private val exposureByName: Map<String, ExposureStep> = ALLOWED_EXPOSURES_D3.associateBy { it.name }
    private val filterByName: Map<String, FilterOption> = ALLOWED_FILTERS_D3.associateBy { it.name.lowercase() }

    private val gluedSuffixRe = Regex("""(?<=\d)\s*(?:seconds|second|secs|sec|s)\b""")
    private val leadingSuffixRe = Regex("""^(?:seconds|second|secs|sec|s)\b""")
    private val nonNumericRe = Regex("""[^0-9.]""")

    fun describeError(code: Int): String = SCHEDULE_ERROR_CODES[code] ?: "Error code $code"

    fun normalizeShutter(raw: String?, defaultName: String = "15"): ShutterResult {
        val defaultEntry = exposureByName[defaultName] ?: exposureByName.getValue("15")
        if (raw.isNullOrBlank()) {
            return ShutterResult(defaultEntry.name, defaultEntry.index, defaultEntry.seconds, null)
        }
        var text = raw.trim().lowercase()
        text = gluedSuffixRe.replace(text, "").trim()
        text = leadingSuffixRe.replace(text, "").trim()
        text = text.replace("″", "").replace("\"", "").trim()

        exposureByName[text]?.let {
            return ShutterResult(it.name, it.index, it.seconds, null)
        }

        val value: Double? = if ("/" in text) {
            val parts = text.split("/", limit = 2)
            val num = parts[0].toDoubleOrNull()
            val den = parts[1].toDoubleOrNull()
            if (num != null && den != null && den != 0.0) num / den else null
        } else {
            text.toDoubleOrNull()
        }

        if (value == null || value <= 0.0) {
            return ShutterResult(
                defaultEntry.name,
                defaultEntry.index,
                defaultEntry.seconds,
                "Unrecognized shutter '$raw', defaulted to ${defaultName}s"
            )
        }

        val nearest = ALLOWED_EXPOSURES_D3.minBy { abs(it.seconds - value) }
        val warning = if (abs(nearest.seconds - value) / max(value, 1e-6) > 0.02) {
            "Snapped shutter $raw to nearest DWARF 3 step (${nearest.name}s)"
        } else null
        return ShutterResult(nearest.name, nearest.index, nearest.seconds, warning)
    }

    fun normalizeGain(raw: String?, defaultVal: Int = 60): GainResult {
        if (raw.isNullOrBlank()) {
            return GainResult(defaultVal.toString(), defaultVal, null)
        }
        val cleaned = nonNumericRe.replace(raw, "")
        val parsed = cleaned.toDoubleOrNull()?.roundToInt()
            ?: return GainResult(defaultVal.toString(), defaultVal, "Unrecognized gain '$raw', defaulted to $defaultVal")

        val clamped = max(0, min(240, parsed))
        val nearest = ALLOWED_GAINS_D3.minBy { abs(it - clamped) }
        val warning = if (nearest != parsed) {
            "Snapped gain $raw to nearest DWARF 3 step ($nearest)"
        } else null
        return GainResult(nearest.toString(), nearest, warning)
    }

    fun normalizeFilter(raw: String?, defaultName: String = "Astro Filter"): FilterResult {
        val def = filterByName[defaultName.lowercase()] ?: ALLOWED_FILTERS_D3[1]
        if (raw.isNullOrBlank()) {
            return FilterResult(def.name, def.index, null)
        }
        val text = raw.trim().lowercase()
        filterByName[text]?.let {
            return FilterResult(it.name, it.index, null)
        }
        if (text.trim() == "ho" || listOf("duo", "dual", "narrow", "nb", "ha", "oiii", "o3").any { it in text }) {
            val f = ALLOWED_FILTERS_D3[2]
            return FilterResult(f.name, f.index, null)
        }
        if (listOf("vis", "visible", "ir cut", "ir-cut", "ircut", "uv/ir").any { it in text }) {
            val f = ALLOWED_FILTERS_D3[0]
            return FilterResult(f.name, f.index, null)
        }
        if (listOf("astro", "broad", "ir pass", "ir-pass", "irpass", "rgb", "osc").any { it in text }) {
            val f = ALLOWED_FILTERS_D3[1]
            return FilterResult(f.name, f.index, null)
        }
        return FilterResult(def.name, def.index, "Unrecognized filter '$raw', defaulted to ${def.name}")
    }

    fun estimateFrames(durationMin: Int, shutterSeconds: Double): Int {
        if (durationMin <= 0 || shutterSeconds <= 0.0) return 0
        val cadence = shutterSeconds + DWARF3_FRAME_OVERHEAD_S
        val raw = ((durationMin * 60.0) / cadence).roundToInt()
        return if (raw >= 20) max(5, (raw / 5.0).roundToInt() * 5) else max(1, raw)
    }

    fun estimateDurationMin(frames: Int, shutterSeconds: Double): Int {
        if (frames <= 0 || shutterSeconds <= 0.0) return 60
        val cadence = shutterSeconds + DWARF3_FRAME_OVERHEAD_S
        val mins = ceil((frames * cadence) / 60.0).toInt()
        return max(5, mins)
    }

    private data class SpecialProfile(
        val filter: String,
        val gainAltAz: Int,
        val gainEq: Int,
        val shutterAltAz: String,
        val shutterEq: String,
        val note: String
    )

    private val specialProfiles = mapOf(
        "M 42" to SpecialProfile(
            "Duo-Band Filter", 60, 60, "15", "15",
            "Very bright Trapezium core — 15s at Gain 60 avoids blowing out the core even in EQ mode."
        ),
        "M 45" to SpecialProfile(
            "Astro Filter", 60, 60, "15", "30",
            "Blue reflection nebula — Astro Filter preserves broadband blue dust (avoid Duo-Band)."
        ),
        "M 31" to SpecialProfile(
            "Astro Filter", 60, 60, "15", "30",
            "Broadband spiral galaxy — Astro Filter captures starlight and dust lanes cleanly."
        ),
        "NGC 2237" to SpecialProfile(
            "Duo-Band Filter", 80, 60, "15", "60",
            "Rosette is an H-alpha/OIII emission nebula — Duo-Band dramatically boosts contrast even under moonlight."
        ),
        "NGC 2264" to SpecialProfile(
            "Duo-Band Filter", 80, 60, "15", "60",
            "Christmas Tree & Cone Nebula is emission-rich — Duo-Band brings out faint H-alpha filaments."
        ),
        "IC 434" to SpecialProfile(
            "Duo-Band Filter", 80, 60, "15", "60",
            "Horsehead & Flame Nebula — Duo-Band suppresses Alnitak glare and isolates the red emission curtain."
        )
    )

    fun recommendSettings(
        dso: DsoEntry,
        durationMin: Int = 90,
        mountMode: String = "alt_az",
        moonIllumPct: Double = 0.0,
        moonSepDeg: Double = 90.0
    ): RecommendedSettings {
        val designation = dso.designation.trim().uppercase()
        val objType = dso.type.lowercase()
        val typeCat = dso.typeCategory.lowercase()
        val sizeMax = dso.sizeMaxArcmin
        val isEq = mountMode.lowercase() == "eq"

        val reasons = mutableListOf<String>()
        val filterName: String
        val gainVal: Int
        val shutterName: String

        val prof = specialProfiles[designation]
        if (prof != null) {
            filterName = prof.filter
            gainVal = if (isEq) prof.gainEq else prof.gainAltAz
            shutterName = if (isEq) prof.shutterEq else prof.shutterAltAz
            reasons.add(prof.note)
        } else {
            var isEmission = listOf("hii", "emission", "planetary", "supernova", "snr", "nebula").any { it in objType } &&
                listOf("reflection", "dark", "galaxy").none { it in objType }
            if (typeCat == "nebulae" && listOf("reflection", "dark").none { it in objType }) {
                isEmission = true
            }
            if (isEmission) {
                filterName = "Duo-Band Filter"
                gainVal = if (isEq) 60 else 80
                shutterName = if (isEq) "60" else "15"
                reasons.add("${dso.type.ifBlank { "Emission nebula" }} responds strongly to Duo-Band (Ha/OIII).")
            } else if ("cluster" in objType || typeCat == "clusters") {
                filterName = "Astro Filter"
                gainVal = 60
                shutterName = if (isEq) "30" else "15"
                reasons.add("Star cluster — Astro Filter and Gain 60 preserve natural star colors and prevent saturation.")
            } else {
                filterName = "Astro Filter"
                gainVal = 60
                shutterName = if (isEq) "30" else "15"
                reasons.add("${dso.type.ifBlank { "Broadband target" }} needs full-spectrum light — use Astro Filter (not Duo-Band).")
            }
        }

        if (isEq) {
            reasons.add("EQ Mode: ${shutterName}s subs at Gain $gainVal maximize signal with zero field rotation.")
        } else {
            reasons.add("Normal (Alt-Az) Mode: ${shutterName}s subs at Gain $gainVal keep stars round without field rotation.")
        }

        if (moonIllumPct >= 55.0) {
            if (filterName == "Duo-Band Filter") {
                reasons.add("Moon is ${moonIllumPct.roundToInt()}% illuminated — Duo-Band helps cut lunar skyglow.")
            } else {
                reasons.add("Moon is ${moonIllumPct.roundToInt()}% illuminated (${moonSepDeg.roundToInt()}° away) — broadband contrast will be slightly reduced.")
            }
        }

        var mosaic = false
        var hScale = 100
        var vScale = 100
        if (sizeMax >= 120.0) {
            mosaic = true
            hScale = 140
            vScale = 140
            reasons.add("Large target (${sizeMax.roundToInt()}′) — 140%×140% mosaic recommended for comfortable framing.")
        }

        val s = normalizeShutter(shutterName)
        val g = normalizeGain(gainVal.toString())
        val f = normalizeFilter(filterName)
        val frames = estimateFrames(durationMin, s.seconds)

        return RecommendedSettings(
            filter = f.name,
            filterModeIndex = f.index,
            shutter = s.name,
            shutterIndex = s.index,
            shutterSeconds = s.seconds,
            gain = g.name,
            gainIndex = g.index,
            frames = frames,
            mosaic = mosaic,
            horizontalScale = hScale,
            verticalScale = vScale,
            mountMode = if (isEq) "eq" else "alt_az",
            reasoning = reasons.joinToString(" ")
        )
    }
}

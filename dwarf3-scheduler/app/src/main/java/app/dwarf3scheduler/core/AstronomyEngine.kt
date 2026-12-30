package app.dwarf3scheduler.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class MoonPos(val raHours: Double, val decDeg: Double, val illumPct: Double)

data class NightWindow(
    val nightDate: String,
    val timezone: String,
    val sunset: String?,
    val dusk: String?,
    val astroDusk: String?,
    val astroDawn: String?,
    val dawn: String?,
    val sunrise: String?,
    val duskEpoch: Long,
    val dawnEpoch: Long,
    val moonIllumPct: Double,
    val moonAltMidnight: Double
)

data class CurvePoint(
    val localLabel: String,
    val epoch: Long,
    val alt: Double,
    val dark: Boolean
)

data class TargetEvaluation(
    val dso: DsoEntry,
    val viable: Boolean,
    val verdict: String,
    val score: Double,
    val maxAltDeg: Double,
    val peakTime: String?,
    val visibleMinutes: Int,
    val bestStartEpoch: Long,
    val bestEndEpoch: Long,
    val moonIllumPct: Double,
    val moonSepDeg: Double,
    val recommendedSettings: RecommendedSettings,
    val highlights: List<String>,
    val issues: List<String>,
    val curve: List<CurvePoint>
)

data class PlannedTask(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val rawTarget: String,
    val designation: String,
    val raHours: Double?,
    val decDeg: Double?,
    val raHms: String,
    val decDms: String,
    val type: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val startEpoch: Long,
    val endEpoch: Long,
    val durationMin: Int,
    val filter: String,
    val filterIndex: Int,
    val shutter: String,
    val shutterIndex: Int,
    val gain: String,
    val gainIndex: Int,
    val frames: Int,
    val mosaic: Boolean = false,
    val horizontalScale: Int = 100,
    val verticalScale: Int = 100,
    val maxAltDeg: Double? = null,
    val verdict: String = "fair",
    val reasoning: String = "",
    val highlights: List<String> = emptyList(),
    val issues: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val pushBlocked: Boolean = false
)

data class TonightPlanResult(
    val tasks: List<PlannedTask>,
    val requestedReports: List<TargetEvaluation>,
    val recommendations: List<TargetEvaluation>
)

object AstronomyEngine {
    private const val DEG2RAD = PI / 180.0
    private const val RAD2DEG = 180.0 / PI
    private val HHMM_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val AMPM_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    private fun safeZone(tzName: String): ZoneId = try {
        ZoneId.of(tzName)
    } catch (_: Exception) {
        ZoneOffset.UTC
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun mod360(x: Double): Double = ((x % 360.0) + 360.0) % 360.0
    private fun mod24(x: Double): Double = ((x % 24.0) + 24.0) % 24.0

    fun julianDate(epochSeconds: Long): Double = epochSeconds.toDouble() / 86400.0 + 2440587.5

    fun localSiderealDeg(jd: Double, lonDeg: Double): Double {
        val d = jd - 2451545.0
        val gmst = mod360(280.46061837 + 360.98564736629 * d)
        return mod360(gmst + lonDeg)
    }

    fun radecToAltAz(raHours: Double, decDeg: Double, latDeg: Double, lonDeg: Double, epochSeconds: Long): Pair<Double, Double> {
        val jd = julianDate(epochSeconds)
        val lstDeg = localSiderealDeg(jd, lonDeg)
        val haRad = mod360(lstDeg - raHours * 15.0) * DEG2RAD
        val decRad = decDeg * DEG2RAD
        val latRad = latDeg * DEG2RAD

        val sinAlt = max(-1.0, min(1.0, sin(decRad) * sin(latRad) + cos(decRad) * cos(latRad) * cos(haRad)))
        val altRad = asin(sinAlt)

        val cosAlt = max(1e-9, cos(altRad))
        val cosAz = max(-1.0, min(1.0, (sin(decRad) - sin(altRad) * sin(latRad)) / (cosAlt * max(1e-9, cos(latRad)))))
        var azDeg = acos(cosAz) * RAD2DEG
        if (sin(haRad) > 0.0) azDeg = 360.0 - azDeg
        return (altRad * RAD2DEG) to azDeg
    }

    fun sunRadec(epochSeconds: Long): Pair<Double, Double> {
        val d = julianDate(epochSeconds) - 2451545.0
        val g = mod360(357.529 + 0.98560028 * d)
        val q = mod360(280.459 + 0.98564736 * d)
        val lSun = mod360(q + 1.915 * sin(g * DEG2RAD) + 0.020 * sin(2.0 * g * DEG2RAD))
        val eps = (23.439 - 0.00000036 * d) * DEG2RAD
        val lRad = lSun * DEG2RAD
        val raRad = atan2(cos(eps) * sin(lRad), cos(lRad))
        val decRad = asin(max(-1.0, min(1.0, sin(eps) * sin(lRad))))
        return mod24(raRad * RAD2DEG / 15.0) to (decRad * RAD2DEG)
    }

    fun angularSeparationDeg(ra1H: Double, dec1D: Double, ra2H: Double, dec2D: Double): Double {
        val r1 = ra1H * 15.0 * DEG2RAD
        val d1 = dec1D * DEG2RAD
        val r2 = ra2H * 15.0 * DEG2RAD
        val d2 = dec2D * DEG2RAD
        val cosSep = sin(d1) * sin(d2) + cos(d1) * cos(d2) * cos(r1 - r2)
        return acos(max(-1.0, min(1.0, cosSep))) * RAD2DEG
    }

    fun moonPosition(epochSeconds: Long): MoonPos {
        val d = julianDate(epochSeconds) - 2451545.0
        val l = mod360(218.316 + 13.176396 * d)
        val m = mod360(134.963 + 13.064993 * d)
        val f = mod360(93.272 + 13.229350 * d)

        val lonEcl = l + 6.289 * sin(m * DEG2RAD)
        val latEcl = 5.128 * sin(f * DEG2RAD)
        val eps = 23.439 * DEG2RAD
        val lonR = lonEcl * DEG2RAD
        val latR = latEcl * DEG2RAD

        val raRad = atan2(sin(lonR) * cos(eps) - tan(latR) * sin(eps), cos(lonR))
        val decRad = asin(max(-1.0, min(1.0, sin(latR) * cos(eps) + cos(latR) * sin(eps) * sin(lonR))))
        val raH = mod24(raRad * RAD2DEG / 15.0)
        val decD = decRad * RAD2DEG

        val (sunRa, sunDec) = sunRadec(epochSeconds)
        val elong = angularSeparationDeg(raH, decD, sunRa, sunDec)
        val illum = (1.0 - cos(elong * DEG2RAD)) / 2.0 * 100.0
        return MoonPos(raH, decD, round1(illum))
    }

    fun getNightWindow(
        latDeg: Double,
        lonDeg: Double,
        tzName: String,
        refEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        sunLimitDeg: Double = -12.0
    ): NightWindow {
        val tz = safeZone(tzName)
        val nowLocal = Instant.ofEpochSecond(refEpochSeconds).atZone(tz)
        val anchorDate: LocalDate = if (nowLocal.hour < 6) nowLocal.toLocalDate().minusDays(1) else nowLocal.toLocalDate()
        val noonEpoch = anchorDate.atTime(12, 0).atZone(tz).toEpochSecond()

        var sunsetEp: Long? = null
        var duskEp: Long? = null
        var astroDuskEp: Long? = null
        var astroDawnEp: Long? = null
        var dawnEp: Long? = null
        var sunriseEp: Long? = null

        var prevAlt: Double? = null
        for (step in 0..(24 * 12)) {
            val ep = noonEpoch + step * 5L * 60L
            val (sRa, sDec) = sunRadec(ep)
            val alt = radecToAltAz(sRa, sDec, latDeg, lonDeg, ep).first
            if (prevAlt != null) {
                if (prevAlt >= -0.833 && alt < -0.833 && sunsetEp == null) sunsetEp = ep
                if (prevAlt >= sunLimitDeg && alt < sunLimitDeg && duskEp == null) duskEp = ep
                if (prevAlt >= -18.0 && alt < -18.0 && astroDuskEp == null) astroDuskEp = ep
                if (prevAlt < -18.0 && alt >= -18.0 && astroDuskEp != null && astroDawnEp == null) astroDawnEp = ep
                if (prevAlt < sunLimitDeg && alt >= sunLimitDeg && duskEp != null && dawnEp == null) dawnEp = ep
                if (prevAlt < -0.833 && alt >= -0.833 && sunsetEp != null && sunriseEp == null) sunriseEp = ep
            }
            prevAlt = alt
        }

        val finalDusk = duskEp ?: (noonEpoch + 7L * 3600L)
        val finalDawn = dawnEp ?: (noonEpoch + 17L * 3600L)
        val midNight = finalDusk + (finalDawn - finalDusk) / 2L
        val moon = moonPosition(midNight)
        val moonAlt = radecToAltAz(moon.raHours, moon.decDeg, latDeg, lonDeg, midNight).first

        fun fmt(ep: Long?): String? = ep?.let { Instant.ofEpochSecond(it).atZone(tz).format(HHMM_FMT) }

        return NightWindow(
            nightDate = anchorDate.format(DATE_FMT),
            timezone = tzName,
            sunset = fmt(sunsetEp),
            dusk = fmt(finalDusk),
            astroDusk = fmt(astroDuskEp),
            astroDawn = fmt(astroDawnEp),
            dawn = fmt(finalDawn),
            sunrise = fmt(sunriseEp),
            duskEpoch = finalDusk,
            dawnEpoch = finalDawn,
            moonIllumPct = moon.illumPct,
            moonAltMidnight = round1(moonAlt)
        )
    }

    fun daylightWindowWarnings(
        latDeg: Double,
        lonDeg: Double,
        tzName: String,
        startS: Long,
        endS: Long
    ): List<String> {
        val tz = safeZone(tzName)
        fun sunAlt(ep: Long): Double {
            val (sRa, sDec) = sunRadec(ep)
            return radecToAltAz(sRa, sDec, latDeg, lonDeg, ep).first
        }
        fun label(ep: Long): String = Instant.ofEpochSecond(ep).atZone(tz).format(HHMM_FMT)

        val warns = mutableListOf<String>()
        val startAlt = sunAlt(startS)
        if (startAlt > -12.0) {
            warns.add("Starts at ${label(startS)} before the sky is dark (Sun ${startAlt.roundToInt()} deg). Check this is intended.")
        }

        val points = mutableListOf<Long>()
        var t = startS
        while (t < endS) {
            points.add(t)
            t += 5L * 60L
        }
        points.add(endS)

        var seenDark = false
        for (p in points) {
            val dark = sunAlt(p) <= -12.0
            if (dark) {
                seenDark = true
            } else if (seenDark) {
                warns.add(
                    "Runs past dawn: the sky brightens (Sun above -12 deg) from about ${label(p)}, " +
                        "before the slot ends at ${label(endS)}. End the slot before dawn."
                )
                break
            }
        }
        return warns
    }

    private data class Sample(
        val epoch: Long,
        val localLabel: String,
        val alt: Double,
        val az: Double,
        val sunAlt: Double,
        val dark: Boolean,
        val moonAlt: Double,
        val moonIllum: Double,
        val moonSep: Double
    )

    fun evaluateTargetWindow(
        dso: DsoEntry,
        latDeg: Double,
        lonDeg: Double,
        tzName: String,
        windowStartS: Long,
        windowEndS: Long,
        minAltDeg: Double = 25.0,
        mountMode: String = "alt_az"
    ): TargetEvaluation {
        val tz = safeZone(tzName)
        val stepS = 10L * 60L
        var t = windowStartS - (windowStartS % 60L)
        var endClean = windowEndS - (windowEndS % 60L)
        if (endClean <= t) endClean = t + 3600L

        val samples = mutableListOf<Sample>()
        while (t <= endClean) {
            val (alt, az) = radecToAltAz(dso.raHours, dso.decDeg, latDeg, lonDeg, t)
            val (sRa, sDec) = sunRadec(t)
            val sunAlt = radecToAltAz(sRa, sDec, latDeg, lonDeg, t).first
            val moon = moonPosition(t)
            val mAlt = radecToAltAz(moon.raHours, moon.decDeg, latDeg, lonDeg, t).first
            val mSep = angularSeparationDeg(dso.raHours, dso.decDeg, moon.raHours, moon.decDeg)
            val lbl = Instant.ofEpochSecond(t).atZone(tz).format(HHMM_FMT)
            samples.add(
                Sample(
                    epoch = t,
                    localLabel = lbl,
                    alt = round1(alt),
                    az = round1(az),
                    sunAlt = round1(sunAlt),
                    dark = sunAlt <= -10.0,
                    moonAlt = round1(mAlt),
                    moonIllum = moon.illumPct,
                    moonSep = round1(mSep)
                )
            )
            t += stepS
        }

        val maxAlt = samples.maxOfOrNull { it.alt } ?: -90.0
        val peakSample = samples.maxByOrNull { it.alt }

        var bestSeg = emptyList<Sample>()
        var curSeg = mutableListOf<Sample>()
        for (s in samples) {
            if (s.dark && s.alt >= minAltDeg) {
                curSeg.add(s)
            } else {
                if (curSeg.size > bestSeg.size) bestSeg = curSeg.toList()
                curSeg = mutableListOf()
            }
        }
        if (curSeg.size > bestSeg.size) bestSeg = curSeg.toList()

        val visibleMinutes = when {
            bestSeg.size >= 2 -> (bestSeg.size - 1) * 10
            bestSeg.size == 1 -> 10
            else -> 0
        }
        val bestStartS = bestSeg.firstOrNull()?.epoch ?: windowStartS
        val bestEndS = bestSeg.lastOrNull()?.epoch ?: windowStartS

        val midS = if (bestSeg.isNotEmpty()) bestSeg[bestSeg.size / 2] else (peakSample ?: samples.first())
        val moonIllum = midS.moonIllum
        val moonSep = midS.moonSep
        val moonUp = midS.moonAlt > 0.0

        val rec = DwarfTables.recommendSettings(
            dso = dso,
            durationMin = max(30, min(150, if (visibleMinutes > 0) visibleMinutes else 90)),
            mountMode = mountMode,
            moonIllumPct = if (moonUp) moonIllum else 0.0,
            moonSepDeg = moonSep
        )

        val issues = mutableListOf<String>()
        val highlights = mutableListOf<String>()
        var viable = true
        var verdict = "great"

        if (maxAlt < minAltDeg) {
            viable = false
            verdict = "not_recommended"
            if (maxAlt <= 0.0) {
                issues.add("Never rises above the horizon during your window (peak ${maxAlt.roundToInt()}°).")
            } else {
                issues.add("Stays too low for clean astrophotography (peaks at ${maxAlt.roundToInt()}°, below your ${minAltDeg.roundToInt()}° minimum).")
            }
        } else if (visibleMinutes < 30) {
            viable = false
            verdict = "not_recommended"
            issues.add("Only above ${minAltDeg.roundToInt()}° in dark skies for ~${visibleMinutes} min during your window.")
        } else {
            val bStartLbl = Instant.ofEpochSecond(bestStartS).atZone(tz).format(AMPM_FMT)
            val bEndLbl = Instant.ofEpochSecond(bestEndS).atZone(tz).format(AMPM_FMT)
            highlights.add("Reaches ${maxAlt.roundToInt()}° altitude; prime window $bStartLbl–$bEndLbl (${visibleMinutes} min).")
        }

        val isBroadband = rec.filter != "Duo-Band Filter"
        if (moonUp && moonIllum >= 65.0 && moonSep < 35.0 && isBroadband) {
            if (verdict == "great") verdict = "fair"
            issues.add("Bright Moon (${moonIllum.roundToInt()}%) is only ${moonSep.roundToInt()}° away — tough for a broadband target.")
        } else if (moonUp && moonIllum >= 70.0 && !isBroadband) {
            highlights.add("Duo-Band filter handles tonight's ${moonIllum.roundToInt()}% Moon well.")
        }

        var score = 0.0
        if (viable) {
            score += min(50.0, maxAlt * 0.7)
            score += min(30.0, visibleMinutes / 6.0)
            score += 20.0
            if (moonUp && isBroadband && moonIllum > 60.0) score -= (moonIllum - 50.0) * 0.3
            if (dso.showcase) score += 12.0
            if (dso.magnitude != null && dso.magnitude < 9.0) score += max(0.0, (9.0 - dso.magnitude) * 1.5)
        }

        return TargetEvaluation(
            dso = dso,
            viable = viable,
            verdict = verdict,
            score = round1(score),
            maxAltDeg = round1(maxAlt),
            peakTime = peakSample?.localLabel,
            visibleMinutes = visibleMinutes,
            bestStartEpoch = bestStartS,
            bestEndEpoch = bestEndS,
            moonIllumPct = moonIllum,
            moonSepDeg = moonSep,
            recommendedSettings = rec,
            highlights = highlights,
            issues = issues,
            curve = samples.map { CurvePoint(it.localLabel, it.epoch, it.alt, it.dark) }
        )
    }

    private fun snapMinute(ep: Long): Long = ep - (ep % 60L)

    fun buildTonightPlan(
        latDeg: Double,
        lonDeg: Double,
        tzName: String,
        windowStartS: Long,
        windowEndS: Long,
        catalog: DsoCatalog,
        mountMode: String = "alt_az",
        minAltDeg: Double = 25.0,
        maxTargets: Int = 4,
        requestedDsos: List<DsoEntry>? = null
    ): TonightPlanResult {
        val tz = safeZone(tzName)
        val winStart = snapMinute(windowStartS)
        val winEnd = if (snapMinute(windowEndS) > winStart) snapMinute(windowEndS) else winStart + 4L * 3600L

        val showcase = catalog.entries.filter { it.showcase }
        val evaluatedAll = showcase.map { dso ->
            evaluateTargetWindow(dso, latDeg, lonDeg, tzName, winStart, winEnd, minAltDeg, mountMode)
        }.sortedByDescending { it.score }

        val requestedReports = mutableListOf<TargetEvaluation>()
        val chosenPool = if (!requestedDsos.isNullOrEmpty()) {
            val viableReq = mutableListOf<TargetEvaluation>()
            for (dso in requestedDsos) {
                val ev = evaluateTargetWindow(dso, latDeg, lonDeg, tzName, winStart, winEnd, minAltDeg, mountMode)
                requestedReports.add(ev)
                if (ev.viable) viableReq.add(ev)
            }
            viableReq
        } else {
            evaluatedAll.filter { it.viable }
        }

        val gapS = DwarfTables.TASK_GAP_MIN * 60L
        val occupied = mutableListOf<Pair<Long, Long>>()
        val plannedTasks = mutableListOf<PlannedTask>()

        fun findBestSlot(ev: TargetEvaluation, targetDurS: Long): Pair<Long, Long>? {
            val visS = max(winStart, snapMinute(ev.bestStartEpoch))
            val visE = min(winEnd, snapMinute(ev.bestEndEpoch))
            if (visE - visS < 30L * 60L) return null

            var freeSegs = listOf(visS to visE)
            for ((occS, occE) in occupied.sortedBy { it.first }) {
                val nextFree = mutableListOf<Pair<Long, Long>>()
                for ((fs, fe) in freeSegs) {
                    if (occE + gapS <= fs || occS - gapS >= fe) {
                        nextFree.add(fs to fe)
                    } else {
                        if (occS - gapS - fs >= 30L * 60L) nextFree.add(fs to (occS - gapS))
                        if (fe - (occE + gapS) >= 30L * 60L) nextFree.add((occE + gapS) to fe)
                    }
                }
                freeSegs = nextFree
            }
            if (freeSegs.isEmpty()) return null

            val peakEpoch = ev.curve.maxByOrNull { it.alt }?.epoch ?: ((visS + visE) / 2L)
            var bestChoice: Pair<Long, Long>? = null
            var bestDist = Long.MAX_VALUE
            for ((fs, fe) in freeSegs) {
                val dur = min(targetDurS, fe - fs)
                if (dur < 30L * 60L) continue
                val s = max(fs, min(fe - dur, snapMinute(peakEpoch - dur / 2L)))
                val e = snapMinute(s + dur)
                val dist = abs((s + e) / 2L - peakEpoch)
                if (dist < bestDist) {
                    bestDist = dist
                    bestChoice = s to e
                }
            }
            return bestChoice
        }

        val targetLimit = if (!requestedDsos.isNullOrEmpty()) requestedDsos.size else maxTargets
        val perTargetDurS = if (requestedDsos != null && requestedDsos.size == 1) {
            min(3L * 3600L, winEnd - winStart)
        } else {
            max(45L * 60L, min(120L * 60L, (winEnd - winStart) / max(1, targetLimit)))
        }

        for (ev in chosenPool) {
            if (plannedTasks.size >= targetLimit) break
            val slot = findBestSlot(ev, perTargetDurS) ?: continue
            occupied.add(slot)
            val (sEp, eEp) = slot
            val durMin = max(1, ((eEp - sEp) / 60L).toInt())
            val startDt = Instant.ofEpochSecond(sEp).atZone(tz)
            val endDt = Instant.ofEpochSecond(eEp).atZone(tz)
            val rec = DwarfTables.recommendSettings(
                dso = ev.dso,
                durationMin = durMin,
                mountMode = mountMode,
                moonIllumPct = ev.moonIllumPct,
                moonSepDeg = ev.moonSepDeg
            )
            plannedTasks.add(
                PlannedTask(
                    name = ev.dso.friendlyName,
                    rawTarget = ev.dso.friendlyName,
                    designation = ev.dso.designation,
                    raHours = ev.dso.raHours,
                    decDeg = ev.dso.decDeg,
                    raHms = ev.dso.raHms,
                    decDms = ev.dso.decDms,
                    type = ev.dso.type,
                    date = startDt.format(DATE_FMT),
                    startTime = startDt.format(HHMM_FMT),
                    endTime = endDt.format(HHMM_FMT),
                    startEpoch = sEp,
                    endEpoch = eEp,
                    durationMin = durMin,
                    filter = rec.filter,
                    filterIndex = rec.filterModeIndex,
                    shutter = rec.shutter,
                    shutterIndex = rec.shutterIndex,
                    gain = rec.gain,
                    gainIndex = rec.gainIndex,
                    frames = rec.frames,
                    mosaic = rec.mosaic,
                    horizontalScale = rec.horizontalScale,
                    verticalScale = rec.verticalScale,
                    maxAltDeg = ev.maxAltDeg,
                    verdict = ev.verdict,
                    reasoning = rec.reasoning,
                    highlights = ev.highlights,
                    issues = ev.issues,
                    warnings = daylightWindowWarnings(latDeg, lonDeg, tzName, sEp, eEp)
                )
            )
        }

        plannedTasks.sortBy { it.startEpoch }
        val recommendations = evaluatedAll.filter { it.viable }.take(6)
        return TonightPlanResult(plannedTasks, requestedReports, recommendations)
    }
}

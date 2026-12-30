package app.dwarf3scheduler

import app.dwarf3scheduler.core.AstronomyEngine
import app.dwarf3scheduler.core.DsoCatalog
import app.dwarf3scheduler.core.ParseResult
import app.dwarf3scheduler.core.PlannedTask
import app.dwarf3scheduler.core.ScheduleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

class RobustParserTest {
    companion object {
        private lateinit var catalog: DsoCatalog
        private const val T = "\t"

        @JvmStatic
        @BeforeClass
        fun loadCatalog() {
            val file = listOf(File("src/main/assets/dso_catalog.json"), File("app/src/main/assets/dso_catalog.json")).first { it.exists() }
            catalog = DsoCatalog.fromJsonString(file.readText(Charsets.UTF_8))
        }
    }

    private fun parse(text: String): ParseResult {
        val refUtc = LocalDateTime.of(2026, 12, 30, 10, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(9.571, 76.776, "Asia/Kolkata", refEpochSeconds = refUtc)
        return ScheduleParser.parseUserRequest(
            text = text, nightDateStr = "2026-12-30", tzName = "Asia/Kolkata",
            latDeg = 9.571, lonDeg = 76.776, windowStartS = night.duskEpoch, windowEndS = night.dawnEpoch,
            catalog = catalog, mountMode = "eq"
        )
    }

    private fun check(
        t: PlannedTask, desig: String, start: String, end: String,
        filter: String? = null, shutterIdx: Int? = null, gain: String? = null, frames: Int? = null
    ) {
        assertEquals("designation of '" + t.rawTarget + "'", desig, t.designation)
        assertEquals("start of " + desig, start, t.startTime)
        assertEquals("end of " + desig, end, t.endTime)
        if (filter != null) assertEquals("filter of " + desig, filter, t.filter)
        if (shutterIdx != null) assertEquals("shutter idx of " + desig, shutterIdx, t.shutterIndex)
        if (gain != null) assertEquals("gain of " + desig, gain, t.gain)
        if (frames != null) assertEquals("frames of " + desig, frames, t.frames)
    }

    private fun antonyPaste(sep: String, shutter: String = "15 s") = listOf(
        "Target ${sep}Filter ${sep}Shutter ${sep}Gain ${sep}Frames",
        ":35–8:30 pm ${sep}Andromeda ${sep}Astro ${sep}$shutter ${sep}60 ${sep}190",
        "8:35–9:10 pm ${sep}Orion ${sep}Astro ${sep}$shutter ${sep}60 ${sep}120",
        "9:15–11:10 pm ${sep}Christmas Tree ${sep}Duo-Band ${sep}$shutter ${sep}80 ${sep}400",
        "11:15 pm–12:45 am ${sep}Pleiades ${sep}Astro ${sep}$shutter ${sep}60 ${sep}315",
        "1:10–3:25 am ${sep}Christmas Tree again ${sep}Duo-Band ${sep}$shutter ${sep}80 ${sep}475"
    ).joinToString("\n")

    private fun assertAntonyRows(res: ParseResult) {
        assertEquals("table_schedule", res.mode)
        assertEquals(5, res.tasks.size)
        val r1 = res.tasks[0]
        assertTrue("row 1 must be blocked", r1.pushBlocked)
        assertTrue("row 1 warning: " + r1.warnings, r1.warnings.any { it == "Start time ':35' is missing its hour — please edit" })
        assertFalse("row 1 must not become 11:00", r1.startTime == "11:00")
        assertEquals("?", r1.startTime)
        assertEquals("M 31", r1.designation)
        assertEquals("Astro Filter", r1.filter)
        assertEquals(156, r1.shutterIndex)
        assertEquals("60", r1.gain)
        assertEquals(190, r1.frames)

        check(res.tasks[1], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
        check(res.tasks[2], "NGC 2264", "21:15", "23:10", "Duo-Band Filter", 156, "80", 400)
        check(res.tasks[3], "M 45", "23:15", "00:45", "Astro Filter", 156, "60", 315)
        check(res.tasks[4], "NGC 2264", "01:10", "03:25", "Duo-Band Filter", 156, "80", 475)
        for (i in 1..4) assertFalse("row " + (i + 1) + " blocked", res.tasks[i].pushBlocked)
        assertEquals("2026-12-30", res.tasks[3].date)
        assertEquals("2026-12-31", res.tasks[4].date)
        assertTrue(res.tasks[4].startEpoch > res.tasks[3].endEpoch)
        assertTrue(res.tasks[3].endEpoch > res.tasks[3].startEpoch)
    }

    @Test fun c01_antonyExactPasteTabs() = assertAntonyRows(parse(antonyPaste(T)))

    @Test fun c02_antonyPasteWithTimeHeader() {
        val txt = antonyPaste(T).replaceFirst("Target ${T}Filter", "Time${T}Target${T}Filter")
        assertAntonyRows(parse(txt))
    }

    @Test fun c03_antonyPastePipes() {
        val txt = antonyPaste(" | ").lines().joinToString("\n") { "| " + it.trim() + " |" }
            .replaceFirst("\n", "\n|---|---|---|---|---|\n")
        assertAntonyRows(parse(txt))
    }

    @Test fun c04_antonyPasteGlued15s() = assertAntonyRows(parse(antonyPaste(T, "15s")))

    @Test fun c05_antonyPasteSingleSpaces() = assertAntonyRows(parse(antonyPaste(" ")))

    @Test fun c06_antonyPasteMultiSpace() = assertAntonyRows(parse(antonyPaste("   ")))

    @Test fun c07_headerless() {
        val txt = antonyPaste(T).lines().drop(1).joinToString("\n")
        assertAntonyRows(parse(txt))
    }

    @Test fun c08_csv() {
        val res = parse("8:35–9:10 pm, Orion, Astro, 15 s, 60, 120")
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c09_semicolonColumns() {
        val res = parse("8:35–9:10 pm; Orion; Astro; 15 s; 60; 120")
        assertEquals(1, res.tasks.size)
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c10_semicolonBetweenTargets() {
        val res = parse("8:35–9:10 pm Orion Astro 15 s 60 120; 9:15–11:10 pm Christmas Tree Duo-Band 15 s 80 400")
        assertEquals(2, res.tasks.size)
        check(res.tasks[1], "NGC 2264", "21:15", "23:10", "Duo-Band Filter", 156, "80", 400)
    }

    @Test fun c11_reorderedColumns() {
        val res = parse("Orion${T}60${T}120${T}Astro${T}8:35–9:10 pm${T}15s")
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c12_alternativeHeaderNames() {
        val res = parse("Slot,Object,Mode,Exp,ISO,Qty\n8:35-9:10 pm,Orion,Astro,15 sec,60,120")
        assertEquals(1, res.tasks.size)
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c13_headerColumnOrderDiffers() {
        val res = parse("Frames${T}Gain${T}Target${T}Time${T}Shutter${T}Filter\n120${T}60${T}Orion${T}8:35–9:10 pm${T}15 s${T}Astro")
        assertEquals(1, res.tasks.size)
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c14_bulletsAndNumbers() {
        val res = parse("• 8:35–9:10 pm Orion Astro 15 s 60 120\n2. 9:15–11:10 pm Christmas Tree Duo-Band 15 s 80 400\n- 11:15 pm–12:45 am Pleiades Astro 15 s 60 315")
        assertEquals(3, res.tasks.size)
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
        check(res.tasks[1], "NGC 2264", "21:15", "23:10", "Duo-Band Filter", 156, "80", 400)
        check(res.tasks[2], "M 45", "23:15", "00:45", "Astro Filter", 156, "60", 315)
    }

    @Test fun c15_numberedParen() {
        check(parse("1) 8:35–9:10 pm Orion Astro 15s 60 120").tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c16_compactPm() {
        check(parse("7:35pm - 8:30 pm Andromeda Astro 15s 60 190").tasks[0], "M 31", "19:35", "20:30", "Astro Filter", 156, "60", 190)
    }

    @Test fun c17_dotTime() {
        check(parse("7.35 pm - 8.30 pm Andromeda Astro 15s 60 190").tasks[0], "M 31", "19:35", "20:30", "Astro Filter", 156, "60", 190)
    }

    @Test fun c18_compact24h() {
        check(parse("1935-2030 Andromeda Astro 15s 60 190").tasks[0], "M 31", "19:35", "20:30", "Astro Filter", 156, "60", 190)
    }

    @Test fun c19_fromTo() {
        check(parse("from 7:35 to 8:30 Andromeda Astro 15s 60 190").tasks[0], "M 31", "19:35", "20:30", "Astro Filter", 156, "60", 190)
    }

    @Test fun c20_24h() {
        check(parse("19:35 - 20:30 Andromeda Astro 15s 60 190").tasks[0], "M 31", "19:35", "20:30")
    }

    @Test fun c21_emDashAndToWord() {
        check(parse("9:15—11:10 pm Christmas Tree Duo-Band 15s 80 400").tasks[0], "NGC 2264", "21:15", "23:10")
        check(parse("9:15 to 11:10 pm Christmas Tree Duo-Band 15s 80 400").tasks[0], "NGC 2264", "21:15", "23:10")
    }

    @Test fun c22_startOnlyUsesNextRowThenFrames() {
        val res = parse("8:35 pm Orion Astro 15s 60 120\n9:15 pm Christmas Tree Duo-Band 15s 80 400")
        check(res.tasks[0], "M 42", "20:35", "21:15")
        assertTrue(res.tasks[0].warnings.any { it.contains("assumed") })
        check(res.tasks[1], "NGC 2264", "21:15", "23:10")
        assertTrue(res.tasks[1].warnings.any { it.contains("End time assumed from 400 frames") })
    }

    @Test fun c23_duration() {
        check(parse("8:35 pm Orion for 2 h Astro 15s 60 120").tasks[0], "M 42", "20:35", "22:35")
    }

    @Test fun c24_shutterForms() {
        assertEquals(156, parse("8:35–9:10 pm Orion Astro 15\" 60 120").tasks[0].shutterIndex)
        assertEquals("0.5", parse("8:35–9:10 pm Orion Astro 1/2s 60 120").tasks[0].shutter)
        assertEquals(162, parse("8:35–9:10 pm Orion Astro 60sec 60 120").tasks[0].shutterIndex)
        assertEquals(162, parse("8:35–9:10 pm Orion Astro 1 min 60 120").tasks[0].shutterIndex)
    }

    @Test fun c25_gainAndFrameForms() {
        check(parse("9:15–11:10 pm Christmas Tree Duo-Band 15s G80 400").tasks[0], "NGC 2264", "21:15", "23:10", "Duo-Band Filter", 156, "80", 400)
        check(parse("9:15–11:10 pm Christmas Tree Duo-Band 15s gain 80 400 frames").tasks[0], "NGC 2264", "21:15", "23:10", null, null, "80", 400)
        check(parse("7:35–8:30 pm Andromeda Astro 15s 60 x190").tasks[0], "M 31", "19:35", "20:30", null, null, "60", 190)
        check(parse("7:35–8:30 pm Andromeda Astro 15s 60 190 subs").tasks[0], "M 31", "19:35", "20:30", null, null, "60", 190)
    }

    @Test fun c26_filterNames() {
        val res = parse("7:35–8:30 pm Andromeda UV/IR cut 15s 60 190\n8:35–9:10 pm Orion VIS 15s 60 120\n9:15–11:10 pm Horsehead dual band 15s 80 400\n11:15 pm–12:45 am Rosette narrowband 15s 80 400\n1:10–3:25 am Cone HO 15s 80 475")
        assertEquals("VIS Filter", res.tasks[0].filter)
        assertEquals("VIS Filter", res.tasks[1].filter)
        assertEquals("Duo-Band Filter", res.tasks[2].filter)
        assertEquals("Duo-Band Filter", res.tasks[3].filter)
        assertEquals("Duo-Band Filter", res.tasks[4].filter)
        assertEquals("NGC 2264", res.tasks[4].designation)
    }

    @Test fun c27_designations() {
        val res = parse("7:35–8:30 pm M31 Astro 15s 60 190\n8:35–9:10 pm M 42 Astro 15s 60 120\n9:15–11:10 pm NGC2264 Duo-Band 15s 80 400\n11:15 pm–12:45 am M45 Astro 15s 60 315")
        assertEquals(listOf("M 31", "M 42", "NGC 2264", "M 45"), res.tasks.map { it.designation })
    }

    @Test fun c28_nicknames() {
        val res = parse("7:35–8:30 pm Triangulum Astro 15s 60 190\n8:35–9:10 pm Beehive Astro 15s 60 120\n9:15–10:10 pm Double Cluster Astro 15s 80 100\n10:15–11:10 pm Jellyfish Duo-Band 15s 80 100\n11:15 pm–12:45 am California Duo-Band 15s 80 315\n1:10–2:25 am Heart Duo-Band 15s 80 200\n2:30–3:25 am Soul Duo-Band 15s 80 100\n3:30–4:25 am Flame Duo-Band 15s 80 100")
        assertEquals(listOf("M 33", "M 44", "NGC 869", "IC 443", "NGC 1499", "IC 1805", "IC 1848", "NGC 2024"), res.tasks.map { it.designation })
    }

    @Test fun c29_typoFuzzyNote() {
        val t = parse("9:15–11:10 pm Rosete Duo-Band 15s 80 400").tasks[0]
        assertEquals("NGC 2237", t.designation)
        assertTrue(t.warnings.any { it.contains("fuzzy match") })
    }

    @Test fun c30_freeSentence() {
        val res = parse("Christmas tree 9 to 11 pm duo band 60s gain 80 then Pleiades till 1am")
        assertEquals(2, res.tasks.size)
        check(res.tasks[0], "NGC 2264", "21:00", "23:00", "Duo-Band Filter", 162, "80")
        check(res.tasks[1], "M 45", "23:00", "01:00")
    }

    @Test fun c31_missingValuesTaggedAssumed() {
        val t = parse("9:15–11:10 pm Christmas Tree").tasks[0]
        assertEquals("NGC 2264", t.designation)
        for (w in listOf("Filter not given — assumed", "Shutter not given — assumed", "Gain not given — assumed", "Frames not given — assumed")) {
            assertTrue("missing tag: " + w + " in " + t.warnings, t.warnings.any { it.startsWith(w) })
        }
    }

    @Test fun c32_wrappedContinuationLine() {
        check(parse("9:15–11:10 pm Christmas Tree Duo-Band\n15 s 80 400").tasks[0], "NGC 2264", "21:15", "23:10", "Duo-Band Filter", 156, "80", 400)
    }

    @Test fun c33_midnightCrossingWithoutStartMeridiem() {
        check(parse("11:15–12:45 am Pleiades Astro 15 s 60 315").tasks[0], "M 45", "23:15", "00:45")
    }

    @Test fun c34_invalidHourBlocked() {
        val t = parse("25:10–8:30 pm Andromeda Astro 15 s 60 190").tasks[0]
        assertTrue(t.pushBlocked)
        assertFalse(t.startTime == "11:00")
    }

    @Test fun c35_missingEndHourBlocked() {
        val t = parse("8:35–:10 pm Orion Astro 15 s 60 120").tasks[0]
        assertTrue("warnings " + t.warnings, t.pushBlocked)
        assertTrue(t.warnings.any { it.startsWith("End time") && it.contains("is missing its hour") })
    }

    @Test fun c36_mosaicPreserved() {
        val t1 = parse("7:35–8:55 pm Andromeda (M31) Astro 15 s 60 280 mosaic 140%x120%").tasks[0]
        assertTrue(t1.mosaic)
        assertEquals(140, t1.horizontalScale)
        assertEquals(120, t1.verticalScale)

        val t2 = parse("9:00–11:00 pm Rosette Duo-Band 60s 60 110 mosaic 1.3x1.5").tasks[0]
        assertTrue(t2.mosaic)
        assertEquals(130, t2.horizontalScale)
        assertEquals(150, t2.verticalScale)
    }

    @Test fun c37_bareMinutesDurationNotShutter() {
        val t = parse("9:00 pm Orion 90 min Astro 15s 60").tasks[0]
        check(t, "M 42", "21:00", "22:30", "Astro Filter", 156, "60")
        assertEquals(90, t.durationMin)
    }

    @Test fun c38_longCatalogAndPart2NotStolenAsGain() {
        val t1 = parse("9:00–10:30 pm Caldwell 49 Duo-Band 15s 80 300").tasks[0]
        check(t1, "NGC 2237", "21:00", "22:30", "Duo-Band Filter", 156, "80", 300)

        val t2 = parse("1:10–3:25 am Christmas Tree Part 2 Duo-Band 15s 80 475").tasks[0]
        check(t2, "NGC 2264", "01:10", "03:25", "Duo-Band Filter", 156, "80", 475)
    }

    @Test fun c39_wrappedParenAndMosaicContinuation() {
        val res = parse(
            "7:35–8:55 pm Andromeda\n" +
            "(M31) Astro 15 s 60 280\n" +
            "9:00–11:00 pm Rosette Duo-Band\n" +
            "60 s 60 110 mosaic 130x130"
        )
        assertEquals(2, res.tasks.size)
        check(res.tasks[0], "M 31", "19:35", "20:55", "Astro Filter", 156, "60", 280)
        assertTrue(res.tasks[1].mosaic)
        assertEquals(130, res.tasks[1].horizontalScale)
    }

    @Test fun c40_croppedHeaderFramesBeforeGain() {
        val res = parse("Target${T}Filter${T}Shutter${T}Frames${T}Gain\n8:35–9:10 pm${T}Orion${T}Astro${T}15 s${T}120${T}60")
        check(res.tasks[0], "M 42", "20:35", "21:10", "Astro Filter", 156, "60", 120)
    }

    @Test fun c41_zeroAmPmBlocked() {
        val t = parse("0:30 pm–2:00 pm Orion Astro 15s 60 120").tasks[0]
        assertTrue(t.pushBlocked)
        assertTrue(t.warnings.any { it.contains("cannot be combined with pm") })
    }

    @Test fun c42_cleanSingleFriendlyNames() {
        val m42 = catalog.getByDesignation("M 42")!!
        val m44 = catalog.getByDesignation("M 44")!!
        assertFalse("M42 name should not have comma-joined aliases: " + m42.friendlyName, m42.friendlyName.contains(","))
        assertFalse("M44 name should not have comma-joined aliases: " + m44.friendlyName, m44.friendlyName.contains(","))
    }
}


package app.dwarf3scheduler

import app.dwarf3scheduler.core.AstronomyEngine
import app.dwarf3scheduler.core.DsoCatalog
import app.dwarf3scheduler.core.DwarfTables
import app.dwarf3scheduler.core.ScheduleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ParserAndReadinessTest {
    companion object {
        private lateinit var catalog: DsoCatalog
        private const val PEZ_LAT = 9.571
        private const val PEZ_LON = 76.776
        private const val TZ_IST = "Asia/Kolkata"

        @JvmStatic
        @BeforeClass
        fun loadCatalog() {
            val candidates = listOf(
                File("src/main/assets/dso_catalog.json"),
                File("app/src/main/assets/dso_catalog.json")
            )
            val file = candidates.first { it.exists() }
            catalog = DsoCatalog.fromJsonString(file.readText(Charsets.UTF_8))
        }

        private fun epIst(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
            LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.of(TZ_IST)).toEpochSecond()
    }

    @Test
    fun testRequiredNgc2264Case() {
        val refUtc = LocalDateTime.of(2026, 12, 30, 10, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(PEZ_LAT, PEZ_LON, TZ_IST, refEpochSeconds = refUtc)
        val res = ScheduleParser.parseUserRequest(
            text = "19:30-02:00 | NGC 2264 | Duo-Band | 60s | 80 | 360",
            nightDateStr = "2026-12-30",
            tzName = TZ_IST,
            latDeg = PEZ_LAT,
            lonDeg = PEZ_LON,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "eq"
        )

        assertEquals("table_schedule", res.mode)
        assertEquals(1, res.tasks.size)
        val t = res.tasks[0]
        assertEquals("NGC 2264", t.designation)
        assertEquals("2026-12-30", t.date)
        assertEquals("19:30", t.startTime)
        assertEquals("02:00", t.endTime)
        assertEquals(epIst(2026, 12, 30, 19, 30), t.startEpoch)
        assertEquals(epIst(2026, 12, 31, 2, 0), t.endEpoch)
        assertEquals(390, t.durationMin)
        assertEquals("60", t.shutter)
        assertEquals(162, t.shutterIndex)
        assertEquals("80", t.gain)
        assertEquals(80, t.gainIndex)
        assertEquals("Duo-Band Filter", t.filter)
        assertEquals(2, t.filterIndex)
        assertEquals(360, t.frames)
        assertEquals("06h 40m 58.0s", t.raHms)
        assertEquals("+09° 53′ 44″", t.decDms)
        assertTrue("Expected no warnings, got: ${t.warnings}", t.warnings.isEmpty())
    }

    @Test
    fun testShutterWithGluedSecondsSuffix() {
        val cases = listOf(
            Triple("60s", "60", 162),
            Triple("60sec", "60", 162),
            Triple("30s", "30", 159),
            Triple("15s", "15", 156)
        )
        for ((raw, expectedName, expectedIdx) in cases) {
            val r = DwarfTables.normalizeShutter(raw)
            assertEquals(expectedName, r.name)
            assertEquals(expectedIdx, r.index)
            assertNull(r.warning)
        }
        assertEquals(162, DwarfTables.normalizeShutter("60 s").index)
        assertEquals(75, DwarfTables.normalizeShutter("1/30").index)
    }

    @Test
    fun testDaylightWindowWarnings() {
        assertTrue(
            AstronomyEngine.daylightWindowWarnings(
                PEZ_LAT, PEZ_LON, TZ_IST,
                epIst(2026, 12, 30, 19, 30),
                epIst(2026, 12, 31, 2, 0)
            ).isEmpty()
        )
        val pastDawn = AstronomyEngine.daylightWindowWarnings(
            PEZ_LAT, PEZ_LON, TZ_IST,
            epIst(2026, 12, 30, 19, 30),
            epIst(2026, 12, 31, 7, 30)
        )
        assertTrue(pastDawn.any { "past dawn" in it })

        val twilight = AstronomyEngine.daylightWindowWarnings(
            PEZ_LAT, PEZ_LON, TZ_IST,
            epIst(2026, 12, 30, 17, 30),
            epIst(2026, 12, 30, 20, 0)
        )
        assertEquals(1, twilight.size)
        assertTrue("before the sky is dark" in twilight[0])
    }

    @Test
    fun testParseExactUserTable() {
        val userTable = """
            Time 	Target 	Filter 	Shutter 	Gain 	Frames
            7:35–8:55 pm 	Andromeda (M31) 	Astro 	15 s 	60 	280
            9:00–11:10 pm 	Christmas Tree (NGC 2264) 	Duo-Band 	15 s 	80 	455
            11:15 pm–12:45 am 	Pleiades (M45) 	Astro 	15 s 	60 	315
            1:10–3:25 am 	Christmas Tree again 	Duo-Band 	15 s 	80 	475
        """.trimIndent()

        val refUtc = LocalDateTime.of(2026, 12, 30, 10, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(12.9716, 77.5946, TZ_IST, refEpochSeconds = refUtc)
        val res = ScheduleParser.parseUserRequest(
            text = userTable,
            nightDateStr = "2026-12-30",
            tzName = TZ_IST,
            latDeg = 12.9716,
            lonDeg = 77.5946,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "alt_az"
        )

        assertEquals("table_schedule", res.mode)
        assertEquals(4, res.tasks.size)

        assertEquals("M 31", res.tasks[0].designation)
        assertEquals("19:35", res.tasks[0].startTime)
        assertEquals("20:55", res.tasks[0].endTime)
        assertEquals(80, res.tasks[0].durationMin)
        assertEquals("Astro Filter", res.tasks[0].filter)
        assertEquals(1, res.tasks[0].filterIndex)
        assertEquals("15", res.tasks[0].shutter)
        assertEquals(156, res.tasks[0].shutterIndex)
        assertEquals("60", res.tasks[0].gain)
        assertEquals(280, res.tasks[0].frames)

        assertEquals("NGC 2264", res.tasks[1].designation)
        assertEquals("21:00", res.tasks[1].startTime)
        assertEquals("23:10", res.tasks[1].endTime)
        assertEquals("Duo-Band Filter", res.tasks[1].filter)
        assertEquals(2, res.tasks[1].filterIndex)
        assertEquals("80", res.tasks[1].gain)
        assertEquals(455, res.tasks[1].frames)

        assertEquals("M 45", res.tasks[2].designation)
        assertEquals("23:15", res.tasks[2].startTime)
        assertEquals("00:45", res.tasks[2].endTime)
        assertEquals(90, res.tasks[2].durationMin)
        assertTrue(res.tasks[2].endEpoch > res.tasks[2].startEpoch)
        assertEquals(315, res.tasks[2].frames)

        assertEquals("NGC 2264", res.tasks[3].designation)
        assertEquals("01:10", res.tasks[3].startTime)
        assertEquals("03:25", res.tasks[3].endTime)
        assertTrue(res.tasks[3].startEpoch > res.tasks[2].endEpoch)
        assertEquals(475, res.tasks[3].frames)
    }

    @Test
    fun testNaturalLanguageRosettaAltAzVsEq() {
        val refUtc = LocalDateTime.of(2026, 12, 30, 10, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(12.9716, 77.5946, TZ_IST, refEpochSeconds = refUtc)

        val resAz = ScheduleParser.parseUserRequest(
            text = "I need to shoot Rosetta today",
            nightDateStr = "2026-12-30",
            tzName = TZ_IST,
            latDeg = 12.9716,
            lonDeg = 77.5946,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "alt_az"
        )
        assertEquals("smart_request", resAz.mode)
        assertEquals(1, resAz.tasks.size)
        val tAz = resAz.tasks[0]
        assertEquals("NGC 2237", tAz.designation)
        assertEquals("Duo-Band Filter", tAz.filter)
        assertEquals("15", tAz.shutter)
        assertEquals("80", tAz.gain)
        assertTrue(tAz.frames > 100)

        val resEq = ScheduleParser.parseUserRequest(
            text = "I need to shoot Rosetta today",
            nightDateStr = "2026-12-30",
            tzName = TZ_IST,
            latDeg = 12.9716,
            lonDeg = 77.5946,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "eq"
        )
        assertEquals(1, resEq.tasks.size)
        val tEq = resEq.tasks[0]
        assertEquals("NGC 2237", tEq.designation)
        assertEquals("Duo-Band Filter", tEq.filter)
        assertEquals("60", tEq.shutter)
        assertEquals("60", tEq.gain)
        assertTrue(tEq.frames < tAz.frames)
    }

    @Test
    fun testUnviableTargetGivesWarningAndAlternatives() {
        val refUtc = LocalDateTime.of(2026, 12, 30, 12, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(51.5074, -0.1278, "Europe/London", refEpochSeconds = refUtc)

        val res = ScheduleParser.parseUserRequest(
            text = "Shoot Carina Nebula tonight",
            nightDateStr = "2026-12-30",
            tzName = "Europe/London",
            latDeg = 51.5074,
            lonDeg = -0.1278,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "eq"
        )
        assertTrue(res.tasks.isEmpty())
        assertEquals(1, res.requestedReports.size)
        assertFalse(res.requestedReports[0].viable)
        assertTrue("not work well tonight" in res.summary.lowercase())
        assertTrue(res.recommendations.size >= 3)
    }

    @Test
    fun testAutoPlanTonightRespects5MinGap() {
        val refUtc = LocalDateTime.of(2026, 12, 30, 10, 0).toEpochSecond(ZoneOffset.UTC)
        val night = AstronomyEngine.getNightWindow(12.9716, 77.5946, TZ_IST, refEpochSeconds = refUtc)
        val plan = AstronomyEngine.buildTonightPlan(
            latDeg = 12.9716,
            lonDeg = 77.5946,
            tzName = TZ_IST,
            windowStartS = night.duskEpoch,
            windowEndS = night.dawnEpoch,
            catalog = catalog,
            mountMode = "eq",
            maxTargets = 4
        )
        assertTrue(plan.tasks.size >= 2)
        for (i in 1 until plan.tasks.size) {
            assertTrue(plan.tasks[i].startEpoch - plan.tasks[i - 1].endEpoch >= 300L)
        }
    }
}

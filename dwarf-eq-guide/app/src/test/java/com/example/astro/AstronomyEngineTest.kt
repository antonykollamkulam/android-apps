package com.example.astro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AstronomyEngineTest {

    @Test
    fun polarTarget_northernAndSouthernHemispheres() {
        val kerala = AstronomyEngine.polarTargetForLatitude(10.0)
        assertTrue(kerala.isNorthernHemisphere)
        assertEquals("Polaris", kerala.guideStar)
        assertEquals(0.0, kerala.targetAzimuthDeg, 0.01)
        assertEquals(10.0, kerala.targetTiltDeg, 0.01)
        assertNotNull(kerala.lowLatitudeHint)

        val london = AstronomyEngine.polarTargetForLatitude(51.5)
        assertTrue(london.isNorthernHemisphere)
        assertNull(london.lowLatitudeHint)
        assertEquals(51.5, london.targetTiltDeg, 0.01)

        val sydney = AstronomyEngine.polarTargetForLatitude(-33.86)
        assertFalse(sydney.isNorthernHemisphere)
        assertEquals("Sigma Octantis", sydney.guideStar)
        assertEquals(180.0, sydney.targetAzimuthDeg, 0.01)
        assertEquals(33.86, sydney.targetTiltDeg, 0.01)
    }

    @Test
    fun horizontalPosition_starAtZenithHasAltitudeNear90() {
        // Choose J2000 epoch 2000-01-01T12:00:00Z -> GMST ~ 18.697h
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(2000, Calendar.JANUARY, 1, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val utcMs = cal.timeInMillis
        val lst = AstronomyEngine.localSiderealTimeHours(0.0, utcMs)
        // Object at RA == LST and Dec == Observer Lat should be at zenith (Alt ~ 90°)
        val pos = AstronomyEngine.computeHorizontalPosition(
            raHours = lst,
            decDeg = 28.5,
            latDeg = 28.5,
            lonDeg = 0.0,
            utcMillis = utcMs
        )
        assertEquals(90.0, pos.altitudeDeg, 0.05)
        assertEquals(VisibilityBand.OPTIMAL, pos.visibility)
    }

    @Test
    fun horizontalPosition_farSouthernTargetIsBelowHorizonInFarNorth() {
        val utcMs = 1_766_900_000_000L
        val tarantula = AstronomyEngine.Catalog.first { it.id == "NGC2070" }
        val pos = AstronomyEngine.computeHorizontalPosition(
            raHours = tarantula.raHours,
            decDeg = tarantula.decDeg,
            latDeg = 55.0,
            lonDeg = 0.0,
            utcMillis = utcMs
        )
        assertTrue("Tarantula Nebula (Dec -69°) must never rise at 55°N", pos.altitudeDeg < 0.0)
        assertEquals(VisibilityBand.BELOW_HORIZON, pos.visibility)
    }

    @Test
    fun rankTargets_sortsDescendingByAltitude() {
        val ranked = AstronomyEngine.rankTargetsForNow(10.0, 76.3, 1_766_900_000_000L)
        assertTrue(ranked.size >= 20)
        for (i in 0 until ranked.size - 1) {
            assertTrue(ranked[i].position.altitudeDeg >= ranked[i + 1].position.altitudeDeg)
        }
    }

    @Test
    fun shortestAngleDelta_wrapsAcrossNorthCleanly() {
        assertEquals(20.0, AstronomyEngine.shortestAngleDelta(350.0, 10.0), 0.01)
        assertEquals(-20.0, AstronomyEngine.shortestAngleDelta(10.0, 350.0), 0.01)
        assertEquals(0.0, AstronomyEngine.shortestAngleDelta(180.0, 180.0), 0.01)
    }
}

package app.sightline.core

import app.sightline.core.flight.FlightEngine
import app.sightline.core.flight.WindowSide
import app.sightline.core.flight.WorldAviationCatalog
import app.sightline.core.geo.Canon
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightEngineTests {

    @Test
    fun highAltitudeHorizonAndDipMatchPhysics() {
        // At 35,000 ft (10,668 m), effective horizon with refraction is ~390 km and dip ~ -3.1 to -3.3 deg!
        val distM = FlightEngine.horizonDistanceM(10_668.0)
        assertTrue("Expected ~360-420 km horizon at 35,000 ft, got ${distM / 1000.0} km", distM in 350_000.0..430_000.0)

        val dip = FlightEngine.horizonDipDeg(10_668.0)
        assertTrue("Expected horizon dip between -3.6 and -2.7 deg, got $dip", dip in -3.6..-2.7)
    }

    @Test
    fun isaCabinPressureAltitudeFormulaIsAccurate() {
        // Standard sea-level 1013.25 hPa -> 0 m
        assertEquals(0.0, FlightEngine.cabinAltitudeFromPressureM(1013.25f)!!, 5.0)
        // Typical commercial cabin ~780 hPa -> ~2150 m (~7,000 ft)
        val cabinM = FlightEngine.cabinAltitudeFromPressureM(780f)!!
        assertTrue("Expected ~2000-2350 m cabin alt at 780 hPa, got $cabinM", cabinM in 2000.0..2350.0)
    }

    @Test
    fun cokToTrvFlightDetectsHomeOnLeftWindowAndCorrectCpa() {
        val cok = WorldAviationCatalog.byIata("COK")!!
        val trv = WorldAviationCatalog.byIata("TRV")!!
        val pose = FlightEngine.computeFlightPose(cok, trv, progressFraction = 0.10, windowSide = WindowSide.LEFT)

        val home = IndexedPlace(
            id = "home",
            name = "Pezhathamavu",
            subtitle = "Home",
            latitude = Canon.HOME_LAT,
            longitude = Canon.HOME_LON,
            elevationM = Canon.HOME_ELEVATION_M,
            kind = PlaceKind.HOME,
            isHome = true,
        )
        // Flying south-southeast from COK (76.40°E) to TRV (76.92°E), Pezhathamavu (76.77°E) is to the east (LEFT window)!
        val alert = FlightEngine.computePassingAlert(pose, home)
        assertEquals(WindowSide.LEFT, alert.windowSide)
        assertTrue("Expected close approach < 50 km, got ${alert.closestDistanceM / 1000.0} km", alert.closestDistanceM < 50_000.0)
        assertTrue("Expected positive ETA in minutes, got ${alert.etaMinutes}", alert.etaMinutes in 0..30)
    }

    @Test
    fun preFlightSeatAdvisorRecommendsWindowAndListsLandmarks() {
        val cok = WorldAviationCatalog.byIata("COK")!!
        val dxb = WorldAviationCatalog.byIata("DXB")!!
        val home = IndexedPlace("home", "Pezhathamavu", "Home", Canon.HOME_LAT, Canon.HOME_LON, 132.0, PlaceKind.HOME, isHome = true)
        val candidates = WorldAviationCatalog.aerialLandmarks + WorldAviationCatalog.airportPlaces + listOf(home)

        val advice = FlightEngine.recommendWindowSeat(
            origin = cok,
            destination = dxb,
            departureMillis = 1_766_480_000_000L,
            landmarks = candidates,
            homePlace = home,
        )
        assertNotNull(advice.recommendedSide)
        assertTrue(advice.headline.contains("Window"))
        assertNotNull("Expected Home to be within 300 km of COK->DXB takeoff!", advice.homeWindowSide)

        val pose = FlightEngine.computeFlightPose(cok, dxb, progressFraction = 0.05, windowSide = advice.recommendedSide)
        val visible = FlightEngine.computeWindowLandmarks(pose, candidates)
        assertTrue("Expected visible cities/airports/peaks near COK->DXB", visible.isNotEmpty())
        assertEquals("Pezhathamavu", visible.first().place.name)
    }

    @Test
    fun airportSearchFindsIndianAndGlobalHubs() {
        assertEquals("COK", WorldAviationCatalog.searchAirports("COK").first().iata)
        assertEquals("DXB", WorldAviationCatalog.searchAirports("Dubai").first().iata)
        assertEquals("BLR", WorldAviationCatalog.searchAirports("Bengaluru").first().iata)
    }

    @Test
    fun daytimeFlightIsNeverLabeledNightFlight() {
        val cok = WorldAviationCatalog.byIata("COK")!!
        val del = WorldAviationCatalog.byIata("DEL")!!
        // 2026-06-21 06:30 UTC = 12:00 IST (bright midday sun across India!)
        val middayUtcMs = 1_782_023_400_000L
        val advice = FlightEngine.recommendWindowSeat(
            origin = cok,
            destination = del,
            departureMillis = middayUtcMs,
            landmarks = WorldAviationCatalog.aerialLandmarks,
            homePlace = null,
        )
        assertTrue(
            "Midday flight must NOT be labeled 'Night flight'! Got: ${advice.details}",
            !advice.details.contains("Night flight", ignoreCase = true),
        )
    }

    @Test
    fun computeWindowLandmarksDoesNotShadowInRangeDuplicateWithOutOfRangeCandidate() {
        val cok = WorldAviationCatalog.byIata("COK")!!
        val trv = WorldAviationCatalog.byIata("TRV")!!
        val pose = FlightEngine.computeFlightPose(cok, trv, progressFraction = 0.25, windowSide = WindowSide.LEFT)
        val farFake = IndexedPlace("far", "Pezhathamavu", "Far duplicate", 35.0, 139.0, 100.0, PlaceKind.PLACE)
        val nearReal = IndexedPlace("near", "Pezhathamavu", "Home", Canon.HOME_LAT, Canon.HOME_LON, 132.0, PlaceKind.HOME, isHome = true)
        val visible = FlightEngine.computeWindowLandmarks(pose, listOf(farFake, nearReal))
        assertTrue("In-range landmark must not be shadowed by out-of-range duplicate!", visible.any { it.place.id == "near" })
    }

    @Test
    fun sphericalPassingAlertWorksOverLongRoute() {
        val del = WorldAviationCatalog.byIata("DEL")!!
        val lhr = WorldAviationCatalog.byIata("LHR")!!
        val pose = FlightEngine.computeFlightPose(del, lhr, progressFraction = 0.35, windowSide = WindowSide.LEFT)
        val dxb = WorldAviationCatalog.byIata("DXB")!!
        val dxbPlace = IndexedPlace("dxb", "Dubai", "Hub", dxb.latitude, dxb.longitude, 10.0, PlaceKind.PLACE)
        val alert = FlightEngine.computePassingAlert(pose, dxbPlace)
        assertTrue("Cross-track distance should be finite and positive", alert.closestDistanceM.isFinite() && alert.closestDistanceM > 0.0)
        // Flying NW from DEL to LHR, Dubai is to the south-west (LEFT window)
        assertEquals(WindowSide.LEFT, alert.windowSide)
    }
}

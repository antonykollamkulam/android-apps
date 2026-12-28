package app.sightline.core

import app.sightline.core.dem.DemSet
import app.sightline.core.dem.DemTile
import app.sightline.core.dem.ElevationSource
import app.sightline.core.dem.TerrariumTile
import app.sightline.core.geo.CameraPose
import app.sightline.core.geo.Canon
import app.sightline.core.geo.Ephemeris
import app.sightline.core.geo.LatLon
import app.sightline.core.geo.LatLonHeight
import app.sightline.core.geo.PanoramaEngine
import app.sightline.core.geo.Quat
import app.sightline.core.geo.ScreenEdge
import app.sightline.core.geo.Vec3
import app.sightline.core.geo.analyzeLos
import app.sightline.core.geo.apparentElevationDeg
import app.sightline.core.geo.basisFromPose
import app.sightline.core.geo.computeDisplayedHorizontalFovDeg
import app.sightline.core.geo.curvatureRefractionDropM
import app.sightline.core.geo.directGeodesic
import app.sightline.core.geo.edgeAnchor
import app.sightline.core.geo.formatLatLon
import app.sightline.core.geo.inverseGeodesic
import app.sightline.core.geo.projectDirection
import app.sightline.core.geo.projectEnu
import app.sightline.core.geo.raycastTerrain
import app.sightline.core.geo.sample3dSightline
import app.sightline.core.geo.signedDeltaDegrees
import app.sightline.core.geo.sightlineEnu
import app.sightline.core.geo.turnGuidance
import app.sightline.core.geo.unproject
import app.sightline.core.search.FuzzySearch
import app.sightline.core.search.IndexedPlace
import app.sightline.core.search.PlaceKind
import app.sightline.core.share.GpxCodec
import app.sightline.core.share.GpxWaypoint
import app.sightline.core.share.ShareParser
import app.sightline.net.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class SightlineCoreTests {

    @Test
    fun illikkalToHomeGeodesicMatchesReality() {
        val geo = inverseGeodesic(
            LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON),
            LatLon(Canon.HOME_LAT, Canon.HOME_LON),
        )
        assertEquals(20_600.0, geo.distanceM, 500.0)
        assertEquals(194.0, geo.bearingDeg, 2.0)

        val roundTrip = directGeodesic(LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON), geo.bearingDeg, geo.distanceM)
        assertEquals(Canon.HOME_LAT, roundTrip.latitude, 1e-4)
        assertEquals(Canon.HOME_LON, roundTrip.longitude, 1e-4)
    }

    @Test
    fun egm96GeoidCorrectionIsAccurateInKerala() {
        val keralaN = Canon.geoidUndulationM(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON)
        assertTrue("Expected Kerala geoid low around -90m, got $keralaN", keralaN in -110.0..-70.0)
        val msl = Canon.wgs84ToMsl(840.0, Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON)
        assertTrue("MSL should be higher than WGS84 in Kerala, got $msl", msl > 910.0)
    }

    @Test
    fun projectAndUnprojectRoundTripIncludingSteepPitch() {
        val poses = listOf(
            CameraPose(202.0, -8.0, 0.0, 52.0),
            CameraPose(45.0, 22.0, -15.0, 68.0),
            CameraPose(359.5, 86.0, 5.0, 50.0), // near zenith (gimbal-lock safe!)
        )
        for (pose in poses) {
            val basis = basisFromPose(pose)
            val w = 1080f
            val h = 2400f
            val targetBearing = (pose.headingDeg + 7.5) % 360.0
            val targetElev = (pose.pitchDeg - 4.0).coerceIn(-85.0, 85.0)
            val enu = sightlineEnu(targetBearing, targetElev, 15_000.0)
            val hit = projectEnu(enu, basis, w, h)
            assertTrue("Expected onScreen for pose $pose", hit.onScreen)
            val (bOut, eOut) = unproject(hit.x, hit.y, w, h, basis)
            assertEquals(0.0, signedDeltaDegrees(targetBearing, bOut), 0.15)
            assertEquals(targetElev, eOut, 0.15)
        }
    }

    @Test
    fun cameraFovAccountsForFillCenterCropAndUltrawide() {
        // 4:3 sensor (6.0mm x 4.5mm), 4.5mm focal length
        // Portrait 20:9 screen crops horizontal width relative to 4:3!
        val portrait20x9 = computeDisplayedHorizontalFovDeg(4.5, 6.0, 4.5, 1080f, 2400f, 1.0)
        val portrait4x3 = computeDisplayedHorizontalFovDeg(4.5, 6.0, 4.5, 1200f, 1600f, 1.0)
        assertTrue("20:9 portrait should have narrower HFOV ($portrait20x9) than 4:3 ($portrait4x3)", portrait20x9 < portrait4x3 - 10.0)

        val ultrawide = computeDisplayedHorizontalFovDeg(4.5, 6.0, 4.5, 1080f, 2400f, 0.5)
        val tele2x = computeDisplayedHorizontalFovDeg(4.5, 6.0, 4.5, 1080f, 2400f, 2.0)
        assertTrue("0.5x ultrawide ($ultrawide) must be wider than 1x ($portrait20x9)", ultrawide > portrait20x9 + 15.0)
        assertTrue("2x tele ($tele2x) must be narrower than 1x ($portrait20x9)", tele2x < portrait20x9 - 10.0)
    }

    @Test
    fun quaternionSlerpAndMatrixRoundTrip() {
        val q1 = Quat.fromAxisAngle(Vec3(0.0, 0.0, 1.0), 10.0)
        val q2 = Quat.fromAxisAngle(Vec3(0.0, 0.0, 1.0), 50.0)
        val mid = q1.slerp(q2, 0.5)
        assertEquals(20.0, q1.angularDistanceDeg(mid), 0.1)
        assertEquals(20.0, mid.angularDistanceDeg(q2), 0.1)
        val reconstructed = Quat.fromRotationMatrix(mid.toRotationMatrix())
        assertEquals(0.0, mid.angularDistanceDeg(reconstructed), 0.05)
    }

    @Test
    fun demSetFallsThroughOnVoidToCoarserTile() {
        val voidData = ShortArray(4) { DemTile.VOID.toShort() }
        val coarseData = ShortArray(4) { 750 }
        val fineTile = DemTile(2, 2, 9.0, 76.0, 0.01, 0.01, voidData, "30m")
        val coarseTile = DemTile(2, 2, 8.5, 75.5, 1.0, 1.0, coarseData, "90m")
        val set = DemSet(listOf(fineTile, coarseTile))
        val sampled = set.sample(9.005, 76.005)
        assertNotNull("DemSet must fall back from VOID fine tile to coarse tile!", sampled)
        assertEquals(750.0, sampled!!, 0.1)
    }

    @Test
    fun bundledCentralKeralaSldemParsesAndSamplesCleanly() {
        val sldem = File("src/main/assets/dem/central_kerala.sldem")
        if (!sldem.exists()) return
        val dem = sldem.inputStream().use { DemSet.fromSldemStream(it) }
        assertEquals(2, dem.sldemTileCount())

        val illikkal = dem.sample(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON)
        assertNotNull(illikkal)
        assertEquals("Illikkal Kallu ground elevation must match ~933m", 933.0, illikkal!!, 8.0)

        val home = dem.sample(Canon.HOME_LAT, Canon.HOME_LON)
        assertNotNull(home)
        assertEquals("Pezhathamavu Home elevation must match ~132m", 132.0, home!!, 5.0)

        val vagamon = dem.sample(Canon.VAGAMON_LAT, Canon.VAGAMON_LON)
        assertNotNull(vagamon)
        assertEquals("Vagamon elevation must match ~1004m", 1004.0, vagamon!!, 15.0)
    }

    @Test
    fun landscapeHorizonProjectsHorizontallyNotVertically() {
        // Device held upright in landscape (ROTATION_90: top of phone pointing West, screen looking North)
        // Device +X points World Up (0,0,1), Device +Y points World West (-1,0,0), Device +Z points World South (0,-1,0)
        // Row-major columns are device X, Y, Z in world (E, N, U):
        val landscapeRot90LookingNorth = floatArrayOf(
            0f, -1f,  0f, // World East
            0f,  0f, -1f, // World North (camera looks along -Z = +North!)
            1f,  0f,  0f, // World Up (+X is up in ROTATION_90!)
        )
        val basis = app.sightline.core.geo.basisFromRotationMatrix(landscapeRot90LookingNorth, surfaceRotationDeg = 90, horizontalFovDeg = 75.0)
        val leftHit = projectDirection(345.0, 0.0, basis, 2400f, 1080f)
        val rightHit = projectDirection(15.0, 0.0, basis, 2400f, 1080f)
        assertTrue(leftHit.onScreen && rightHit.onScreen)
        assertTrue("Horizon must span horizontally (leftX=${leftHit.x} < rightX=${rightHit.x})", leftHit.x < rightHit.x - 400f)
        assertEquals("Horizon must stay flat horizontally in landscape!", leftHit.y, rightHit.y, 4.0f)
    }

    @Test
    fun raycastHitsDistantRidgeInsteadOfImmediateGround() {
        // Synthetic DEM: observer stands on 500m plateau, ridge rises to 900m at 3000m north!
        val syntheticDem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double): Double {
                val d = inverseGeodesic(LatLon(10.0, 76.0), LatLon(latitude, longitude)).distanceM
                return when {
                    d < 100.0 -> 500.0
                    d < 2000.0 -> 450.0
                    d < 3500.0 -> 450.0 + ((d - 2000.0) / 1500.0) * 550.0
                    else -> 1000.0
                }
            }
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Synthetic"
        }

        val obs = LatLonHeight(10.0, 76.0, 501.5)
        // Aim up at +6 degrees north -> should hit the distant 3000m slope, NOT 5m in front!
        val hit = raycastTerrain(obs, bearingDeg = 0.0, elevationDeg = 6.0, dem = syntheticDem)
        assertNotNull("Expected raycast hit on distant mountain", hit)
        assertTrue("Hit distance should be > 2000m, got ${hit!!.distanceM}", hit.distanceM > 2000.0)
        assertTrue("Hit elevation should be > 750m, got ${hit.point.elevationM}", hit.point.elevationM > 750.0)
    }

    @Test
    fun losDetectsBlockingRidgeAndCalculatesLiftBoost() {
        // Blocking ridge of 700m halfway between observer (500m) and target (500m) 10km north
        val ridgeDem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double): Double {
                val d = inverseGeodesic(LatLon(10.0, 76.0), LatLon(latitude, longitude)).distanceM
                return if (d in 4500.0..5500.0) 700.0 else 500.0
            }
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Ridge"
        }

        val obs = LatLonHeight(10.0, 76.0, 501.5)
        val targetLl = directGeodesic(obs.latLon, 0.0, 10_000.0)
        val target = LatLonHeight(targetLl.latitude, targetLl.longitude, 500.0)
        val los = analyzeLos(obs, target, ridgeDem)
        assertTrue("Target should be hidden behind 700m ridge", los.isHidden)
        assertNotNull(los.occluderDistanceM)
        assertTrue("Required lift boost must be > 350m to see over 200m ridge at midpoint, got ${los.requiredBoostToSeeM}", los.requiredBoostToSeeM > 350.0)

        val dots = sample3dSightline(obs, target, los, steps = 30)
        assertTrue(dots.any { !it.isHidden })
        assertTrue(dots.any { it.isHidden })
    }

    @Test
    fun panoramaAndEphemerisProduceValidDataAndSvg() {
        val dem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double) = 600.0
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Flat600"
        }
        val obs = LatLonHeight(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 650.0)
        val pano = PanoramaEngine.compute(obs, dem, azimuthCount = 180)
        assertTrue(pano.hasTerrain)
        val svg = pano.toSvg("Test Viewpoint", emptyList())
        assertTrue(svg.contains("<svg"))
        assertTrue(svg.contains("Sightline 360° Panorama"))

        val summary = Ephemeris.computeDaySummary(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 1_766_480_000_000L, pano)
        assertTrue(summary.sunArc.size >= 90)
        assertNotNull(summary.ridgeSunriseMillis)
        assertNotNull(summary.ridgeSunsetMillis)
        assertTrue(summary.moonNow.illuminationPercent in 0..100)
    }

    @Test
    fun fuzzySearchHandlesPhoneticVariantsAndHome() {
        val places = listOf(
            IndexedPlace("1", "Pezhathamavu", "Home · Kanjirappally", Canon.HOME_LAT, Canon.HOME_LON, 132.0, PlaceKind.HOME, isHome = true),
            IndexedPlace("2", "Pezhakkappilly", "Village · Muvattupuzha", 10.019, 76.561, 45.0, PlaceKind.PLACE),
            IndexedPlace("3", "Illikkal Kallu", "Peak · Kottayam", Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 1036.0, PlaceKind.PEAK),
        )
        // Spelling variant "Pezhathumavu" (u instead of a) must match "Pezhathamavu" #1!
        val hits = FuzzySearch.search("Pezhathumavu", places, LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON))
        assertTrue(hits.isNotEmpty())
        assertEquals("Pezhathamavu", hits.first().place.name)

        // Searching "home" finds the Home pin!
        val homeHits = FuzzySearch.search("home", places, LatLon(Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON))
        assertEquals("Pezhathamavu", homeHits.first().place.name)
    }

    @Test
    fun shareParserAndGpxAndUpdaterSemverWork() {
        val p1 = ShareParser.parse("https://www.google.com/maps/place/Illikkal+Kallu/@9.75121,76.8211,15z")
        assertNotNull(p1)
        assertEquals(9.75121, p1!!.latitude!!, 1e-5)
        assertEquals(76.8211, p1.longitude!!, 1e-5)
        assertEquals("Illikkal Kallu", p1.label)

        val p2 = ShareParser.parse("9.57103, 76.7756")
        assertNotNull(p2)
        assertEquals(9.57103, p2!!.latitude!!, 1e-5)

        val gpx = GpxCodec.exportGpx(listOf(GpxWaypoint("Pezhathamavu", 9.57103, 76.7756, 132.0, "Home", "HOME")))
        val parsed = GpxCodec.importGpx(gpx)
        assertEquals(1, parsed.size)
        assertEquals("Pezhathamavu", parsed[0].name)
        assertEquals(132.0, parsed[0].elevationM!!, 0.2)

        assertTrue(AppUpdater.compareSemver("2.0.1", "2.0.0") > 0)
        assertTrue(AppUpdater.compareSemver("2.1.0", "2.0.9") > 0)
        assertEquals(0, AppUpdater.compareSemver("2.0.0", "2.0.0"))
        assertTrue(AppUpdater.compareSemver("1.0.2", "2.0.0") < 0)

        val mockJson = """
            [
              {"tag_name":"tailspin-v1.5.0","name":"Tailspin","draft":false,"body":"","html_url":"https://x","assets":[{"name":"Tailspin.apk","browser_download_url":"https://x/t.apk","size":100}]},
              {"tag_name":"sightline-v2.1.0","name":"Sightline 2.1.0","draft":false,"body":"SHA-256: `0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef`","html_url":"https://x","assets":[{"name":"Sightline-v2.1.0.apk","browser_download_url":"https://x/s.apk","size":5000}]}
            ]
        """.trimIndent()
        val rel = AppUpdater.findLatestSightlineRelease(mockJson)
        assertNotNull(rel)
        assertEquals("2.1.0", rel!!.versionName)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", rel.expectedSha256)
    }

    @Test
    fun terrariumRgbDecodingMatchesSpec() {
        // Sea level = 0 m -> 32768 = 128 * 256 -> R=128, G=0, B=0
        assertEquals(0f, TerrariumTile.decodeRgb(128, 0, 0), 0.01f)
        // 1000 m -> 33768 -> R=131, G=232, B=0
        assertEquals(1000f, TerrariumTile.decodeRgb(131, 232, 0), 0.01f)
    }

    @Test
    fun sightline3dDotsFormDistinctPerspectiveRunway() {
        val flatDem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double) = 500.0
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Flat"
        }
        val obs = LatLonHeight(10.0, 76.0, 501.5)
        val targetLl = directGeodesic(obs.latLon, 0.0, 10_000.0)
        val target = LatLonHeight(targetLl.latitude, targetLl.longitude, 500.0)
        val los = analyzeLos(obs, target, flatDem)
        val dots = sample3dSightline(obs, target, los, steps = 30)
        val basis = basisFromPose(CameraPose(0.0, 0.0, 0.0, 54.0))
        val projectedYs = dots.map { projectEnu(it.enu, basis, 1080f, 2400f) }
            .filter { it.onScreen }
            .map { it.y }
        assertTrue("Expected at least 10 visible 3D dots, got ${projectedYs.size}", projectedYs.size >= 10)
        val verticalSpreadPx = (projectedYs.maxOrNull()!! - projectedYs.minOrNull()!!)
        assertTrue("3D sightline dots must form a receding perspective runway (spread=${verticalSpreadPx}px)", verticalSpreadPx > 120f)
    }

    @Test
    fun panoramaVisibilityRejectsValleyTownBehindNearHillEvenWithTallerFarPeak() {
        // Observer at 500m looking North:
        // - Near hill at 1.2 km rises to 620 m (~ +5.7 deg)
        // - Valley town at 4.0 km sits at 500 m (~ 0 deg) -> MUST BE HIDDEN behind the 1.2 km hill!
        // - Far tall mountain at 30 km rises to 4500 m (~ +7.5 deg) -> taller than near hill!
        val dem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double): Double {
                val d = inverseGeodesic(LatLon(10.0, 76.0), LatLon(latitude, longitude)).distanceM
                return when {
                    d in 900.0..1500.0 -> 620.0
                    d in 29_400.0..30_600.0 -> 4500.0
                    else -> 500.0
                }
            }
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Test"
        }
        val obs = LatLonHeight(10.0, 76.0, 501.5)
        val pano = PanoramaEngine.compute(obs, dem, azimuthCount = 180)
        val townAppElev = apparentElevationDeg(obs.elevationM, 500.0, 4_000.0)
        assertFalse(
            "Valley town at 4 km behind 1.2 km hill must NOT be marked visible even with tall 30 km peak behind it!",
            pano.isLikelyVisible(0.0, townAppElev, 4_000.0),
        )
        val farPeakAppElev = apparentElevationDeg(obs.elevationM, 4500.0, 30_000.0)
        assertTrue(
            "Far 4500 m mountain rising above the near hill must be visible!",
            pano.isLikelyVisible(0.0, farPeakAppElev, 30_000.0),
        )
    }

    @Test
    fun edgeAnchorRespectsTelephotoNarrowFov() {
        // 4x telephoto zoom (~14 deg horizontal FOV): target 9 deg right of center is off-screen to the RIGHT,
        // NOT TOP/BOTTOM!
        val basis = basisFromPose(CameraPose(100.0, 0.0, 0.0, 14.0))
        val hit = projectDirection(109.0, 0.0, basis, 1080f, 2400f, 10_000.0)
        assertFalse("Target 9° off center should be off-screen at 14° FOV", hit.onScreen)
        val anchor = edgeAnchor(hit, 1080f, 2400f, 100.0, 109.0)
        assertEquals(ScreenEdge.RIGHT, anchor.edge)
    }

    @Test
    fun shareParserHandlesNullIslandGeoAndTrailingPunctuationAndIgnoresDdm() {
        val geoNullIsland = ShareParser.parse("geo:0,0?q=9.57103,76.7756(Pezhathamavu%20Home)")
        assertNotNull(geoNullIsland)
        assertEquals(9.57103, geoNullIsland!!.latitude!!, 1e-5)
        assertEquals(76.7756, geoNullIsland.longitude!!, 1e-5)
        assertEquals("Pezhathamavu Home", geoNullIsland.label)

        val geoNullZero = ShareParser.parse("geo:0.0,0.0?z=15&q=9.75121%2C76.8211(Illikkal+Kallu)")
        assertNotNull(geoNullZero)
        assertEquals(9.75121, geoNullZero!!.latitude!!, 1e-5)
        assertEquals("Illikkal Kallu", geoNullZero.label)

        val shortLink = ShareParser.parse("Meet me here: http://maps.app.goo.gl/AbCdEf12345).")
        assertNotNull(shortLink)
        assertEquals("https://maps.app.goo.gl/AbCdEf12345", shortLink!!.shortUrlToResolve)

        // DDM minutes format must not be misparsed as decimal degrees
        assertNull(ShareParser.parse("9° 34.26' N, 76° 46.54' E"))
    }

    @Test
    fun gpxCodecParsesSelfClosingWptAndCdataAndApos() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <wpt lat="9.50" lon="76.50"/>
              <wpt lat="9.75121" lon="76.82110">
                <ele>1036.0</ele>
                <name><![CDATA[Antony's Peak & View]]></name>
                <desc>St. Thomas&apos; Ridge</desc>
                <type>PEAK</type>
              </wpt>
            </gpx>
        """.trimIndent()
        val wpts = GpxCodec.importGpx(xml)
        assertEquals(2, wpts.size)
        assertEquals("Imported Pin", wpts[0].name)
        assertEquals(9.50, wpts[0].latitude, 1e-5)
        assertEquals("Antony's Peak & View", wpts[1].name)
        assertEquals("St. Thomas' Ridge", wpts[1].description)
        assertEquals("PEAK", wpts[1].category)
        assertEquals(1036.0, wpts[1].elevationM!!, 0.1)

        // Round-trip apostrophe escaping
        val exported = GpxCodec.exportGpx(listOf(wpts[1]))
        val reimported = GpxCodec.importGpx(exported)
        assertEquals(1, reimported.size)
        assertEquals("Antony's Peak & View", reimported[0].name)
        assertEquals("St. Thomas' Ridge", reimported[0].description)
    }

    @Test
    fun fuzzySearchHandlesUnicodeScriptsPhoneticDoubledVowelsAndWordTypos() {
        val places = listOf(
            IndexedPlace("1", "Poonjar", "Town · Kottayam", 9.67, 76.82, 120.0, PlaceKind.PLACE),
            IndexedPlace("2", "Mount Everest", "Peak · Himalaya", 27.9881, 86.925, 8848.0, PlaceKind.PEAK),
            IndexedPlace("3", "ഇല്ലിക്കൽ കല്ല്", "Peak · Kottayam", Canon.ILLIKKAL_LAT, Canon.ILLIKKAL_LON, 1036.0, PlaceKind.PEAK),
        )
        // Non-matching Malayalam query must NOT match English entries
        val nonMatch = FuzzySearch.search("കൊച്ചി", places, LatLon(9.7, 76.8))
        assertTrue("Unrelated non-Latin query must return empty, got $nonMatch", nonMatch.isEmpty())

        // Doubled vowel phonetic collapse: "Punjar" -> "Poonjar"
        val punjarHits = FuzzySearch.search("Punjar", places, LatLon(9.7, 76.8))
        assertTrue(punjarHits.isNotEmpty())
        assertEquals("Poonjar", punjarHits.first().place.name)

        // Word-level edit distance: "everst" -> "Mount Everest"
        val everestHits = FuzzySearch.search("everst", places, LatLon(9.7, 76.8))
        assertTrue(everestHits.isNotEmpty())
        assertEquals("Mount Everest", everestHits.first().place.name)
    }

    @Test
    fun appUpdaterFiltersPrereleasesParsesBoldShaAndPrefersReleaseApk() {
        assertTrue(AppUpdater.compareSemver("2.0.3", "2.0.3-beta.1") > 0)
        assertTrue(AppUpdater.compareSemver("2.0.3-beta.2", "2.0.3-beta.1") > 0)

        val mockJson = """
            [
              {"tag_name":"sightline-v9.0.0-beta.1","name":"Beta","draft":false,"prerelease":true,"body":"","html_url":"https://x","assets":[{"name":"Sightline-beta.apk","browser_download_url":"https://x/b.apk","size":100}]},
              {"tag_name":"sightline-v2.0.3","name":"Sightline 2.0.3","draft":false,"prerelease":false,"body":"**SHA-256:** `abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789`","html_url":"https://x","assets":[
                {"name":"Sightline-v2.0.3-debug.apk","browser_download_url":"https://x/debug.apk","size":4000},
                {"name":"Sightline-v2.0.3-release.apk","browser_download_url":"https://x/release.apk","size":5000}
              ]}
            ]
        """.trimIndent()
        val rel = AppUpdater.findLatestSightlineRelease(mockJson)
        assertNotNull(rel)
        assertEquals("2.0.3", rel!!.versionName)
        assertEquals("https://x/release.apk", rel.apkDownloadUrl)
        assertEquals("abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789", rel.expectedSha256)
    }

    @Test
    fun formatLatLonHandlesAllFourHemispheres() {
        assertEquals("9.5710°N, 76.7756°E", formatLatLon(9.5710, 76.7756, 4))
        assertEquals("33.8688°S, 151.2093°E", formatLatLon(-33.8688, 151.2093, 4))
        assertEquals("37.7749°N, 122.4194°W", formatLatLon(37.7749, -122.4194, 4))
        assertEquals("22.9068°S, 43.1729°W", formatLatLon(-22.9068, -43.1729, 4))
    }

    @Test
    fun panoramaProduces14OccludedLayersAnd3dHillshadedReliefBuffer() {
        // Two-tier mountain range: near hill at 1.2 km + tall ridge at 12 km
        val dem = object : ElevationSource {
            override fun sample(latitude: Double, longitude: Double): Double {
                val d = inverseGeodesic(LatLon(10.0, 76.0), LatLon(latitude, longitude)).distanceM
                return when {
                    d in 900.0..1500.0 -> 620.0 + (longitude - 76.0) * 15_000.0
                    d in 10_500.0..13_500.0 -> 1400.0 + (longitude - 76.0) * 12_000.0
                    else -> 500.0
                }
            }
            override fun covers(latitude: Double, longitude: Double) = true
            override fun sourceLabel(latitude: Double, longitude: Double) = "Test3D"
        }
        val obs = LatLonHeight(10.0, 76.0, 501.5)
        val pano = PanoramaEngine.compute(obs, dem, azimuthCount = 360)
        assertEquals(14, pano.layerCount)
        assertTrue("Expected 3D relief buffer to be generated", pano.hasRelief)
        assertEquals(360, pano.reliefWidth)
        assertEquals(PanoramaEngine.RELIEF_HEIGHT, pano.reliefHeight)

        // Verify both transparent sky pixels AND opaque 3D shaded mountain pixels + white rim exist!
        val skyCount = pano.reliefPixels.count { (it ushr 24) == 0 }
        val mountainCount = pano.reliefPixels.count { (it ushr 24) == 255 }
        val rimCount = pano.reliefPixels.count { (it ushr 24) == 255 && ((it shr 16) and 0xFF) >= 220 }
        assertTrue("Expected transparent sky pixels above skyline, got $skyCount", skyCount > 1000)
        assertTrue("Expected opaque 3D hillshaded mountain pixels, got $mountainCount", mountainCount > 1000)
        assertTrue("Expected crisp white ridge rim pixels, got $rimCount", rimCount > 100)
    }
}

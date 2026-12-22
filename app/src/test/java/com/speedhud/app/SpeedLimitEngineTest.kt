package com.speedhud.app

import com.speedhud.app.data.OverpassRoadLookupRepository
import com.speedhud.app.data.RulesRepository
import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.RegionPreference
import com.speedhud.app.data.model.RoadCategory
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.data.model.VehicleClass
import com.speedhud.app.domain.SpeedLimitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SpeedLimitEngineTest {

    private lateinit var engine: SpeedLimitEngine

    @Before
    fun setUp() {
        val candidatePaths = listOf(
            File("src/main/assets/rules.json"),
            File("app/src/main/assets/rules.json"),
        )
        val rulesFile = candidatePaths.firstOrNull { it.exists() }
            ?: error("Could not locate rules.json from ${File(".").absolutePath}")
        val config = RulesRepository.parseRulesJson(rulesFile.readText())
        engine = SpeedLimitEngine(config)
    }

    @Test
    fun keralaDividedSixAndFourLaneNhCarIs100With5PercentTolerance() {
        val sixLane = OsmRoadContext(
            roadName = "NH 66",
            roadRef = "NH 66",
            highwayTag = "trunk",
            roadType = RoadType.NH,
            totalLanes = 6,
            isDivided = true,
        )
        val sixRes = engine.resolve(sixLane, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(100, sixRes.limitKmh)
        assertEquals(105, sixRes.alertThresholdKmh)
        assertFalse(sixRes.isSpecialZone)
        assertEquals(RoadCategory.NH_SIX_LANE_DIVIDED, sixRes.roadCategory)

        val fourLane = sixLane.copy(totalLanes = 4)
        val fourRes = engine.resolve(fourLane, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = false)
        assertEquals(100, fourRes.limitKmh)
        assertEquals(100, fourRes.alertThresholdKmh)
        assertEquals(RoadCategory.NH_FOUR_LANE_DIVIDED, fourRes.roadCategory)
        assertTrue(fourRes.isConfirmedGeometry)
    }

    @Test
    fun keralaUndividedNhCarIs90AndAlertThresholdIs94() {
        val road = OsmRoadContext(
            roadName = "NH 183",
            roadRef = "NH 183",
            highwayTag = "trunk",
            roadType = RoadType.NH,
            totalLanes = 2,
            isDivided = false,
        )
        val result = engine.resolve(road, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(90, result.limitKmh)
        assertEquals(94, result.alertThresholdKmh)
        assertEquals(RoadCategory.NH_OTHER, result.roadCategory)
    }

    @Test
    fun keralaUndividedFourLaneNhNeverGets100() {
        val road = OsmRoadContext(
            roadName = "NH Bypass",
            roadRef = "NH 85",
            highwayTag = "trunk",
            roadType = RoadType.NH,
            totalLanes = 4,
            isDivided = false,
        )
        val result = engine.resolve(road, StateCode.KL, VehicleClass.M1_CAR)
        assertEquals(90, result.limitKmh)
        assertEquals(RoadCategory.NH_OTHER, result.roadCategory)
    }

    @Test
    fun keralaMcRoadSh1UndividedMustResolveTo80Not90() {
        val mcRoad = OsmRoadContext(
            roadName = "MC Road",
            roadRef = "SH 1",
            highwayTag = "primary",
            roadType = RoadType.SH,
            totalLanes = 2,
            isDivided = false,
        )
        val result = engine.resolve(mcRoad, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(80, result.limitKmh)
        assertEquals(84, result.alertThresholdKmh)
        assertEquals(RoadCategory.SH_OTHER_OR_MDR, result.roadCategory)
    }

    @Test
    fun keralaDividedFourLaneShCarIs90() {
        val dividedSh = OsmRoadContext(
            roadName = "SH 1 (Four-Lane Divided Stretch)",
            roadRef = "SH 1",
            highwayTag = "primary",
            roadType = RoadType.SH,
            totalLanes = 4,
            isDivided = true,
        )
        val result = engine.resolve(dividedSh, StateCode.KL, VehicleClass.M1_CAR)
        assertEquals(90, result.limitKmh)
        assertEquals(RoadCategory.SH_FOUR_LANE_DIVIDED, result.roadCategory)
    }

    @Test
    fun keralaMdrSecondaryAndOtherRoadsResolveCorrectly() {
        val mdr = OsmRoadContext(highwayTag = "secondary", roadType = RoadType.MDR)
        assertEquals(80, engine.resolve(mdr, StateCode.KL, VehicleClass.M1_CAR).limitKmh)

        val tertiary = OsmRoadContext(highwayTag = "tertiary", roadType = RoadType.OTHER)
        assertEquals(70, engine.resolve(tertiary, StateCode.KL, VehicleClass.M1_CAR).limitKmh)
    }

    @Test
    fun keralaAllVehicleClassesMatchOfficialTable() {
        val nh6 = OsmRoadContext(highwayTag = "trunk", roadType = RoadType.NH, totalLanes = 6, isDivided = true)
        val nh2 = OsmRoadContext(highwayTag = "trunk", roadType = RoadType.NH, totalLanes = 2, isDivided = false)
        val sh4 = OsmRoadContext(highwayTag = "primary", roadType = RoadType.SH, totalLanes = 4, isDivided = true)
        val sh2 = OsmRoadContext(highwayTag = "primary", roadType = RoadType.SH, totalLanes = 2, isDivided = false)
        val other = OsmRoadContext(highwayTag = "tertiary", roadType = RoadType.OTHER)
        val city = OsmRoadContext(highwayTag = "tertiary", roadType = RoadType.OTHER, isMunicipalLimit = true)

        assertEquals(90, engine.resolve(nh6, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(85, engine.resolve(nh2, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(80, engine.resolve(sh4, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(70, engine.resolve(sh2, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(60, engine.resolve(other, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(50, engine.resolve(city, StateCode.KL, VehicleClass.M2_M3_BUS).limitKmh)

        assertEquals(80, engine.resolve(nh6, StateCode.KL, VehicleClass.N_GOODS).limitKmh)
        assertEquals(70, engine.resolve(nh2, StateCode.KL, VehicleClass.N_GOODS).limitKmh)
        assertEquals(65, engine.resolve(sh2, StateCode.KL, VehicleClass.N_GOODS).limitKmh)
        assertEquals(60, engine.resolve(other, StateCode.KL, VehicleClass.N_GOODS).limitKmh)
        assertEquals(50, engine.resolve(city, StateCode.KL, VehicleClass.N_GOODS).limitKmh)

        assertEquals(60, engine.resolve(nh6, StateCode.KL, VehicleClass.TWO_WHEELER).limitKmh)
        val nh4 = OsmRoadContext(highwayTag = "trunk", roadType = RoadType.NH, totalLanes = 4, isDivided = true)
        assertEquals(60, engine.resolve(nh4, StateCode.KL, VehicleClass.TWO_WHEELER).limitKmh)
        assertEquals(50, engine.resolve(city, StateCode.KL, VehicleClass.TWO_WHEELER).limitKmh)

        assertEquals(50, engine.resolve(nh6, StateCode.KL, VehicleClass.THREE_WHEELER).limitKmh)
        assertEquals(50, engine.resolve(city, StateCode.KL, VehicleClass.THREE_WHEELER).limitKmh)
    }

    @Test
    fun schoolAndHospitalZonesEmitTemporaryAlertBannerWithoutOverwritingRoadLimit() {
        val schoolRoad = OsmRoadContext(
            highwayTag = "trunk",
            roadRef = "NH 66",
            roadType = RoadType.NH,
            totalLanes = 4,
            isDivided = true,
            nearSchool = true,
        )
        val hospitalRoad = OsmRoadContext(
            highwayTag = "primary",
            roadRef = "SH 1",
            roadType = RoadType.SH,
            totalLanes = 2,
            isDivided = false,
            nearHospital = true,
        )

        val schoolRes = engine.resolve(schoolRoad, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(100, schoolRes.limitKmh)
        assertEquals(105, schoolRes.alertThresholdKmh)
        assertTrue(schoolRes.isSpecialZone)
        assertEquals("School Zone · Slow to 25", schoolRes.activeZoneAlert)
        assertEquals(RoadCategory.NH_FOUR_LANE_DIVIDED, schoolRes.roadCategory)

        val pastSchoolRes = engine.resolve(schoolRoad.copy(nearSchool = false), StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(100, pastSchoolRes.limitKmh)
        assertFalse(pastSchoolRes.isSpecialZone)
        assertNull(pastSchoolRes.activeZoneAlert)

        val schoolShRes = engine.resolve(
            hospitalRoad.copy(nearHospital = false, nearSchool = true),
            StateCode.KL,
            VehicleClass.M1_CAR,
            useToleranceBuffer = true,
        )
        assertEquals(80, schoolShRes.limitKmh)
        assertEquals(84, schoolShRes.alertThresholdKmh)
        assertTrue(schoolShRes.isSpecialZone)
        assertEquals("School Zone · Slow to 25", schoolShRes.activeZoneAlert)
        assertEquals(RoadCategory.SH_OTHER_OR_MDR, schoolShRes.roadCategory)

        val hospitalRes = engine.resolve(hospitalRoad, StateCode.KL, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(80, hospitalRes.limitKmh)
        assertEquals(84, hospitalRes.alertThresholdKmh)
        assertTrue(hospitalRes.isSpecialZone)
        assertEquals("Hospital Zone · Slow to 25", hospitalRes.activeZoneAlert)
        assertEquals(RoadCategory.SH_OTHER_OR_MDR, hospitalRes.roadCategory)

        assertEquals("CAR", VehicleClass.M1_CAR.shortLabel)
        assertEquals("BIKE", VehicleClass.TWO_WHEELER.shortLabel)
    }

    @Test
    fun tamilNaduRulesHaveZeroToleranceAndMatchMorthLimits() {
        val nh4 = OsmRoadContext(highwayTag = "trunk", roadType = RoadType.NH, totalLanes = 4, isDivided = true)
        val nh2 = OsmRoadContext(highwayTag = "trunk", roadType = RoadType.NH, totalLanes = 2, isDivided = false)
        val sh4 = OsmRoadContext(highwayTag = "primary", roadType = RoadType.SH, totalLanes = 4, isDivided = true)
        val sh2 = OsmRoadContext(highwayTag = "primary", roadType = RoadType.SH, totalLanes = 2, isDivided = false)
        val city = OsmRoadContext(highwayTag = "tertiary", roadType = RoadType.OTHER, isMunicipalLimit = true)

        val nh4Res = engine.resolve(nh4, StateCode.TN, VehicleClass.M1_CAR, useToleranceBuffer = true)
        assertEquals(100, nh4Res.limitKmh)
        assertEquals(100, nh4Res.alertThresholdKmh)
        assertEquals(70, engine.resolve(nh2, StateCode.TN, VehicleClass.M1_CAR).limitKmh)
        assertEquals(100, engine.resolve(sh4, StateCode.TN, VehicleClass.M1_CAR).limitKmh)
        assertEquals(70, engine.resolve(sh2, StateCode.TN, VehicleClass.M1_CAR).limitKmh)
        assertEquals(70, engine.resolve(city, StateCode.TN, VehicleClass.M1_CAR).limitKmh)

        assertEquals(80, engine.resolve(nh4, StateCode.TN, VehicleClass.TWO_WHEELER).limitKmh)
        assertEquals(60, engine.resolve(nh2, StateCode.TN, VehicleClass.TWO_WHEELER).limitKmh)

        assertEquals(90, engine.resolve(nh4, StateCode.TN, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(60, engine.resolve(city, StateCode.TN, VehicleClass.M2_M3_BUS).limitKmh)

        assertEquals(80, engine.resolve(nh4, StateCode.TN, VehicleClass.N_GOODS).limitKmh)
        assertEquals(60, engine.resolve(city, StateCode.TN, VehicleClass.N_GOODS).limitKmh)

        assertEquals(50, engine.resolve(nh4, StateCode.TN, VehicleClass.THREE_WHEELER).limitKmh)
    }

    @Test
    fun chennaiAndTirunelveliCityOverridesApplyCorrectly() {
        val arterial = OsmRoadContext(
            highwayTag = "primary",
            roadType = RoadType.SH,
            isMunicipalLimit = true,
            cityName = "Chennai",
        )
        assertEquals(60, engine.resolve(arterial, StateCode.TN, VehicleClass.M1_CAR).limitKmh)
        assertEquals(50, engine.resolve(arterial, StateCode.TN, VehicleClass.M2_M3_BUS).limitKmh)
        assertEquals(50, engine.resolve(arterial, StateCode.TN, VehicleClass.N_GOODS).limitKmh)
        assertEquals(50, engine.resolve(arterial, StateCode.TN, VehicleClass.TWO_WHEELER).limitKmh)
        assertEquals(40, engine.resolve(arterial, StateCode.TN, VehicleClass.THREE_WHEELER).limitKmh)

        val chennaiResidential = arterial.copy(highwayTag = "residential", isResidential = true)
        assertEquals(30, engine.resolve(chennaiResidential, StateCode.TN, VehicleClass.M1_CAR).limitKmh)

        val tirunelveliRoad = OsmRoadContext(
            highwayTag = "secondary",
            roadType = RoadType.MDR,
            isMunicipalLimit = true,
            cityName = "Tirunelveli",
        )
        VehicleClass.entries.forEach { vc ->
            assertEquals(30, engine.resolve(tirunelveliRoad, StateCode.TN, vc).limitKmh)
        }
        assertEquals("Chennai", engine.detectCityOverride(13.0827, 80.2707))
        assertEquals("Tirunelveli", engine.detectCityOverride(8.7139, 77.7567))
    }

    @Test
    fun explicitMaxSpeedCappedByStatewideCapAndOutOfRangeIgnored() {
        val posted110 = OsmRoadContext(
            roadName = "Express Stretch",
            roadRef = "NH 66",
            highwayTag = "trunk",
            roadType = RoadType.NH,
            totalLanes = 4,
            isDivided = true,
            postedMaxSpeedKmh = 110,
        )
        // KL M1_CAR statewideCap = 100, TWO_WHEELER statewideCap = 60
        assertEquals(100, engine.resolve(posted110, StateCode.KL, VehicleClass.M1_CAR).limitKmh)
        assertEquals(60, engine.resolve(posted110, StateCode.KL, VehicleClass.TWO_WHEELER).limitKmh)
        // TN M1_CAR statewideCap = 120 -> 110 allowed
        assertEquals(110, engine.resolve(posted110, StateCode.TN, VehicleClass.M1_CAR).limitKmh)

        // Out of range (10 km/h < 15) ignored -> falls back to matrix (100 km/h)
        val outOfRange = posted110.copy(postedMaxSpeedKmh = 10)
        assertEquals(100, engine.resolve(outOfRange, StateCode.KL, VehicleClass.M1_CAR).limitKmh)
    }

    @Test
    fun keralaOfficialMvdTableOverridesOutdatedOsmMaxspeedOnSh52AndAllowsLocalSlowZones() {
        val sh52Outdated60 = OsmRoadContext(
            roadName = "Palghat-Ottapalam-Shornur Road",
            roadRef = "SH 52",
            highwayTag = "primary",
            roadType = RoadType.SH,
            totalLanes = 2,
            isDivided = false,
            isMunicipalLimit = false,
            postedMaxSpeedKmh = 60,
        )

        // Outdated OSM maxspeed=60 must NOT override Kerala MVD Gazette SH limit (80 Car / 60 Bike)
        assertEquals(80, engine.resolve(sh52Outdated60, StateCode.KL, VehicleClass.M1_CAR).limitKmh)
        assertEquals(60, engine.resolve(sh52Outdated60, StateCode.KL, VehicleClass.TWO_WHEELER).limitKmh)

        // Local slow zone (15..40 km/h) such as a narrow bridge or hairpin still applies when non-municipal
        val localBridge30 = sh52Outdated60.copy(postedMaxSpeedKmh = 30)
        assertEquals(30, engine.resolve(localBridge30, StateCode.KL, VehicleClass.M1_CAR).limitKmh)

        // Municipal limit (50 km/h) takes top KL road priority over outdated/slow tags on SH
        val municipalSh52 = localBridge30.copy(isMunicipalLimit = true)
        assertEquals(50, engine.resolve(municipalSh52, StateCode.KL, VehicleClass.M1_CAR).limitKmh)
    }

    @Test
    fun keralaLocalUnclassifiedAndResidentialRoadsWithoutMaxspeedReturnNull() {
        val unclassified = OsmRoadContext(
            roadName = "Panchayat Pocket Road",
            highwayTag = "unclassified",
            roadType = RoadType.OTHER,
            isMunicipalLimit = true,
        )
        val residential = OsmRoadContext(
            roadName = "Lane 4",
            highwayTag = "residential",
            roadType = RoadType.OTHER,
            isResidential = true,
            isMunicipalLimit = true,
        )
        val service = OsmRoadContext(highwayTag = "service", roadType = RoadType.OTHER)
        val livingStreet = OsmRoadContext(highwayTag = "living_street", roadType = RoadType.OTHER)

        for (road in listOf(unclassified, residential, service, livingStreet)) {
            val res = engine.resolve(road, StateCode.KL, VehicleClass.M1_CAR)
            assertNull("Expected null limit for ${road.highwayTag}", res.limitKmh)
            assertNull(res.alertThresholdKmh)
            assertEquals(RoadCategory.UNKNOWN, res.roadCategory)
            assertFalse(engine.isOverspeeding(currentSpeedKmh = 65, alertThresholdKmh = res.alertThresholdKmh))
        }

        // Explicit maxspeed still applies on local streets; school zone keeps unknown limit and sets advisory banner
        val postedLocal = residential.copy(postedMaxSpeedKmh = 35)
        assertEquals(35, engine.resolve(postedLocal, StateCode.KL, VehicleClass.M1_CAR).limitKmh)

        val schoolLocal = residential.copy(nearSchool = true)
        val schoolLocalRes = engine.resolve(schoolLocal, StateCode.KL, VehicleClass.M1_CAR)
        assertNull(schoolLocalRes.limitKmh)
        assertEquals("School Zone · Slow to 25", schoolLocalRes.activeZoneAlert)
        assertTrue(schoolLocalRes.isSpecialZone)
    }

    @Test
    fun unknownRoadReturnsNullLimitAndNeverOverspeeds() {
        val result = engine.resolve(null, StateCode.KL, VehicleClass.M1_CAR)
        assertNull(result.limitKmh)
        assertNull(result.alertThresholdKmh)
        assertEquals(RoadCategory.UNKNOWN, result.roadCategory)
        assertFalse(engine.isOverspeeding(currentSpeedKmh = 95, alertThresholdKmh = result.alertThresholdKmh))
    }

    @Test
    fun overspeedingUsesComputedAlertThreshold() {
        assertFalse(engine.isOverspeeding(currentSpeedKmh = 84, alertThresholdKmh = 84))
        assertTrue(engine.isOverspeeding(currentSpeedKmh = 85, alertThresholdKmh = 84))
    }

    @Test
    fun stateDetectionSeparatesKeralaAndTamilNaduAndRespectsManualOverride() {
        assertEquals(StateCode.KL, engine.detectState(9.9312, 76.2673))
        assertEquals(StateCode.KL, engine.detectState(10.7867, 76.6548))
        assertEquals(StateCode.TN, engine.detectState(11.0168, 76.9558))
        assertEquals(StateCode.TN, engine.detectState(13.0827, 80.2707))
        assertEquals(StateCode.TN, engine.detectState(9.9252, 78.1198))
        assertEquals(
            StateCode.TN,
            engine.detectState(9.9312, 76.2673, preference = RegionPreference.TN),
        )
    }

    @Test
    fun overpassParserHandlesBearingAdminLevelsAndDividedLanes() {
        val query = OverpassRoadLookupRepository.buildCorridorOverpassQuery(13.082700, 80.270700)
        assertTrue(query.contains("way(around:2000,13.082700,80.270700)"))
        assertTrue(query.contains("nwr(around:2000,13.082700,80.270700)"))
        assertTrue(query.contains("is_in(13.082700,80.270700)->.a"))

        val overpassJson = """
            {
              "elements": [
                {
                  "type": "way",
                  "id": 101,
                  "tags": {
                    "highway": "residential",
                    "name": "Cross Street",
                    "lanes": "2",
                    "oneway": "yes"
                  },
                  "geometry": [
                    {"lat": 13.0827, "lon": 80.2705},
                    {"lat": 13.0827, "lon": 80.2709}
                  ]
                },
                {
                  "type": "way",
                  "id": 102,
                  "tags": {
                    "highway": "trunk",
                    "ref": "NH 48",
                    "lanes": "3",
                    "oneway": "yes"
                  },
                  "geometry": [
                    {"lat": 13.0825, "lon": 80.2707},
                    {"lat": 13.0829, "lon": 80.2707}
                  ]
                },
                {
                  "type": "node",
                  "id": 201,
                  "tags": {
                    "amenity": "school",
                    "name": "Govt High School"
                  }
                },
                {
                  "type": "area",
                  "id": 301,
                  "tags": {
                    "boundary": "administrative",
                    "admin_level": "4",
                    "name": "Tamil Nadu",
                    "ISO3166-2": "IN-TN"
                  }
                },
                {
                  "type": "area",
                  "id": 302,
                  "tags": {
                    "boundary": "administrative",
                    "admin_level": "8",
                    "name": "Greater Chennai Corporation"
                  }
                }
              ]
            }
        """.trimIndent()

        val northCtx = OverpassRoadLookupRepository.parseOverpassResponse(
            jsonBody = overpassJson,
            queryLat = 13.0827,
            queryLon = 80.2707,
            bearingDegrees = 2f,
        )
        assertEquals("NH 48", northCtx?.roadRef)
        assertEquals(RoadType.NH, northCtx?.roadType)
        assertEquals(6, northCtx?.totalLanes)
        assertTrue(northCtx?.isDivided == true)
        assertTrue(northCtx?.nearSchool == true)
        assertEquals(StateCode.TN, northCtx?.stateCode)
        assertTrue(northCtx?.isMunicipalLimit == true)
        assertEquals("Chennai", northCtx?.cityName)

        val northCityRes = engine.resolve(northCtx, StateCode.TN, VehicleClass.M1_CAR)
        assertEquals(60, northCityRes.limitKmh)
        assertEquals("School Zone · Slow to 25", northCityRes.activeZoneAlert)

        val eastCtx = OverpassRoadLookupRepository.parseOverpassResponse(
            jsonBody = overpassJson,
            queryLat = 13.0827,
            queryLon = 80.2707,
            bearingDegrees = 90f,
        )
        assertEquals("Cross Street", eastCtx?.roadName)
        assertFalse(eastCtx?.isDivided == true)
        assertEquals(2, eastCtx?.totalLanes)
    }

    @Test
    fun corridorCacheMatchesLocalRoadAndHazardsWithinRadiusWithoutNetwork() {
        val corridorJson = """
            {
              "elements": [
                {
                  "type": "way",
                  "id": 100646358,
                  "tags": {
                    "highway": "trunk",
                    "ref": "NH 544",
                    "lanes": "3",
                    "oneway": "yes"
                  },
                  "geometry": [
                    {"lat": 10.2950, "lon": 76.3370},
                    {"lat": 10.2980, "lon": 76.3370}
                  ]
                },
                {
                  "type": "node",
                  "id": 901,
                  "lat": 10.2975,
                  "lon": 76.3370,
                  "tags": {
                    "amenity": "school"
                  }
                },
                {
                  "type": "area",
                  "id": 1,
                  "tags": {
                    "boundary": "administrative",
                    "admin_level": "4",
                    "name": "Kerala",
                    "ISO3166-2": "IN-KL"
                  }
                }
              ]
            }
        """.trimIndent()

        val snapshot = OverpassRoadLookupRepository.parseCorridorSnapshot(
            jsonBody = corridorJson,
            centerLat = 10.2960,
            centerLon = 76.3370,
        )!!

        // At 10.2955 (~220m south of school) -> NH 544 6-lane divided -> 100 km/h
        val highwayMatch = OverpassRoadLookupRepository.matchSnapshotLocally(
            snapshot = snapshot,
            queryLat = 10.2955,
            queryLon = 76.3370,
            bearingDegrees = 0f,
        )
        assertEquals(100, engine.resolve(highwayMatch, StateCode.KL, VehicleClass.M1_CAR).limitKmh)

        // At 10.2974 (~11m from school node, within 100 m) -> NH 544 stays 100 km/h + school alert banner
        val schoolMatch = OverpassRoadLookupRepository.matchSnapshotLocally(
            snapshot = snapshot,
            queryLat = 10.2974,
            queryLon = 76.3370,
            bearingDegrees = 0f,
        )
        assertTrue(schoolMatch?.nearSchool == true)
        val schoolRes = engine.resolve(schoolMatch, StateCode.KL, VehicleClass.M1_CAR)
        assertEquals(100, schoolRes.limitKmh)
        assertEquals("School Zone · Slow to 25", schoolRes.activeZoneAlert)

        // At 10.2965 (~111m south of school node, past 100 m) -> alert clears automatically
        val clearedMatch = OverpassRoadLookupRepository.matchSnapshotLocally(
            snapshot = snapshot,
            queryLat = 10.2965,
            queryLon = 76.3370,
            bearingDegrees = 0f,
        )
        assertFalse(clearedMatch?.nearSchool == true)
        assertNull(engine.resolve(clearedMatch, StateCode.KL, VehicleClass.M1_CAR).activeZoneAlert)

        // ~30 m perpendicular offset from NH 544 (> 22 m strict snap radius) must return null
        val parallelFarMatch = OverpassRoadLookupRepository.matchSnapshotLocally(
            snapshot = snapshot,
            queryLat = 10.2960,
            queryLon = 76.33728,
            bearingDegrees = 0f,
        )
        assertNull(parallelFarMatch)
    }
}

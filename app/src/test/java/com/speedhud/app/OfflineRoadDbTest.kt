package com.speedhud.app

import com.speedhud.app.data.OfflineMuniRecord
import com.speedhud.app.data.OfflineRoadRecord
import com.speedhud.app.data.OfflineSqliteRoadRepository
import com.speedhud.app.data.RulesRepository
import com.speedhud.app.data.model.RoadCategory
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.data.model.VehicleClass
import com.speedhud.app.domain.SpeedLimitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class OfflineRoadDbTest {

    private lateinit var engine: SpeedLimitEngine

    @Before
    fun setUp() {
        val candidatePaths = listOf(
            File("src/main/assets/rules.json"),
            File("app/src/main/assets/rules.json"),
        )
        val rulesFile = candidatePaths.firstOrNull { it.exists() }
            ?: error("Could not locate rules.json")
        engine = SpeedLimitEngine(RulesRepository.parseRulesJson(rulesFile.readText()))
    }

    @Test
    fun nh66KochiDividedFourLaneResolvesTo100CarAnd60Bike() {
        val nh66Record = OfflineRoadRecord(
            id = 180234624L,
            highway = "trunk",
            ref = "NH 66",
            name = "Salem - Kochi - Kanyakumari Road",
            totalLanes = 4,
            isDivided = true,
            maxSpeedKmh = null,
            points = listOf(
                10.0258 to 76.3081,
                10.0265 to 76.3085,
            ),
        )

        val kochiCorp = OfflineMuniRecord(
            id = 6001L,
            name = "Kochi",
            adminLevel = 8,
            rings = listOf(
                listOf(
                    9.9000 to 76.2200,
                    9.9000 to 76.3800,
                    10.0800 to 76.3800,
                    10.0800 to 76.2200,
                ),
            ),
        )

        val roadCtx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(nh66Record),
            municipalities = listOf(kochiCorp),
            latitude = 10.0261,
            longitude = 76.3083,
            bearingDegrees = 25f,
        )
        assertNotNull(roadCtx)
        assertEquals("NH 66", roadCtx?.roadRef)
        assertEquals(RoadType.NH, roadCtx?.roadType)

        val carRes = engine.resolve(roadCtx, StateCode.KL, VehicleClass.M1_CAR)
        assertEquals(100, carRes.limitKmh)
        assertEquals(RoadCategory.NH_FOUR_LANE_DIVIDED, carRes.roadCategory)

        val bikeRes = engine.resolve(roadCtx, StateCode.KL, VehicleClass.TWO_WHEELER)
        assertEquals(60, bikeRes.limitKmh)
    }

    @Test
    fun mcRoadSh1UndividedResolvesTo80Car() {
        val mcRoad = OfflineRoadRecord(
            id = 284833220L,
            highway = "primary",
            ref = "SH 1",
            name = "MC Road",
            totalLanes = 2,
            isDivided = false,
            maxSpeedKmh = null,
            points = listOf(
                9.9810 to 76.5780,
                9.9822 to 76.5780,
            ),
        )

        val roadCtx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(mcRoad),
            municipalities = emptyList(),
            latitude = 9.9816,
            longitude = 76.5780,
            bearingDegrees = 0f,
        )
        assertNotNull(roadCtx)
        assertEquals("SH 1", roadCtx?.roadRef)

        val carRes = engine.resolve(roadCtx, StateCode.KL, VehicleClass.M1_CAR)
        assertEquals(80, carRes.limitKmh)
        assertEquals(RoadCategory.SH_OTHER_OR_MDR, carRes.roadCategory)
    }

    @Test
    fun narrowResidentialLaneFarFromClassifiedHighwaysReturnsNull() {
        val distantHighway = OfflineRoadRecord(
            id = 9001L,
            highway = "trunk",
            ref = "NH 66",
            name = "NH 66",
            totalLanes = 4,
            isDivided = true,
            maxSpeedKmh = null,
            points = listOf(
                10.0250 to 76.3080,
                10.0270 to 76.3080,
            ),
        )

        // ~120 m east on a narrow residential lane -> outside 45 m trunk snap radius
        val ctx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(distantHighway),
            municipalities = emptyList(),
            latitude = 10.0261,
            longitude = 76.3091,
            bearingDegrees = 0f,
        )
        assertNull(ctx)

        val res = engine.resolve(ctx, StateCode.KL, VehicleClass.M1_CAR)
        assertNull(res.limitKmh)
        assertEquals(RoadCategory.UNKNOWN, res.roadCategory)
    }

    @Test
    fun snapRadiusDistinguishesMajor45mVsMinor28mAndBearingPreference() {
        val secondaryRoad = OfflineRoadRecord(
            id = 5001L,
            highway = "secondary",
            ref = null,
            name = "Collector Road",
            totalLanes = 2,
            isDivided = false,
            maxSpeedKmh = null,
            points = listOf(
                10.0000 to 76.3000,
                10.0020 to 76.3000,
            ),
        )

        // ~35 m east -> beyond 28 m secondary snap radius -> returns null
        assertNull(
            OfflineSqliteRoadRepository.matchRecordsLocally(
                roads = listOf(secondaryRoad),
                municipalities = emptyList(),
                latitude = 10.0010,
                longitude = 76.30032,
                bearingDegrees = 0f,
            ),
        )

        // Now add a trunk road running East-West right at the junction
        val trunkCrossRoad = OfflineRoadRecord(
            id = 5002L,
            highway = "trunk",
            ref = "NH 66",
            name = "NH 66",
            totalLanes = 4,
            isDivided = true,
            maxSpeedKmh = null,
            points = listOf(
                10.0010 to 76.2990,
                10.0010 to 76.3010,
            ),
        )
        val secondaryNorthSouth = secondaryRoad

        // Moving North (bearing 0 deg) -> aligned within 45 deg of secondaryNorthSouth
        val northCtx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(trunkCrossRoad, secondaryNorthSouth),
            municipalities = emptyList(),
            latitude = 10.0010,
            longitude = 76.3000,
            bearingDegrees = 5f,
        )
        assertEquals("Collector Road", northCtx?.roadName)

        // Moving East (bearing 90 deg) -> aligned within 45 deg of trunkCrossRoad
        val eastCtx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(trunkCrossRoad, secondaryNorthSouth),
            municipalities = emptyList(),
            latitude = 10.0010,
            longitude = 76.3000,
            bearingDegrees = 88f,
        )
        assertEquals("NH 66", eastCtx?.roadRef)
    }

    @Test
    fun municipalityPointInPolygonSetsCityLimitAndBoundsCheckCoversKeralaOnly() {
        val muni = OfflineMuniRecord(
            id = 7001L,
            name = "Thrissur",
            adminLevel = 8,
            rings = listOf(
                listOf(
                    10.5000 to 76.1900,
                    10.5000 to 76.2400,
                    10.5500 to 76.2400,
                    10.5500 to 76.1900,
                ),
            ),
        )
        val mdr = OfflineRoadRecord(
            id = 7002L,
            highway = "secondary",
            ref = null,
            name = "MG Road",
            totalLanes = 2,
            isDivided = false,
            maxSpeedKmh = null,
            points = listOf(
                10.5200 to 76.2100,
                10.5250 to 76.2100,
            ),
        )

        val ctx = OfflineSqliteRoadRepository.matchRecordsLocally(
            roads = listOf(mdr),
            municipalities = listOf(muni),
            latitude = 10.5230,
            longitude = 76.2100,
            bearingDegrees = 0f,
        )
        assertTrue(ctx?.isMunicipalLimit == true)
        assertEquals("Thrissur", ctx?.cityName)
        assertEquals(50, engine.resolve(ctx, StateCode.KL, VehicleClass.M1_CAR).limitKmh)

        assertTrue(OfflineSqliteRoadRepository.isInsideKeralaBounds(10.0261, 76.3083))
        assertFalse(OfflineSqliteRoadRepository.isInsideKeralaBounds(13.0827, 80.2707)) // Chennai
    }

    @Test
    fun bundledKeralaRoadsDatabaseExistsAndHasValidSqliteHeader() {
        val candidates = listOf(
            File("src/main/assets/kerala_roads.db"),
            File("app/src/main/assets/kerala_roads.db"),
        )
        val dbFile = candidates.firstOrNull { it.exists() }
            ?: error("Missing kerala_roads.db asset at src/main/assets/kerala_roads.db")
        assertTrue("kerala_roads.db should be populated", dbFile.length() > 100_000L)
        val header = dbFile.inputStream().use { input ->
            val buf = ByteArray(16)
            val read = input.read(buf)
            String(buf, 0, read.coerceAtLeast(0), Charsets.US_ASCII)
        }
        assertTrue("Expected SQLite header", header.startsWith("SQLite format 3"))
    }
}

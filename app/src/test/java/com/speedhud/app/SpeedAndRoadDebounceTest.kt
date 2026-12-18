package com.speedhud.app

import com.speedhud.app.data.RulesRepository
import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.data.model.VehicleClass
import com.speedhud.app.domain.LiveSpeedProcessor
import com.speedhud.app.domain.RoadChangeDebouncer
import com.speedhud.app.domain.SpeedFixSample
import com.speedhud.app.domain.SpeedLimitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class SpeedAndRoadDebounceTest {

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
    fun fallbackSpeedComputesFromDistanceAndDeltaTimeAndClampsExtremes() {
        val processor = LiveSpeedProcessor()

        // First fix without Doppler speed establishes baseline -> 0 km/h
        val fix1 = SpeedFixSample(
            latitude = 10.000000,
            longitude = 76.300000,
            timeMs = 1_000L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 18f,
        )
        val eval1 = processor.process(fix1)
        assertTrue(eval1.acceptedForSpeed)
        assertTrue(eval1.acceptedForRoadMatching)
        assertEquals(0, eval1.speedKmh)

        // 20 meters in 2 seconds without Doppler speed -> 36 km/h
        val fix2 = SpeedFixSample(
            latitude = 10.000180,
            longitude = 76.300000,
            timeMs = 3_000L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 20f,
        )
        val eval2 = processor.process(fix2, distanceFromPreviousMeters = 20.0)
        assertTrue(eval2.acceptedForSpeed)
        assertEquals(36, eval2.speedKmh)

        // < 2 km/h clamps cleanly to 0
        val fix3 = SpeedFixSample(
            latitude = 10.000182,
            longitude = 76.300000,
            timeMs = 5_000L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 15f,
        )
        val eval3 = processor.process(fix3, distanceFromPreviousMeters = 0.5)
        assertTrue(eval3.acceptedForSpeed)
        assertEquals(0, eval3.speedKmh)

        // Doppler speed when available (> 0) takes precedence
        val fix4 = SpeedFixSample(
            latitude = 10.000300,
            longitude = 76.300000,
            timeMs = 6_000L,
            hasSpeed = true,
            speedMps = 15f, // 54 km/h
            hasAccuracy = true,
            accuracyMeters = 12f,
        )
        val eval4 = processor.process(fix4, distanceFromPreviousMeters = 2.0)
        assertTrue(eval4.acceptedForSpeed)
        assertEquals(54, eval4.speedKmh)

        // Impossible > 200 km/h teleport spike is ignored without corrupting currentSpeedKmh
        val spike = SpeedFixSample(
            latitude = 10.010000,
            longitude = 76.300000,
            timeMs = 7_000L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 20f,
        )
        val spikeEval = processor.process(spike, distanceFromPreviousMeters = 300.0) // 1080 km/h
        assertFalse(spikeEval.acceptedForSpeed)
        assertTrue(spikeEval.isTeleportSpike)
        assertEquals(54, spikeEval.speedKmh)
    }

    @Test
    fun mediumAccuracyUpdatesLiveSpeedWhileRoadMatchingIgnoresAbove45m() {
        val processor = LiveSpeedProcessor()

        // 60 m accuracy: updates live speed, skips road matching
        val fix60m = SpeedFixSample(
            latitude = 10.0200,
            longitude = 76.3100,
            timeMs = 10_000L,
            hasSpeed = true,
            speedMps = 20f, // 72 km/h
            hasAccuracy = true,
            accuracyMeters = 60f,
        )
        val eval60 = processor.process(fix60m)
        assertTrue(eval60.acceptedForSpeed)
        assertFalse(eval60.acceptedForRoadMatching)
        assertEquals(72, eval60.speedKmh)

        // 120 m accuracy (> 100 m): rejected completely, keeps previous speed
        val fix120m = SpeedFixSample(
            latitude = 10.0210,
            longitude = 76.3100,
            timeMs = 11_000L,
            hasSpeed = true,
            speedMps = 5f,
            hasAccuracy = true,
            accuracyMeters = 120f,
        )
        val eval120 = processor.process(fix120m)
        assertFalse(eval120.acceptedForSpeed)
        assertFalse(eval120.acceptedForRoadMatching)
        assertEquals(72, eval120.speedKmh)
    }

    @Test
    fun singleStrayRoadPingDoesNotOverwriteActiveLimitUntilTwoConsecutiveFixes() {
        val debouncer = RoadChangeDebouncer()

        val nh66 = OsmRoadContext(
            roadName = "NH 66",
            roadRef = "NH 66",
            highwayTag = "trunk",
            roadType = RoadType.NH,
            totalLanes = 4,
            isDivided = true,
        )
        val sh1 = OsmRoadContext(
            roadName = "MC Road",
            roadRef = "SH 1",
            highwayTag = "primary",
            roadType = RoadType.SH,
            totalLanes = 2,
            isDivided = false,
        )
        val schoolOnSh1 = sh1.copy(nearSchool = true)

        fun resolveLimit(road: OsmRoadContext?): Int? {
            val res = engine.resolve(road, StateCode.KL, VehicleClass.M1_CAR)
            val kept = debouncer.onRoadObserved(road, res)
            return engine.resolve(kept, StateCode.KL, VehicleClass.M1_CAR).limitKmh
        }

        // Initial lock on NH 66 -> 100
        assertEquals(100, resolveLimit(nh66))

        // 1 stray ping onto SH 1 (80) must NOT overwrite active 100
        assertEquals(100, resolveLimit(sh1))
        // Returning to NH 66 keeps 100 and clears pending switch
        assertEquals(100, resolveLimit(nh66))

        // 1 stray null road must NOT clear active 100
        assertEquals(100, resolveLimit(null))
        // 2nd consecutive null fix clears to null
        assertNull(resolveLimit(null))

        // 1 stray school-zone fix must NOT flicker from null; 2nd consecutive confirms 25
        assertNull(resolveLimit(schoolOnSh1))
        assertEquals(25, resolveLimit(schoolOnSh1))

        // Switching from 25 -> 80 requires 2 consecutive SH 1 fixes
        assertEquals(25, resolveLimit(sh1))
        assertEquals(80, resolveLimit(sh1))
    }
}

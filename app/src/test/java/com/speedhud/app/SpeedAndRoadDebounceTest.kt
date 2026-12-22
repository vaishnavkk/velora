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

        // Doppler noise <= 0.1 m/s inside bus/train falls back to monotonic displacement/time speed
        val fix4 = SpeedFixSample(
            latitude = 10.000300,
            longitude = 76.300000,
            timeMs = 7_000L,
            hasSpeed = true,
            speedMps = 0.05f, // <= 0.1 m/s ignored in favor of displacement
            hasAccuracy = true,
            accuracyMeters = 55f,
            elapsedRealtimeNanos = 7_000_000_000L,
        )
        val eval4 = processor.process(fix4, distanceFromPreviousMeters = 30.0) // 30m / 2s = 54 km/h
        assertTrue(eval4.acceptedForSpeed)
        assertFalse(eval4.acceptedForRoadMatching)
        assertEquals(54, eval4.speedKmh)

        // Sub-250ms burst fix must NOT overwrite previousFix anchor or wipe speed to 0
        val burstFix = SpeedFixSample(
            latitude = 10.000310,
            longitude = 76.300000,
            timeMs = 7_100L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 60f,
            elapsedRealtimeNanos = 7_100_000_000L,
        )
        val burstEval = processor.process(burstFix, distanceFromPreviousMeters = 1.0)
        assertTrue(burstEval.acceptedForSpeed)
        assertEquals(54, burstEval.speedKmh)

        // Next fix 1.0s after fix4 computes cleanly from fix4 anchor even when timeMs is stale
        val postBurst = SpeedFixSample(
            latitude = 10.000435,
            longitude = 76.300000,
            timeMs = 6_000L, // wall-clock went backward; elapsedRealtimeNanos is monotonic
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 60f,
            elapsedRealtimeNanos = 8_000_000_000L,
        )
        val postBurstEval = processor.process(postBurst, distanceFromPreviousMeters = 15.0) // 15m / 1s = 54 km/h
        assertTrue(postBurstEval.acceptedForSpeed)
        assertEquals(54, postBurstEval.speedKmh)

        // Doppler speed when available (> 0.1 m/s) takes precedence
        val fix5 = SpeedFixSample(
            latitude = 10.000450,
            longitude = 76.300000,
            timeMs = 9_000L,
            hasSpeed = true,
            speedMps = 18f, // 65 km/h
            hasAccuracy = true,
            accuracyMeters = 12f,
            elapsedRealtimeNanos = 9_000_000_000L,
        )
        val eval5 = processor.process(fix5, distanceFromPreviousMeters = 2.0)
        assertTrue(eval5.acceptedForSpeed)
        assertTrue(eval5.acceptedForRoadMatching)
        assertEquals(65, eval5.speedKmh)

        // Impossible > 200 km/h teleport spike is ignored without corrupting currentSpeedKmh
        val spike = SpeedFixSample(
            latitude = 10.010000,
            longitude = 76.300000,
            timeMs = 10_000L,
            hasSpeed = false,
            speedMps = 0f,
            hasAccuracy = true,
            accuracyMeters = 20f,
            elapsedRealtimeNanos = 10_000_000_000L,
        )
        val spikeEval = processor.process(spike, distanceFromPreviousMeters = 300.0) // 1080 km/h
        assertFalse(spikeEval.acceptedForSpeed)
        assertTrue(spikeEval.isTeleportSpike)
        assertEquals(65, spikeEval.speedKmh)
    }

    @Test
    fun mediumAccuracyUpdatesLiveSpeedWhileRoadMatchingIgnoresAbove50m() {
        val processor = LiveSpeedProcessor()

        // 60 m accuracy: updates live speed (<= 150 m), skips road matching (> 50 m)
        val fix60m = SpeedFixSample(
            latitude = 10.0200,
            longitude = 76.3100,
            timeMs = 10_000L,
            hasSpeed = true,
            speedMps = 20f, // 72 km/h
            hasAccuracy = true,
            accuracyMeters = 60f,
            elapsedRealtimeNanos = 10_000_000_000L,
        )
        val eval60 = processor.process(fix60m)
        assertTrue(eval60.acceptedForSpeed)
        assertFalse(eval60.acceptedForRoadMatching)
        assertEquals(72, eval60.speedKmh)

        // 120 m accuracy inside bus/train (<= 150 m): STILL updates live speed, skips road matching
        val fix120m = SpeedFixSample(
            latitude = 10.0205,
            longitude = 76.3100,
            timeMs = 11_000L,
            hasSpeed = true,
            speedMps = 12f, // 43 km/h
            hasAccuracy = true,
            accuracyMeters = 120f,
            elapsedRealtimeNanos = 11_000_000_000L,
        )
        val eval120 = processor.process(fix120m)
        assertTrue(eval120.acceptedForSpeed)
        assertFalse(eval120.acceptedForRoadMatching)
        assertEquals(43, eval120.speedKmh)

        // 170 m accuracy (> 150 m): rejected completely, keeps previous speed
        val fix170m = SpeedFixSample(
            latitude = 10.0210,
            longitude = 76.3100,
            timeMs = 12_000L,
            hasSpeed = true,
            speedMps = 5f,
            hasAccuracy = true,
            accuracyMeters = 170f,
            elapsedRealtimeNanos = 12_000_000_000L,
        )
        val eval170 = processor.process(fix170m)
        assertFalse(eval170.acceptedForSpeed)
        assertFalse(eval170.acceptedForRoadMatching)
        assertEquals(43, eval170.speedKmh)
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

        fun resolveDebounced(road: OsmRoadContext?) = run {
            val res = engine.resolve(road, StateCode.KL, VehicleClass.M1_CAR)
            val kept = debouncer.onRoadObserved(road, res)
            engine.resolve(kept, StateCode.KL, VehicleClass.M1_CAR)
        }

        // Initial lock on NH 66 -> 100
        assertEquals(100, resolveDebounced(nh66).limitKmh)

        // 1 stray ping onto SH 1 (80) must NOT overwrite active 100
        assertEquals(100, resolveDebounced(sh1).limitKmh)
        // Returning to NH 66 keeps 100 and clears pending switch
        assertEquals(100, resolveDebounced(nh66).limitKmh)

        // 1 stray null road must NOT clear active 100
        assertEquals(100, resolveDebounced(null).limitKmh)
        // 2nd consecutive null fix clears to null
        assertNull(resolveDebounced(null).limitKmh)

        // 1 stray SH 1 fix must NOT overwrite null; 2nd consecutive confirms 80 with school banner
        assertNull(resolveDebounced(schoolOnSh1).limitKmh)
        val shSchoolRes = resolveDebounced(schoolOnSh1)
        assertEquals(80, shSchoolRes.limitKmh)
        assertEquals("School Zone · Slow to 25", shSchoolRes.activeZoneAlert)

        // Exiting school zone clears banner immediately while retaining SH 1 limit 80
        val shClearedRes = resolveDebounced(sh1)
        assertEquals(80, shClearedRes.limitKmh)
        assertNull(shClearedRes.activeZoneAlert)
    }
}

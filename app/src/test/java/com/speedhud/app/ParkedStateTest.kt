package com.speedhud.app

import com.speedhud.app.domain.ParkedStateTracker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkedStateTest {

    @Test
    fun trafficSignalUnderThreeMinutesDoesNotMarkParked() {
        val tracker = ParkedStateTracker()
        val startMs = 1_000_000L

        assertFalse(tracker.update(speedKmh = 0, latitude = 10.0247, longitude = 76.3079, nowMs = startMs))
        assertNotNull(tracker.stationarySinceMs)
        assertFalse(tracker.isParked)

        // 2 minutes later still stopped at signal
        tracker.update(speedKmh = 2, latitude = 10.0247, longitude = 76.3079, nowMs = startMs + 120_000L)
        assertFalse(tracker.isParked)

        // Crawling at 5 km/h in bus traffic resets the stationary timer
        tracker.update(speedKmh = 5, latitude = 10.0247, longitude = 76.3079, nowMs = startMs + 150_000L)
        assertNull(tracker.stationarySinceMs)
        assertFalse(tracker.isParked)
    }

    @Test
    fun stationaryThreeMinutesOrMoreTriggersParkedAndSpeed8Resumes() {
        val tracker = ParkedStateTracker()
        val startMs = 1_000_000L

        tracker.update(speedKmh = 1, latitude = 10.0247, longitude = 76.3079, nowMs = startMs)
        assertFalse(tracker.isParked)

        // Exactly 3 minutes (180,000 ms) at < 3 km/h
        tracker.update(speedKmh = 0, latitude = 10.0247, longitude = 76.3079, nowMs = startMs + 180_000L)
        assertTrue(tracker.isParked)

        // Small jitter at 5 km/h without moving 40m keeps parked
        val resumedAt5 = tracker.update(speedKmh = 5, latitude = 10.0247, longitude = 76.3079, nowMs = startMs + 185_000L)
        assertFalse(resumedAt5)
        assertTrue(tracker.isParked)

        // Moving at >= 8 km/h clears parked
        val resumedAt8 = tracker.update(speedKmh = 8, latitude = 10.0247, longitude = 76.3079, nowMs = startMs + 187_000L)
        assertTrue(resumedAt8)
        assertFalse(tracker.isParked)
        assertNull(tracker.stationarySinceMs)
    }

    @Test
    fun movingFortyMetersFromAnchorClearsParked() {
        val tracker = ParkedStateTracker()
        val startMs = 5_000_000L

        tracker.update(speedKmh = 0, latitude = 10.0000, longitude = 76.3000, nowMs = startMs)
        tracker.update(speedKmh = 0, latitude = 10.0000, longitude = 76.3000, nowMs = startMs + 185_000L)
        assertTrue(tracker.isParked)

        // ~55 meters north (0.0005 deg lat) at slow crawl 4 km/h -> clears parked
        val resumed = tracker.update(speedKmh = 4, latitude = 10.0005, longitude = 76.3000, nowMs = startMs + 190_000L)
        assertTrue(resumed)
        assertFalse(tracker.isParked)
    }
}

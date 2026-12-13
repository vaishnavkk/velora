package com.speedhud.app

import com.speedhud.app.data.OverspeedEpisodeTracker
import com.speedhud.app.data.OverspeedLogRepository
import com.speedhud.app.data.model.OverspeedEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OverspeedLogTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun eventsOlderThanThreeDaysArePrunedOnLoadAndSave() {
        val logFile = tempFolder.newFile("overspeed_log.json")
        val repo = OverspeedLogRepository(logFile)

        val nowMs = 1_750_000_000_000L
        val seventyThreeHoursAgo = nowMs - (73L * 60L * 60L * 1000L)
        val fortyEightHoursAgo = nowMs - (48L * 60L * 60L * 1000L)
        val fiveMinutesAgo = nowMs - (5L * 60L * 1000L)

        val oldEvent = OverspeedEvent(
            id = "old-1",
            timestampEpochMs = seventyThreeHoursAgo,
            latitude = 10.02,
            longitude = 76.30,
            roadLabel = "NH 544",
            peakSpeedKmh = 95,
            limitKmh = 70,
            vehicleClass = "M1_CAR",
        )
        val recentEvent = oldEvent.copy(
            id = "recent-1",
            timestampEpochMs = fortyEightHoursAgo,
            peakSpeedKmh = 88,
        )
        val freshEvent = oldEvent.copy(
            id = "fresh-1",
            timestampEpochMs = fiveMinutesAgo,
            peakSpeedKmh = 104,
        )

        repo.recordEvent(oldEvent, nowMs = seventyThreeHoursAgo)
        repo.recordEvent(recentEvent, nowMs = fortyEightHoursAgo)
        val afterFresh = repo.recordEvent(freshEvent, nowMs = nowMs)

        assertEquals(2, afterFresh.size)
        assertEquals("fresh-1", afterFresh[0].id)
        assertEquals("recent-1", afterFresh[1].id)

        val reloaded = repo.loadEvents(nowMs = nowMs)
        assertEquals(2, reloaded.size)
        assertTrue(reloaded.none { it.id == "old-1" })
    }

    @Test
    fun consecutiveOverspeedPingsCollapseIntoSingleEpisodeWithPeakSpeed() {
        val logFile = tempFolder.newFile("overspeed_episode.json")
        val repo = OverspeedLogRepository(logFile)
        val tracker = OverspeedEpisodeTracker()
        val t0 = 1_750_000_000_000L

        // Overtake episode: 66 -> 74 -> 69 -> 55 km/h over 12 seconds
        val pings = listOf(
            0L to 66,
            3_000L to 74,
            6_000L to 69,
            9_000L to 64,
        )
        for ((offset, speed) in pings) {
            val ev = tracker.onSample(
                isOverspeeding = true,
                speedKmh = speed,
                limitKmh = 60,
                latitude = 10.0521,
                longitude = 76.3284,
                roadLabel = "NH 544",
                vehicleClass = "TWO_WHEELER",
                nowMs = t0 + offset,
            )
            if (ev != null) {
                repo.recordEvent(ev, nowMs = t0 + offset)
            }
        }
        val ended = tracker.onSample(
            isOverspeeding = false,
            speedKmh = 55,
            limitKmh = 60,
            latitude = 10.0525,
            longitude = 76.3288,
            roadLabel = "NH 544",
            vehicleClass = "TWO_WHEELER",
            nowMs = t0 + 12_000L,
        )
        if (ended != null) {
            repo.recordEvent(ended, nowMs = t0 + 12_000L)
        }

        val savedAfterOneOvertake = repo.loadEvents(nowMs = t0 + 12_000L)
        assertEquals(1, savedAfterOneOvertake.size)
        assertEquals(74, savedAfterOneOvertake.first().peakSpeedKmh)

        // New episode >= 30 s after previous episode ended -> creates 2nd record
        val secondStart = t0 + 50_000L
        val secondEv = tracker.onSample(
            isOverspeeding = true,
            speedKmh = 82,
            limitKmh = 60,
            latitude = 10.0600,
            longitude = 76.3320,
            roadLabel = "NH 544",
            vehicleClass = "TWO_WHEELER",
            nowMs = secondStart,
        )!!
        repo.recordEvent(secondEv, nowMs = secondStart)

        val finalEvents = repo.loadEvents(nowMs = secondStart)
        assertEquals(2, finalEvents.size)
        assertEquals(82, finalEvents[0].peakSpeedKmh)
        assertEquals(74, finalEvents[1].peakSpeedKmh)
    }
}

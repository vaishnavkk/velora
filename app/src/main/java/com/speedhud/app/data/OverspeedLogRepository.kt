package com.speedhud.app.data

import android.content.Context
import com.speedhud.app.data.model.OverspeedEvent
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class OverspeedLogRepository(
    private val logFile: File,
) {
    constructor(context: Context) : this(File(context.filesDir, LOG_FILE_NAME))

    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(OverspeedEvent.serializer())
    private val fileLock: Any
        get() = FILE_LOCKS.computeIfAbsent(logFile.canonicalPath) { Any() }

    fun loadEvents(nowMs: Long = System.currentTimeMillis()): List<OverspeedEvent> = synchronized(fileLock) {
        if (!logFile.exists()) return emptyList()
        var corrupted = false
        val parsed = runCatching {
            val raw = logFile.readText()
            if (raw.isBlank()) emptyList() else json.decodeFromString(listSerializer, raw)
        }.onFailure {
            corrupted = true
        }.getOrElse { emptyList() }

        val valid = pruneExpired(parsed, nowMs)
        if (corrupted || valid.size != parsed.size) {
            saveEvents(valid)
        }
        return valid
    }

    fun recordEvent(
        event: OverspeedEvent,
        nowMs: Long = System.currentTimeMillis(),
    ): List<OverspeedEvent> = synchronized(fileLock) {
        val current = loadEvents(nowMs)
            .filterNot { it.id == event.id }
        val updated = pruneExpired(current + event, nowMs)
        saveEvents(updated)
        return updated
    }

    fun clearAll() = synchronized(fileLock) {
        runCatching {
            if (logFile.exists()) {
                logFile.writeText("[]")
            }
        }
    }

    private fun pruneExpired(
        events: List<OverspeedEvent>,
        nowMs: Long,
    ): List<OverspeedEvent> {
        return events
            .filter { event -> (nowMs - event.timestampEpochMs) in 0..RETENTION_MS || event.timestampEpochMs > nowMs }
            .sortedByDescending { it.timestampEpochMs }
    }

    private fun saveEvents(events: List<OverspeedEvent>) {
        runCatching {
            logFile.parentFile?.mkdirs()
            logFile.writeText(json.encodeToString(listSerializer, events))
        }
    }

    companion object {
        const val LOG_FILE_NAME = "overspeed_log.json"
        const val RETENTION_MS = 72L * 60L * 60L * 1000L
        private val FILE_LOCKS = ConcurrentHashMap<String, Any>()
    }
}

/**
 * Collapses consecutive overspeed GPS pings into one OverspeedEvent episode with peak speed,
 * requiring at least [episodeGapMs] (30 s) of compliant driving before opening a new episode.
 */
class OverspeedEpisodeTracker(
    private val episodeGapMs: Long = DEFAULT_EPISODE_GAP_MS,
) {
    private var activeEpisode: OverspeedEvent? = null
    private var recentEndedEpisode: OverspeedEvent? = null
    private var lastOverspeedSampleMs: Long? = null

    fun onSample(
        isOverspeeding: Boolean,
        speedKmh: Int,
        limitKmh: Int?,
        latitude: Double,
        longitude: Double,
        roadLabel: String,
        vehicleClass: String,
        nowMs: Long = System.currentTimeMillis(),
    ): OverspeedEvent? {
        if (isOverspeeding && limitKmh != null) {
            val current = activeEpisode
            if (current != null) {
                val updated = if (speedKmh > current.peakSpeedKmh) {
                    current.copy(
                        timestampEpochMs = nowMs,
                        latitude = latitude,
                        longitude = longitude,
                        roadLabel = roadLabel,
                        peakSpeedKmh = speedKmh,
                        limitKmh = limitKmh,
                        vehicleClass = vehicleClass,
                    )
                } else {
                    current
                }
                activeEpisode = updated
                lastOverspeedSampleMs = nowMs
                return if (updated !== current) updated else null
            }

            val recent = recentEndedEpisode
            val lastSample = lastOverspeedSampleMs
            val canContinueRecent = recent != null &&
                lastSample != null &&
                (nowMs - lastSample) < episodeGapMs

            val started = if (canContinueRecent && recent != null) {
                if (speedKmh > recent.peakSpeedKmh) {
                    recent.copy(
                        timestampEpochMs = nowMs,
                        latitude = latitude,
                        longitude = longitude,
                        roadLabel = roadLabel,
                        peakSpeedKmh = speedKmh,
                        limitKmh = limitKmh,
                        vehicleClass = vehicleClass,
                    )
                } else {
                    recent
                }
            } else {
                OverspeedEvent(
                    id = UUID.randomUUID().toString(),
                    timestampEpochMs = nowMs,
                    latitude = latitude,
                    longitude = longitude,
                    roadLabel = roadLabel,
                    peakSpeedKmh = speedKmh,
                    limitKmh = limitKmh,
                    vehicleClass = vehicleClass,
                )
            }

            activeEpisode = started
            recentEndedEpisode = null
            lastOverspeedSampleMs = nowMs
            return started
        } else {
            val ended = activeEpisode ?: return null
            activeEpisode = null
            recentEndedEpisode = ended
            lastOverspeedSampleMs = nowMs
            return ended
        }
    }

    fun flush(): OverspeedEvent? {
        val current = activeEpisode
        activeEpisode = null
        if (current != null) {
            recentEndedEpisode = current
        }
        return current
    }

    fun reset() {
        activeEpisode = null
        recentEndedEpisode = null
        lastOverspeedSampleMs = null
    }

    companion object {
        const val DEFAULT_EPISODE_GAP_MS = 30_000L
    }
}

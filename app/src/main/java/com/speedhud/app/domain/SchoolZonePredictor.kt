package com.speedhud.app.domain

import com.speedhud.app.data.model.SchoolPoi
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class PredictorFix(
    val lat: Double,
    val lon: Double,
    val speedMps: Double,
    val bearingDeg: Double?,
    val elapsedMs: Long,
)

data class SchoolPrediction(
    val isSchoolZoneAhead: Boolean,
    val matchedSchool: SchoolPoi? = null,
    val etaSeconds: Double? = null,
    val alongTrackMeters: Double? = null,
    val crossTrackMeters: Double? = null,
    val lookaheadMeters: Double = 0.0,
)

/**
 * Deterministic Constant-Velocity + Turn-Rate (CTRV) trajectory predictor.
 * Uses the last 4 GPS fixes to project ~5.5 seconds ahead along the vehicle corridor
 * and flag offline school POIs strictly ahead on the road being driven (< 1 ms per fix).
 */
class SchoolZonePredictor {

    private val fixBuffer = ArrayDeque<PredictorFix>(MAX_BUFFER_SIZE)

    fun reset() {
        fixBuffer.clear()
    }

    fun currentLookaheadMeters(speedMps: Double): Double =
        (speedMps.coerceAtLeast(0.0) * LOOKAHEAD_TIME_SEC)
            .coerceIn(MIN_LOOKAHEAD_METERS, MAX_LOOKAHEAD_METERS)

    fun evaluate(
        fix: PredictorFix,
        nearbySchools: List<SchoolPoi>,
    ): SchoolPrediction {
        val prev = fixBuffer.lastOrNull()
        if (prev != null && (fix.elapsedMs < prev.elapsedMs || fix.elapsedMs - prev.elapsedMs > STALE_GAP_MS)) {
            fixBuffer.clear()
        }
        if (fixBuffer.size >= MAX_BUFFER_SIZE) {
            fixBuffer.removeFirst()
        }
        fixBuffer.addLast(fix)

        val smoothedSpeedMps = estimateSmoothedSpeedMps()
        val speedKmh = smoothedSpeedMps * 3.6
        if (speedKmh < MIN_SPEED_KMH || fix.speedMps * 3.6 < MIN_SPEED_KMH) {
            return SchoolPrediction(isSchoolZoneAhead = false)
        }

        val currentBearing = fix.bearingDeg ?: inferBearingFromBuffer() ?: return SchoolPrediction(isSchoolZoneAhead = false)
        val omegaDegPerSec = estimateTurnRateDegPerSec()
        val predHeading = (currentBearing + (omegaDegPerSec * TURN_HORIZON_SEC).coerceIn(-MAX_TURN_DELTA_DEG, MAX_TURN_DELTA_DEG) + 360.0) % 360.0
        val lookaheadMeters = currentLookaheadMeters(smoothedSpeedMps)

        var bestSchool: SchoolPoi? = null
        var bestAlong = Double.MAX_VALUE
        var bestCross = 0.0
        var bestEta = Double.MAX_VALUE

        for (school in nearbySchools) {
            val d = distanceMeters(fix.lat, fix.lon, school.lat, school.lon)
            if (d > lookaheadMeters + 15.0) continue

            val bearingToSchool = initialBearingDegrees(fix.lat, fix.lon, school.lat, school.lon)
            val angleDiffDeg = shortestSignedAngleDiffDeg(predHeading, bearingToSchool)
            val angleRad = Math.toRadians(angleDiffDeg)
            val alongTrack = d * cos(angleRad)
            val crossTrack = abs(d * sin(angleRad))

            if (alongTrack !in MIN_ALONG_TRACK_METERS..lookaheadMeters) continue
            if (crossTrack > MAX_CROSS_TRACK_METERS) continue

            val etaSeconds = if (smoothedSpeedMps > 0.1) alongTrack / smoothedSpeedMps else Double.MAX_VALUE
            if (etaSeconds <= LOOKAHEAD_TIME_SEC || d <= MIN_LOOKAHEAD_METERS) {
                if (alongTrack < bestAlong) {
                    bestAlong = alongTrack
                    bestCross = crossTrack
                    bestEta = etaSeconds
                    bestSchool = school
                }
            }
        }

        return if (bestSchool != null) {
            SchoolPrediction(
                isSchoolZoneAhead = true,
                matchedSchool = bestSchool,
                etaSeconds = bestEta,
                alongTrackMeters = bestAlong,
                crossTrackMeters = bestCross,
                lookaheadMeters = lookaheadMeters,
            )
        } else {
            SchoolPrediction(
                isSchoolZoneAhead = false,
                lookaheadMeters = lookaheadMeters,
            )
        }
    }

    private fun estimateSmoothedSpeedMps(): Double {
        if (fixBuffer.isEmpty()) return 0.0
        var sum = 0.0
        for (item in fixBuffer) {
            sum += item.speedMps.coerceAtLeast(0.0)
        }
        return sum / fixBuffer.size
    }

    private fun estimateTurnRateDegPerSec(): Double {
        if (fixBuffer.size < 2) return 0.0
        var rateSum = 0.0
        var rateCount = 0
        for (i in 1 until fixBuffer.size) {
            val a = fixBuffer[i - 1]
            val b = fixBuffer[i]
            val b1 = a.bearingDeg ?: continue
            val b2 = b.bearingDeg ?: continue
            val dtSec = (b.elapsedMs - a.elapsedMs) / 1000.0
            if (dtSec in 0.2..5.0) {
                rateSum += shortestSignedAngleDiffDeg(b1, b2) / dtSec
                rateCount++
            }
        }
        return if (rateCount > 0) rateSum / rateCount else 0.0
    }

    private fun inferBearingFromBuffer(): Double? {
        if (fixBuffer.size < 2) return null
        val prev = fixBuffer[fixBuffer.size - 2]
        val curr = fixBuffer.last()
        return if (distanceMeters(prev.lat, prev.lon, curr.lat, curr.lon) >= 2.0) {
            initialBearingDegrees(prev.lat, prev.lon, curr.lat, curr.lon)
        } else {
            null
        }
    }

    companion object {
        private const val MAX_BUFFER_SIZE = 4
        private const val STALE_GAP_MS = 10_000L
        private const val MIN_SPEED_KMH = 8.0
        private const val TURN_HORIZON_SEC = 2.5
        private const val MAX_TURN_DELTA_DEG = 25.0
        private const val LOOKAHEAD_TIME_SEC = 5.5
        private const val MIN_LOOKAHEAD_METERS = 55.0
        private const val MAX_LOOKAHEAD_METERS = 175.0
        private const val MIN_ALONG_TRACK_METERS = -10.0
        private const val MAX_CROSS_TRACK_METERS = 38.0

        fun shortestSignedAngleDiffDeg(fromDeg: Double, toDeg: Double): Double =
            ((toDeg - fromDeg + 540.0) % 360.0) - 180.0

        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val metersPerDegLat = 111_320.0
            val avgLatRad = Math.toRadians((lat1 + lat2) * 0.5)
            val metersPerDegLon = 111_320.0 * cos(avgLatRad)
            return hypot((lon2 - lon1) * metersPerDegLon, (lat2 - lat1) * metersPerDegLat)
        }

        fun initialBearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLon = Math.toRadians(lon2 - lon1)
            val y = sin(dLon) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
            return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        }
    }
}

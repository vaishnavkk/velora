package com.speedhud.app.domain

import com.speedhud.app.data.model.CityOverrideRules
import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.RegionPreference
import com.speedhud.app.data.model.RoadCategory
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.SpeedLimitResult
import com.speedhud.app.data.model.SpeedRulesConfig
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.data.model.VehicleClass
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class SpeedLimitEngine(
    private val rulesConfig: SpeedRulesConfig,
) {

    fun detectState(
        latitude: Double,
        longitude: Double,
        hintState: StateCode? = null,
        preference: RegionPreference = RegionPreference.AUTO,
    ): StateCode {
        return when (preference) {
            RegionPreference.KL -> StateCode.KL
            RegionPreference.TN -> StateCode.TN
            RegionPreference.AUTO -> hintState ?: inferStateFromCoordinates(latitude, longitude)
        }
    }

    fun detectCityOverride(
        latitude: Double,
        longitude: Double,
        hintCity: String? = null,
    ): String? {
        if (!hintCity.isNullOrBlank()) {
            val matched = rulesConfig.cityOverrides.keys.firstOrNull {
                hintCity.trim().contains(it, ignoreCase = true)
            }
            if (matched != null) return matched
        }
        return when {
            latitude in 12.85..13.25 && longitude in 80.05..80.35 -> "Chennai"
            latitude in 8.65..8.80 && longitude in 77.65..77.80 -> "Tirunelveli"
            else -> null
        }
    }

    fun resolve(
        road: OsmRoadContext?,
        state: StateCode,
        vehicleClass: VehicleClass,
        cityOverrideName: String? = road?.cityName,
        useToleranceBuffer: Boolean = true,
    ): SpeedLimitResult {
        if (road == null) {
            return SpeedLimitResult(
                limitKmh = null,
                alertThresholdKmh = null,
                isSpecialZone = false,
                activeZoneAlert = null,
                state = state,
                vehicleClass = vehicleClass,
                roadCategory = RoadCategory.UNKNOWN,
                roadName = "Unknown Road",
                roadRef = null,
                reason = "Road context unavailable",
                isPostedOverride = false,
                isConfirmedGeometry = false,
            )
        }

        val roadNameRaw = road.roadName?.takeIf {
            it.isNotBlank() && !it.equals("Unclassified", ignoreCase = true)
        }
        val roadLabel = roadNameRaw ?: road.roadRef ?: "Local Street"

        // Special zones (within 100 m): temporary advisory banner only — keep the road's real limit intact
        val activeZoneAlert = when {
            road.nearSchool -> "School Zone · Slow to ${rulesConfig.specialZones.schoolZoneKmh}"
            road.nearHospital -> "Hospital Zone · Slow to ${rulesConfig.specialZones.hospitalZoneKmh}"
            else -> null
        }
        val hasZoneAlert = activeZoneAlert != null

        val stateRules = rulesConfig.states[state.name]
        val vehicleLimits = stateRules?.limits?.get(vehicleClass.name)
            ?: error("Missing speed limits for ${state.name} / ${vehicleClass.name}")
        val tolerancePercent = stateRules.tolerancePercent

        // 1. cityOverrides match (use residentialKmh if highwayTag == "residential")
        val matchedCity = findCityOverride(cityOverrideName)
        if (matchedCity != null) {
            val (cityKey, override) = matchedCity
            val isRes = road.highwayTag.equals("residential", ignoreCase = true) || road.isResidential
            val cityLimit = if (isRes) override.residentialKmh else override.limitFor(vehicleClass)
            return SpeedLimitResult(
                limitKmh = cityLimit,
                alertThresholdKmh = computeAlertThreshold(cityLimit, useToleranceBuffer, tolerancePercent),
                isSpecialZone = hasZoneAlert,
                activeZoneAlert = activeZoneAlert,
                state = state,
                vehicleClass = vehicleClass,
                roadCategory = RoadCategory.CITY_LIMIT,
                roadName = roadLabel,
                roadRef = road.roadRef,
                reason = if (isRes) "$cityKey residential ($cityLimit km/h)" else "$cityKey city order ($cityLimit km/h)",
                isPostedOverride = false,
                isConfirmedGeometry = true,
            )
        }

        val (matrixCategory, confirmedGeometry) = classifyMatrix(road)
        val isDividedNhCorridor = matrixCategory == RoadCategory.NH_FOUR_LANE_DIVIDED ||
            matrixCategory == RoadCategory.NH_SIX_LANE_DIVIDED

        if (state == StateCode.KL) {
            // Do not guess limits on unclassified, residential, service, living_street, or track roads
            // unless covered by a local slow-zone OSM maxspeed (15..40 km/h).
            if (!isClassifiedRoad(road)) {
                val localSlowMax = road.postedMaxSpeedKmh?.takeIf { it in 15..40 }
                if (localSlowMax != null) {
                    val capped = minOf(localSlowMax, vehicleLimits.statewideCap)
                    return SpeedLimitResult(
                        limitKmh = capped,
                        alertThresholdKmh = computeAlertThreshold(capped, useToleranceBuffer, tolerancePercent),
                        isSpecialZone = hasZoneAlert,
                        activeZoneAlert = activeZoneAlert,
                        state = state,
                        vehicleClass = vehicleClass,
                        roadCategory = RoadCategory.OTHER_ROAD,
                        roadName = roadLabel,
                        roadRef = road.roadRef,
                        reason = "Local slow zone ($capped km/h)",
                        isPostedOverride = true,
                        isConfirmedGeometry = true,
                    )
                }
                return SpeedLimitResult(
                    limitKmh = null,
                    alertThresholdKmh = null,
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = RoadCategory.UNKNOWN,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "Limit unknown",
                    isPostedOverride = false,
                    isConfirmedGeometry = false,
                )
            }

            // KL 1. City / Municipal limit (50) — divided 4+/6+ lane NH corridors retain NH limit
            if (road.isMunicipalLimit && !isDividedNhCorridor) {
                val cityLimit = vehicleLimits.cityLimit
                return SpeedLimitResult(
                    limitKmh = cityLimit,
                    alertThresholdKmh = computeAlertThreshold(cityLimit, useToleranceBuffer, tolerancePercent),
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = RoadCategory.CITY_LIMIT,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "${state.displayName}: Municipal / City limit",
                    isPostedOverride = false,
                    isConfirmedGeometry = true,
                )
            }

            // KL 2. Explicit local hazard/slow-zone OSM maxspeed ONLY if 15..40 (never let outdated 50..110 tags override KL MVD Gazette)
            val klLocalSlowMax = road.postedMaxSpeedKmh?.takeIf { it in 15..40 }
            if (klLocalSlowMax != null) {
                val capped = minOf(klLocalSlowMax, vehicleLimits.statewideCap)
                return SpeedLimitResult(
                    limitKmh = capped,
                    alertThresholdKmh = computeAlertThreshold(capped, useToleranceBuffer, tolerancePercent),
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = matrixCategory,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "Local hazard / slow zone ($capped km/h)",
                    isPostedOverride = true,
                    isConfirmedGeometry = true,
                )
            }
        } else {
            // 1. explicitMaxSpeedKmh (if 15..120) -> minOf(explicitMaxSpeedKmh, vehicleLimits.statewideCap)
            val explicitMax = road.postedMaxSpeedKmh?.takeIf { it in 15..120 }
            if (explicitMax != null) {
                val capped = minOf(explicitMax, vehicleLimits.statewideCap)
                return SpeedLimitResult(
                    limitKmh = capped,
                    alertThresholdKmh = computeAlertThreshold(capped, useToleranceBuffer, tolerancePercent),
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = if (isClassifiedRoad(road)) matrixCategory else RoadCategory.OTHER_ROAD,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "Posted maxspeed ($capped km/h)",
                    isPostedOverride = true,
                    isConfirmedGeometry = true,
                )
            }

            // Do not guess high limits on unclassified, residential, service, living_street, or track roads
            // unless covered by a city override or explicit OSM maxspeed above.
            if (!isClassifiedRoad(road)) {
                return SpeedLimitResult(
                    limitKmh = null,
                    alertThresholdKmh = null,
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = RoadCategory.UNKNOWN,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "Limit unknown",
                    isPostedOverride = false,
                    isConfirmedGeometry = false,
                )
            }

            // 2. isMunicipalLimit == true on non-expressway city/municipal roads -> vehicleLimits.cityLimit
            if (road.isMunicipalLimit && !isDividedNhCorridor) {
                val cityLimit = vehicleLimits.cityLimit
                return SpeedLimitResult(
                    limitKmh = cityLimit,
                    alertThresholdKmh = computeAlertThreshold(cityLimit, useToleranceBuffer, tolerancePercent),
                    isSpecialZone = hasZoneAlert,
                    activeZoneAlert = activeZoneAlert,
                    state = state,
                    vehicleClass = vehicleClass,
                    roadCategory = RoadCategory.CITY_LIMIT,
                    roadName = roadLabel,
                    roadRef = road.roadRef,
                    reason = "${state.displayName}: Municipal / City limit",
                    isPostedOverride = false,
                    isConfirmedGeometry = true,
                )
            }
        }

        // 4. Classified road matrix
        val category = matrixCategory
        val matrixLimit = when (category) {
            RoadCategory.NH_SIX_LANE_DIVIDED -> vehicleLimits.nhSixLaneDivided
            RoadCategory.NH_FOUR_LANE_DIVIDED -> vehicleLimits.nhFourLaneDivided
            RoadCategory.NH_OTHER -> vehicleLimits.nhOther
            RoadCategory.SH_FOUR_LANE_DIVIDED -> vehicleLimits.shFourLaneDivided
            RoadCategory.SH_OTHER_OR_MDR -> vehicleLimits.shOtherOrMdr
            RoadCategory.OTHER_ROAD -> vehicleLimits.otherRoad
            else -> rulesConfig.specialZones.fallbackKmh
        }

        val reason = when (category) {
            RoadCategory.NH_SIX_LANE_DIVIDED -> "${state.displayName}: 6+ lane divided NH"
            RoadCategory.NH_FOUR_LANE_DIVIDED -> "${state.displayName}: 4-lane divided NH"
            RoadCategory.NH_OTHER -> "${state.displayName}: Other / undivided NH"
            RoadCategory.SH_FOUR_LANE_DIVIDED -> "${state.displayName}: 4-lane divided SH"
            RoadCategory.SH_OTHER_OR_MDR -> "${state.displayName}: Undivided SH / MDR"
            else -> "${state.displayName}: ${category.displayName}"
        }

        return SpeedLimitResult(
            limitKmh = matrixLimit,
            alertThresholdKmh = computeAlertThreshold(matrixLimit, useToleranceBuffer, tolerancePercent),
            isSpecialZone = hasZoneAlert,
            activeZoneAlert = activeZoneAlert,
            state = state,
            vehicleClass = vehicleClass,
            roadCategory = category,
            roadName = roadLabel,
            roadRef = road.roadRef,
            reason = reason,
            isPostedOverride = false,
            isConfirmedGeometry = confirmedGeometry,
        )
    }

    fun computeAlertThreshold(
        limitKmh: Int,
        useToleranceBuffer: Boolean,
        tolerancePercent: Int,
    ): Int {
        return if (useToleranceBuffer && tolerancePercent > 0) {
            floor(limitKmh * (1.0 + tolerancePercent / 100.0)).toInt()
        } else {
            limitKmh
        }
    }

    fun isOverspeeding(
        currentSpeedKmh: Int,
        alertThresholdKmh: Int?,
    ): Boolean {
        if (alertThresholdKmh == null) return false
        return currentSpeedKmh > alertThresholdKmh
    }

    private fun findCityOverride(cityName: String?): Pair<String, CityOverrideRules>? {
        if (cityName.isNullOrBlank()) return null
        val key = rulesConfig.cityOverrides.keys.firstOrNull {
            cityName.trim().contains(it, ignoreCase = true)
        } ?: return null
        return rulesConfig.cityOverrides[key]?.let { key to it }
    }

    private fun isClassifiedRoad(road: OsmRoadContext): Boolean {
        val highway = road.highwayTag?.lowercase(Locale.US)
        val refUpper = road.roadRef?.trim()?.uppercase(Locale.US).orEmpty()
        val hasHighwayRef = refUpper.startsWith("NH") || refUpper.startsWith("SH")
        if (hasHighwayRef) return true
        if (highway in LOCAL_UNKNOWN_HIGHWAY_TAGS) return false
        return highway in CLASSIFIED_HIGHWAY_TAGS ||
            road.roadType in setOf(RoadType.NH, RoadType.SH, RoadType.MDR)
    }

    /**
     * Road classification matrix:
     * - isNH: roadRef starts with NH OR highwayTag in trunk|motorway (unless ref starts with SH)
     * - isSH: roadRef starts with SH OR highwayTag == "primary"
     * - isMDR: highwayTag == "secondary"
     */
    private fun classifyMatrix(road: OsmRoadContext): Pair<RoadCategory, Boolean> {
        val refUpper = road.roadRef?.trim()?.uppercase(Locale.US).orEmpty()
        val highway = road.highwayTag?.lowercase(Locale.US)
        val lanes = road.totalLanes ?: 0
        val lanesKnown = road.totalLanes != null

        val refIsSh = refUpper.startsWith("SH")
        val refIsNh = refUpper.startsWith("NH")

        val isNH = refIsNh || (!refIsSh && (highway == "trunk" || highway == "motorway" || road.roadType == RoadType.NH))
        val isSH = !isNH && (refIsSh || highway == "primary" || road.roadType == RoadType.SH)
        val isMDR = !isNH && !isSH && (highway == "secondary" || road.roadType == RoadType.MDR)

        return when {
            isNH && road.isDivided && lanes >= 6 -> RoadCategory.NH_SIX_LANE_DIVIDED to true
            isNH && road.isDivided && lanes >= 4 -> RoadCategory.NH_FOUR_LANE_DIVIDED to true
            isNH -> RoadCategory.NH_OTHER to lanesKnown
            isSH && road.isDivided && lanes >= 4 -> RoadCategory.SH_FOUR_LANE_DIVIDED to true
            isSH || isMDR -> RoadCategory.SH_OTHER_OR_MDR to (isMDR || lanesKnown)
            else -> RoadCategory.OTHER_ROAD to true
        }
    }

    companion object {
        private val CLASSIFIED_HIGHWAY_TAGS = setOf(
            "motorway",
            "trunk",
            "primary",
            "secondary",
            "tertiary",
        )
        private val LOCAL_UNKNOWN_HIGHWAY_TAGS = setOf(
            "unclassified",
            "residential",
            "service",
            "living_street",
            "track",
        )

        fun inferStateFromCoordinates(latitude: Double, longitude: Double): StateCode {
            if (latitude > 12.80 || longitude > 77.45) {
                return StateCode.TN
            }
            val borderLon = when {
                latitude < 8.45 -> 77.15
                latitude < 9.50 -> 77.28
                latitude < 10.35 -> 77.22
                latitude < 11.05 -> 76.82
                latitude < 11.65 -> 76.48
                else -> 76.35
            }
            return if (longitude > borderLon) StateCode.TN else StateCode.KL
        }
    }
}

/**
 * Tracks prolonged stationary state so the HUD enters a dim "PARKED" mode after >= 3 minutes
 * at < 3 km/h, and resumes immediately when speed >= 8 km/h or moved >= 40 meters.
 */
class ParkedStateTracker(
    private val parkedDurationMs: Long = DEFAULT_PARKED_DURATION_MS,
    private val stationarySpeedLimitKmh: Int = STATIONARY_SPEED_KMH,
    private val resumeSpeedKmh: Int = RESUME_SPEED_KMH,
    private val resumeDistanceMeters: Double = RESUME_DISTANCE_METERS,
) {
    var stationarySinceMs: Long? = null
        private set
    var isParked: Boolean = false
        private set

    private var anchorLat: Double? = null
    private var anchorLon: Double? = null

    /**
     * Updates stationary/parked state and returns true if the update transitioned from parked -> active.
     */
    fun update(
        speedKmh: Int,
        latitude: Double,
        longitude: Double,
        nowMs: Long,
    ): Boolean {
        val wasParked = isParked
        val movedMeters = if (anchorLat != null && anchorLon != null) {
            haversineMeters(anchorLat!!, anchorLon!!, latitude, longitude)
        } else {
            0.0
        }

        if (speedKmh >= resumeSpeedKmh || movedMeters >= resumeDistanceMeters) {
            stationarySinceMs = null
            anchorLat = null
            anchorLon = null
            isParked = false
            return wasParked
        }

        if (!isParked && speedKmh >= stationarySpeedLimitKmh) {
            // Crawling at 3-7 km/h in slow bus/city traffic is movement, not parked
            stationarySinceMs = null
            anchorLat = null
            anchorLon = null
            return false
        }

        if (speedKmh < stationarySpeedLimitKmh) {
            if (stationarySinceMs == null) {
                stationarySinceMs = nowMs
                anchorLat = latitude
                anchorLon = longitude
            }
            val elapsed = nowMs - (stationarySinceMs ?: nowMs)
            if (elapsed >= parkedDurationMs) {
                isParked = true
            }
        }

        return false
    }

    fun reset() {
        stationarySinceMs = null
        anchorLat = null
        anchorLon = null
        isParked = false
    }

    companion object {
        const val DEFAULT_PARKED_DURATION_MS = 180_000L
        const val STATIONARY_SPEED_KMH = 3
        const val RESUME_SPEED_KMH = 8
        const val RESUME_DISTANCE_METERS = 40.0

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }
    }
}

data class SpeedFixSample(
    val latitude: Double,
    val longitude: Double,
    val timeMs: Long,
    val hasSpeed: Boolean,
    val speedMps: Float,
    val hasAccuracy: Boolean,
    val accuracyMeters: Float,
    val elapsedRealtimeNanos: Long = 0L,
)

data class SpeedFixEvaluation(
    val acceptedForSpeed: Boolean,
    val acceptedForRoadMatching: Boolean,
    val speedKmh: Int,
    val isTeleportSpike: Boolean,
    val rejectedReason: String? = null,
)

/**
 * Computes sanitized live speed in km/h from GPS/network fixes, falling back to monotonic
 * displacement / deltaTime when Doppler speed is unavailable or <= 0.1 m/s (buses/trains/flyovers),
 * clamping < 2 km/h to 0, and discarding impossible > 200 km/h teleport spikes.
 */
class LiveSpeedProcessor(
    private val maxSpeedAccuracyMeters: Float = MAX_SPEED_ACCURACY_METERS,
    private val maxRoadAccuracyMeters: Float = MAX_ROAD_ACCURACY_METERS,
    private val maxReasonableSpeedKmh: Int = MAX_REASONABLE_SPEED_KMH,
) {
    private var previousFix: SpeedFixSample? = null
    private var consecutiveSpikeCount: Int = 0

    var currentSpeedKmh: Int = 0
        private set

    fun process(
        fix: SpeedFixSample,
        distanceFromPreviousMeters: Double? = null,
    ): SpeedFixEvaluation {
        if (fix.hasAccuracy && fix.accuracyMeters > maxSpeedAccuracyMeters) {
            return SpeedFixEvaluation(
                acceptedForSpeed = false,
                acceptedForRoadMatching = false,
                speedKmh = currentSpeedKmh,
                isTeleportSpike = false,
                rejectedReason = "accuracy_${fix.accuracyMeters.roundToInt()}m_gt_${maxSpeedAccuracyMeters.toInt()}m",
            )
        }

        val canMatchRoad = !fix.hasAccuracy || fix.accuracyMeters <= maxRoadAccuracyMeters
        val prev = previousFix

        val usedDoppler = fix.hasSpeed && fix.speedMps > MIN_DOPPLER_SPEED_MPS
        var burstDeferred = false
        val rawCandidateKmh: Int? = if (usedDoppler) {
            (fix.speedMps * 3.6f).roundToInt()
        } else if (prev != null) {
            val deltaSec = (effectiveElapsedNanos(fix) - effectiveElapsedNanos(prev)) / 1_000_000_000.0
            when {
                deltaSec in 0.0..<MIN_FALLBACK_DELTA_SEC -> {
                    // Keep prev anchored across sub-250ms burst fixes so displacement accumulates cleanly
                    burstDeferred = true
                    null
                }
                deltaSec in MIN_FALLBACK_DELTA_SEC..MAX_FALLBACK_DELTA_SEC -> {
                    val distMeters = distanceFromPreviousMeters
                        ?: ParkedStateTracker.haversineMeters(
                            prev.latitude,
                            prev.longitude,
                            fix.latitude,
                            fix.longitude,
                        )
                    (distMeters / deltaSec * 3.6).roundToInt()
                }
                else -> null
            }
        } else if (fix.hasSpeed && fix.speedMps <= MIN_DOPPLER_SPEED_MPS) {
            0
        } else {
            null
        }

        if (rawCandidateKmh != null && rawCandidateKmh > maxReasonableSpeedKmh) {
            consecutiveSpikeCount++
            if (consecutiveSpikeCount >= MAX_CONSECUTIVE_SPIKES) {
                // Re-anchor after repeated >200 km/h deltas so genuine relocations recover
                previousFix = fix
                consecutiveSpikeCount = 0
            }
            return SpeedFixEvaluation(
                acceptedForSpeed = false,
                acceptedForRoadMatching = false,
                speedKmh = currentSpeedKmh,
                isTeleportSpike = true,
                rejectedReason = "teleport_spike_${rawCandidateKmh}kmh",
            )
        }

        consecutiveSpikeCount = 0
        val sanitizedSpeed = when {
            rawCandidateKmh == null -> currentSpeedKmh
            rawCandidateKmh < MIN_DISPLAY_SPEED_KMH -> 0
            else -> rawCandidateKmh
        }

        if (!burstDeferred) {
            previousFix = fix
        }
        currentSpeedKmh = sanitizedSpeed

        return SpeedFixEvaluation(
            acceptedForSpeed = true,
            acceptedForRoadMatching = canMatchRoad,
            speedKmh = sanitizedSpeed,
            isTeleportSpike = false,
            rejectedReason = if (burstDeferred) "burst_deferred" else null,
        )
    }

    private fun effectiveElapsedNanos(fix: SpeedFixSample): Long {
        return if (fix.elapsedRealtimeNanos > 0L) fix.elapsedRealtimeNanos else fix.timeMs * 1_000_000L
    }

    fun reset() {
        previousFix = null
        consecutiveSpikeCount = 0
        currentSpeedKmh = 0
    }

    companion object {
        const val MAX_SPEED_ACCURACY_METERS = 150f
        const val MAX_ROAD_ACCURACY_METERS = 50f
        const val MAX_REASONABLE_SPEED_KMH = 200
        const val MIN_DISPLAY_SPEED_KMH = 2
        const val MIN_DOPPLER_SPEED_MPS = 0.1f
        const val MIN_FALLBACK_DELTA_SEC = 0.25
        const val MAX_FALLBACK_DELTA_SEC = 15.0
        private const val MAX_CONSECUTIVE_SPIKES = 3
    }
}

/**
 * Requires 2 consecutive matching road observations before switching the active road/speed limit,
 * preventing single stray GPS points from flickering the HUD.
 */
class RoadChangeDebouncer(
    private val requiredConsecutiveFixes: Int = DEFAULT_REQUIRED_FIXES,
) {
    private var hasInitialized: Boolean = false
    private var activeRoad: OsmRoadContext? = null
    private var activeKey: String? = null
    private var pendingKey: String? = null
    private var pendingCount: Int = 0

    fun onRoadObserved(
        road: OsmRoadContext?,
        resolution: SpeedLimitResult,
    ): OsmRoadContext? {
        val candidateKey = buildCandidateKey(road, resolution)
        if (!hasInitialized) {
            hasInitialized = true
            activeRoad = road
            activeKey = candidateKey
            pendingKey = null
            pendingCount = 0
            return activeRoad
        }

        if (candidateKey == activeKey) {
            activeRoad = road
            pendingKey = null
            pendingCount = 0
            return activeRoad
        }

        if (candidateKey == pendingKey) {
            pendingCount++
        } else {
            pendingKey = candidateKey
            pendingCount = 1
        }

        if (pendingCount >= requiredConsecutiveFixes) {
            activeRoad = road
            activeKey = candidateKey
            pendingKey = null
            pendingCount = 0
        }

        return activeRoad
    }

    fun reset() {
        hasInitialized = false
        activeRoad = null
        activeKey = null
        pendingKey = null
        pendingCount = 0
    }

    private fun buildCandidateKey(
        road: OsmRoadContext?,
        resolution: SpeedLimitResult,
    ): String {
        val limit = resolution.limitKmh ?: return KEY_NULL_LIMIT
        val idPart = road?.roadRef
            ?.replace(" ", "")
            ?.uppercase(Locale.US)
            ?.takeIf { it.isNotBlank() }
            ?: resolution.roadName.trim().lowercase(Locale.US)
        return "LIMIT:$limit:${resolution.roadCategory.name}:$idPart"
    }

    companion object {
        const val DEFAULT_REQUIRED_FIXES = 2
        private const val KEY_NULL_LIMIT = "NULL_LIMIT"
    }
}

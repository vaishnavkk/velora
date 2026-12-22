package com.speedhud.app.data

import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.StateCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Abstraction for road metadata lookup at a GPS coordinate, allowing offline SQLite
 * and online Overpass repositories to share the same SpeedLimitEngine contract.
 */
interface RoadLookupRepository {
    suspend fun lookupRoad(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Float?,
    ): OsmRoadContext?
}

class OverpassLookupException(message: String) : Exception(message)

@Serializable
data class CachedPoint(
    val lat: Double,
    val lon: Double,
)

@Serializable
data class CachedRoadWay(
    val tags: Map<String, String>,
    val points: List<CachedPoint>,
)

@Serializable
data class CachedAmenityPoint(
    val lat: Double,
    val lon: Double,
    val kind: String,
)

@Serializable
data class CorridorCacheSnapshot(
    val centerLat: Double,
    val centerLon: Double,
    val timestampMs: Long,
    val ways: List<CachedRoadWay>,
    val hazards: List<CachedAmenityPoint>,
    val stateCode: StateCode? = null,
    val isMunicipalLimit: Boolean = false,
    val cityName: String? = null,
    val sourceLabel: String = OverpassRoadLookupRepository.PRIMARY_OVERPASS_URL,
)

class OverpassRoadLookupRepository(
    private val cacheFile: File? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build(),
    private val endpoints: List<String> = listOf(
        PRIMARY_OVERPASS_URL,
        FALLBACK_OVERPASS_URL,
    ),
) : RoadLookupRepository {

    private val cacheMutex = Mutex()

    @Volatile
    private var memoryCache: CorridorCacheSnapshot? = null

    @Volatile
    private var lastFailedRefreshMs: Long = 0L

    fun closeClient() {
        runCatching { client.dispatcher.executorService.shutdown() }
        runCatching { client.connectionPool.evictAll() }
    }

    override suspend fun lookupRoad(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Float?,
    ): OsmRoadContext? = withContext(Dispatchers.IO) {
        ensureCacheLoadedFromDisk()

        val currentCache = memoryCache
        val movedFromCacheCenter = currentCache?.let {
            haversineMeters(it.centerLat, it.centerLon, latitude, longitude)
        } ?: Double.MAX_VALUE

        val needsRefresh = currentCache == null || movedFromCacheCenter >= CACHE_REFRESH_DISTANCE_METERS
        val nowMs = System.currentTimeMillis()
        val canAttemptNetwork = currentCache == null || (nowMs - lastFailedRefreshMs) >= FAILED_REFRESH_COOLDOWN_MS

        var refreshFailed = false
        if (needsRefresh && canAttemptNetwork) {
            val fetched = fetchCorridorFromOverpass(latitude, longitude)
            if (fetched != null) {
                if (fetched.ways.isNotEmpty() || currentCache == null) {
                    saveCacheSnapshot(fetched)
                }
            } else {
                lastFailedRefreshMs = nowMs
                refreshFailed = true
            }
        }

        val activeSnapshot = memoryCache
        if (activeSnapshot == null) {
            if (refreshFailed) throw OverpassLookupException("Overpass lookup failed with no cache")
            return@withContext null
        }

        val distFromActiveCenter = haversineMeters(
            activeSnapshot.centerLat,
            activeSnapshot.centerLon,
            latitude,
            longitude,
        )
        if (distFromActiveCenter >= CORRIDOR_RADIUS_METERS && (refreshFailed || needsRefresh)) {
            throw OverpassLookupException("Outside cached corridor during network/cooldown window")
        }

        matchSnapshotLocally(activeSnapshot, latitude, longitude, bearingDegrees)
    }

    private suspend fun ensureCacheLoadedFromDisk() {
        if (memoryCache != null) return
        val file = cacheFile ?: return
        cacheMutex.withLock {
            if (memoryCache == null && file.exists()) {
                runCatching {
                    val raw = file.readText()
                    if (raw.isNotBlank()) {
                        memoryCache = json.decodeFromString(CorridorCacheSnapshot.serializer(), raw)
                    }
                }.onFailure {
                    memoryCache = null
                    runCatching { file.delete() }
                }
            }
        }
    }

    private suspend fun saveCacheSnapshot(snapshot: CorridorCacheSnapshot) {
        cacheMutex.withLock {
            memoryCache = snapshot
            val file = cacheFile ?: return
            runCatching {
                file.parentFile?.mkdirs()
                val encoded = json.encodeToString(CorridorCacheSnapshot.serializer(), snapshot)
                file.writeText(encoded)
            }
        }
    }

    private suspend fun fetchCorridorFromOverpass(
        latitude: Double,
        longitude: Double,
    ): CorridorCacheSnapshot? {
        val query = buildCorridorOverpassQuery(latitude, longitude)
        for (endpoint in endpoints) {
            val result = runCatching {
                val body = FormBody.Builder()
                    .add("data", query)
                    .build()
                val request = Request.Builder()
                    .url(endpoint)
                    .header("User-Agent", USER_AGENT)
                    .post(body)
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error("Overpass HTTP ${response.code} from $endpoint")
                    }
                    val payload = response.body?.string().orEmpty()
                    if (!payload.trimStart().startsWith("{")) {
                        error("Non-JSON response from $endpoint")
                    }
                    parseCorridorSnapshot(
                        jsonBody = payload,
                        centerLat = latitude,
                        centerLon = longitude,
                        sourceLabel = endpoint,
                    )
                }
            }
            if (result.isSuccess) {
                return result.getOrNull()
            } else {
                System.err.println("SpeedHudOverpass: ${result.exceptionOrNull()?.message}")
            }
        }
        return null
    }

    companion object {
        const val PRIMARY_OVERPASS_URL = "https://overpass-api.de/api/interpreter"
        const val FALLBACK_OVERPASS_URL = "https://overpass.kumi.systems/api/interpreter"
        const val USER_AGENT = "SpeedLimitHud-Android/0.1"

        const val CACHE_REFRESH_DISTANCE_METERS = 1_200.0
        const val CORRIDOR_RADIUS_METERS = 2_000
        const val MAX_ROAD_SNAP_METERS = 22.0
        const val MAX_BEARING_ALIGNMENT_DEG = 35.0
        const val MAX_HAZARD_RADIUS_METERS = 100.0
        private const val FAILED_REFRESH_COOLDOWN_MS = 15_000L

        private val REF_REGEX = Regex("""^(NH|SH)[\s-]*(\d+[A-Z]?)$""")
        private val MAXSPEED_REGEX = Regex("""^(\d{2,3})(?:\s*km/?h)?$""", RegexOption.IGNORE_CASE)
        private val MAJOR_DIVIDED_HIGHWAYS = setOf("motorway", "trunk", "primary")
        private val MUNICIPAL_KEYWORDS = listOf(
            "corporation",
            "municipality",
            "municipal",
            "town panchayat",
        )
        private val MAJOR_CITY_NAMES = listOf(
            "Chennai",
            "Tirunelveli",
            "Coimbatore",
            "Madurai",
            "Tiruchirappalli",
            "Trichy",
            "Salem",
            "Erode",
            "Tiruppur",
            "Vellore",
            "Thoothukudi",
            "Tuticorin",
            "Thanjavur",
            "Kochi",
            "Ernakulam",
            "Thiruvananthapuram",
            "Trivandrum",
            "Kozhikode",
            "Calicut",
            "Thrissur",
            "Kollam",
            "Kannur",
            "Alappuzha",
            "Kottayam",
            "Palakkad",
            "Malappuram",
        )
        private val json = Json { ignoreUnknownKeys = true }

        fun buildCorridorOverpassQuery(latitude: Double, longitude: Double): String {
            val lat = String.format(Locale.US, "%.6f", latitude)
            val lon = String.format(Locale.US, "%.6f", longitude)
            return """
                [out:json][timeout:15];
                way(around:$CORRIDOR_RADIUS_METERS,$lat,$lon)["highway"~"^(motorway|trunk|primary|secondary|tertiary)$"];
                out tags geom;
                nwr(around:$CORRIDOR_RADIUS_METERS,$lat,$lon)["amenity"~"^(school|hospital)$"];
                out center tags;
                is_in($lat,$lon)->.a;
                area.a["boundary"="administrative"]["admin_level"~"^(4|6|8)$"];
                out tags;
            """.trimIndent()
        }

        fun parseCorridorSnapshot(
            jsonBody: String,
            centerLat: Double,
            centerLon: Double,
            timestampMs: Long = System.currentTimeMillis(),
            sourceLabel: String = PRIMARY_OVERPASS_URL,
        ): CorridorCacheSnapshot? {
            val root = json.parseToJsonElement(jsonBody).jsonObject
            val elements = root["elements"]?.jsonArray ?: return null

            val ways = mutableListOf<CachedRoadWay>()
            val hazards = mutableListOf<CachedAmenityPoint>()
            var areaStateCode: StateCode? = null
            var isMunicipalLimit = false
            var areaCityName: String? = null

            for (element in elements) {
                val obj = element as? JsonObject ?: continue
                val type = obj["type"]?.jsonPrimitive?.content ?: continue
                val tagsObj = obj["tags"]?.jsonObject ?: continue
                val tags = tagsObj.mapValues { (_, v) -> v.jsonPrimitive.content }

                when {
                    type == "way" && tags.containsKey("highway") -> {
                        val geomPoints = obj["geometry"]?.jsonArray?.mapNotNull { pt ->
                            val ptObj = pt as? JsonObject ?: return@mapNotNull null
                            val lat = ptObj["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                            val lon = ptObj["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                            CachedPoint(lat, lon)
                        }.orEmpty()
                        if (geomPoints.isNotEmpty()) {
                            ways += CachedRoadWay(tags = tags, points = geomPoints)
                        }
                    }
                    type in setOf("node", "way", "relation") && tags.containsKey("amenity") -> {
                        val kind = tags["amenity"]?.lowercase(Locale.US)
                        if (kind == "school" || kind == "hospital") {
                            val lat = obj["lat"]?.jsonPrimitive?.doubleOrNull
                                ?: obj["center"]?.jsonObject?.get("lat")?.jsonPrimitive?.doubleOrNull
                            val lon = obj["lon"]?.jsonPrimitive?.doubleOrNull
                                ?: obj["center"]?.jsonObject?.get("lon")?.jsonPrimitive?.doubleOrNull
                            if (lat != null && lon != null) {
                                hazards += CachedAmenityPoint(lat = lat, lon = lon, kind = kind)
                            }
                        }
                    }
                    type == "area" && tags["boundary"] == "administrative" -> {
                        val adminLevel = tags["admin_level"]
                        when (adminLevel) {
                            "4" -> areaStateCode = parseStateFromTags(tags) ?: areaStateCode
                            "6", "8" -> {
                                val (municipal, city) = parseMunicipalAndCity(adminLevel, tags)
                                if (municipal) isMunicipalLimit = true
                                if (city != null && (adminLevel == "8" || areaCityName == null)) {
                                    areaCityName = city
                                }
                            }
                        }
                    }
                }
            }

            return CorridorCacheSnapshot(
                centerLat = centerLat,
                centerLon = centerLon,
                timestampMs = timestampMs,
                ways = ways,
                hazards = hazards,
                stateCode = areaStateCode,
                isMunicipalLimit = isMunicipalLimit,
                cityName = areaCityName,
                sourceLabel = sourceLabel,
            )
        }

        fun matchSnapshotLocally(
            snapshot: CorridorCacheSnapshot,
            queryLat: Double,
            queryLon: Double,
            bearingDegrees: Float? = null,
            maxSnapMeters: Double = MAX_ROAD_SNAP_METERS,
        ): OsmRoadContext? {
            val candidates = mutableListOf<RoadWayCandidate>()
            for (way in snapshot.ways) {
                val pts = way.points.map { it.lat to it.lon }
                val nearest = if (pts.size >= 2) {
                    nearestSegmentStats(queryLat, queryLon, pts)
                } else if (pts.size == 1) {
                    SegmentMatch(
                        distanceMeters = haversineMeters(queryLat, queryLon, pts[0].first, pts[0].second),
                        segmentBearingDeg = null,
                    )
                } else {
                    continue
                }
                if (nearest.distanceMeters <= maxSnapMeters) {
                    candidates += RoadWayCandidate(
                        tags = way.tags,
                        distanceMeters = nearest.distanceMeters,
                        segmentBearingDeg = nearest.segmentBearingDeg,
                    )
                }
            }

            if (candidates.isEmpty()) return null
            val bestRoad = selectBestRoadCandidate(candidates, bearingDegrees)

            var nearSchool = false
            var nearHospital = false
            for (hazard in snapshot.hazards) {
                if (haversineMeters(queryLat, queryLon, hazard.lat, hazard.lon) <= MAX_HAZARD_RADIUS_METERS) {
                    if (hazard.kind == "school") nearSchool = true
                    if (hazard.kind == "hospital") nearHospital = true
                }
            }

            return classifyOsmTags(
                tags = bestRoad.tags,
                nearSchool = nearSchool,
                nearHospital = nearHospital,
                areaStateCode = snapshot.stateCode,
                areaMunicipalLimit = snapshot.isMunicipalLimit,
                areaCityName = snapshot.cityName,
                sourceLabel = snapshot.sourceLabel,
            )
        }

        fun parseOverpassResponse(
            jsonBody: String,
            queryLat: Double,
            queryLon: Double,
            bearingDegrees: Float? = null,
            sourceLabel: String = PRIMARY_OVERPASS_URL,
        ): OsmRoadContext? {
            val root = json.parseToJsonElement(jsonBody).jsonObject
            val elements = root["elements"]?.jsonArray ?: return null

            var nearSchool = false
            var nearHospital = false
            var areaStateCode: StateCode? = null
            var isMunicipalLimit = false
            var areaCityName: String? = null
            val roadCandidates = mutableListOf<RoadWayCandidate>()

            for (element in elements) {
                val obj = element as? JsonObject ?: continue
                val type = obj["type"]?.jsonPrimitive?.content ?: continue
                val tagsObj = obj["tags"]?.jsonObject ?: continue
                val tags = tagsObj.mapValues { (_, v) -> v.jsonPrimitive.content }

                when {
                    type == "way" && tags.containsKey("highway") -> {
                        val geomPoints = obj["geometry"]?.jsonArray?.mapNotNull { pt ->
                            val ptObj = pt as? JsonObject ?: return@mapNotNull null
                            val lat = ptObj["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                            val lon = ptObj["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                            lat to lon
                        }.orEmpty()
                        val nearest = if (geomPoints.size >= 2) {
                            nearestSegmentStats(queryLat, queryLon, geomPoints)
                        } else {
                            SegmentMatch(distanceMeters = 28.0, segmentBearingDeg = null)
                        }
                        if (nearest.distanceMeters <= MAX_ROAD_SNAP_METERS) {
                            roadCandidates += RoadWayCandidate(
                                tags = tags,
                                distanceMeters = nearest.distanceMeters,
                                segmentBearingDeg = nearest.segmentBearingDeg,
                            )
                        }
                    }
                    type in setOf("node", "way", "relation") && tags.containsKey("amenity") -> {
                        val lat = obj["lat"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["center"]?.jsonObject?.get("lat")?.jsonPrimitive?.doubleOrNull
                        val lon = obj["lon"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["center"]?.jsonObject?.get("lon")?.jsonPrimitive?.doubleOrNull
                        val within100m = lat == null || lon == null ||
                            haversineMeters(queryLat, queryLon, lat, lon) <= MAX_HAZARD_RADIUS_METERS
                        if (within100m) {
                            when (tags["amenity"]?.lowercase(Locale.US)) {
                                "school" -> nearSchool = true
                                "hospital" -> nearHospital = true
                            }
                        }
                    }
                    type == "area" && tags["boundary"] == "administrative" -> {
                        val adminLevel = tags["admin_level"]
                        when (adminLevel) {
                            "4" -> areaStateCode = parseStateFromTags(tags) ?: areaStateCode
                            "6", "8" -> {
                                val (municipal, city) = parseMunicipalAndCity(adminLevel, tags)
                                if (municipal) isMunicipalLimit = true
                                if (city != null && (adminLevel == "8" || areaCityName == null)) {
                                    areaCityName = city
                                }
                            }
                        }
                    }
                }
            }

            if (roadCandidates.isEmpty()) return null
            val bestRoad = selectBestRoadCandidate(roadCandidates, bearingDegrees)
            return classifyOsmTags(
                tags = bestRoad.tags,
                nearSchool = nearSchool,
                nearHospital = nearHospital,
                areaStateCode = areaStateCode,
                areaMunicipalLimit = isMunicipalLimit,
                areaCityName = areaCityName,
                sourceLabel = sourceLabel,
            )
        }

        fun classifyOsmTags(
            tags: Map<String, String>,
            nearSchool: Boolean = false,
            nearHospital: Boolean = false,
            areaStateCode: StateCode? = null,
            areaMunicipalLimit: Boolean = false,
            areaCityName: String? = null,
            sourceLabel: String = "OSM Overpass",
        ): OsmRoadContext {
            val highway = tags["highway"]?.lowercase(Locale.US)
            val rawRef = tags["ref"]?.trim()?.takeIf { it.isNotEmpty() }
            val parsedRefs = parseHighwayRefs(rawRef)
            val refKinds = parsedRefs.map { it.substringBefore(' ') }.toSet()
            val network = tags["network"]?.uppercase(Locale.US).orEmpty()

            val roadType = when {
                refKinds == setOf("NH") -> RoadType.NH
                refKinds == setOf("SH") -> RoadType.SH
                "IN:NH" in network -> RoadType.NH
                "IN:SH" in network -> RoadType.SH
                highway == "motorway" || highway == "trunk" -> RoadType.NH
                highway == "primary" -> RoadType.SH
                highway == "secondary" -> RoadType.MDR
                highway != null -> RoadType.OTHER
                else -> RoadType.UNKNOWN
            }

            val wayLanes = tags["lanes"]?.trim()?.toIntOrNull()?.takeIf { it in 1..12 }
            val oneway = tags["oneway"]?.trim()?.lowercase(Locale.US) in setOf("yes", "true", "1", "-1")
            val dualCarriageway = tags["dual_carriageway"]?.trim()?.equals("yes", ignoreCase = true) == true
            val hasDividerTag = tags.containsKey("divider") &&
                tags["divider"]?.trim()?.lowercase(Locale.US) !in setOf("no", "none", "false")

            val isDivided = dualCarriageway ||
                hasDividerTag ||
                (oneway && (wayLanes ?: 0) >= 2 && highway in MAJOR_DIVIDED_HIGHWAYS)

            val totalLanes = when {
                isDivided && oneway && (wayLanes == 2 || wayLanes == 3) -> wayLanes * 2
                else -> wayLanes
            }

            val zone = tags["zone:traffic"]?.lowercase(Locale.US).orEmpty()
            val maxspeedType = (tags["maxspeed:type"] ?: tags["source:maxspeed"] ?: "").lowercase(Locale.US)
            val urbanTag = tags["urban"]?.lowercase(Locale.US)
            val isResidential = highway == "residential" || highway == "living_street"
            val isMunicipalLimit = areaMunicipalLimit ||
                "urban" in zone ||
                "urban" in maxspeedType ||
                urbanTag == "yes"

            val hazard = tags["hazard"]?.lowercase(Locale.US).orEmpty()
            val schoolZone = nearSchool || "school" in zone || "school" in hazard ||
                tags["school"]?.equals("yes", ignoreCase = true) == true
            val hospitalZone = nearHospital || "hospital" in zone || "hospital" in hazard

            val postedMaxSpeed = tags["maxspeed"]?.trim()?.let { raw ->
                MAXSPEED_REGEX.matchEntire(raw)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 10..140 }
            }

            val stateCode = areaStateCode ?: parseStateFromTags(tags)
            val cityName = areaCityName
                ?: (tags["addr:city"] ?: tags["is_in:city"])?.trim()?.takeIf { it.isNotEmpty() }

            val roadName = tags["name"]?.trim()?.takeIf { it.isNotEmpty() }
                ?: parsedRefs.firstOrNull()
                ?: rawRef
                ?: if (highway in MAJOR_CLASSIFIED_NAMING_TAGS) {
                    highway?.replace('_', ' ')?.replaceFirstChar { it.uppercaseChar() }
                } else {
                    null
                }

            return OsmRoadContext(
                roadName = roadName,
                roadRef = parsedRefs.firstOrNull() ?: rawRef,
                highwayTag = highway,
                roadType = roadType,
                totalLanes = totalLanes,
                isDivided = isDivided,
                isResidential = isResidential,
                isMunicipalLimit = isMunicipalLimit,
                nearSchool = schoolZone,
                nearHospital = hospitalZone,
                postedMaxSpeedKmh = postedMaxSpeed,
                stateCode = stateCode,
                cityName = cityName,
                sourceLabel = sourceLabel,
            )
        }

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

        private fun selectBestRoadCandidate(
            candidates: List<RoadWayCandidate>,
            bearingDegrees: Float?,
        ): RoadWayCandidate {
            if (candidates.size == 1) return candidates.first()

            fun bearingDiffFor(candidate: RoadWayCandidate): Double? {
                if (bearingDegrees == null || candidate.segmentBearingDeg == null) return null
                val oneway = candidate.tags["oneway"]?.trim()?.lowercase(Locale.US)
                return when (oneway) {
                    "yes", "true", "1" -> angularDifferenceDeg(
                        bearingDegrees.toDouble(),
                        candidate.segmentBearingDeg,
                    )
                    "-1" -> angularDifferenceDeg(
                        bearingDegrees.toDouble(),
                        (candidate.segmentBearingDeg + 180.0) % 360.0,
                    )
                    else -> minOf(
                        angularDifferenceDeg(bearingDegrees.toDouble(), candidate.segmentBearingDeg),
                        angularDifferenceDeg(
                            bearingDegrees.toDouble(),
                            (candidate.segmentBearingDeg + 180.0) % 360.0,
                        ),
                    )
                }
            }

            val scored = candidates.map { it to bearingDiffFor(it) }
            val aligned = if (bearingDegrees != null) {
                scored.filter { (_, diff) -> diff != null && diff <= MAX_BEARING_ALIGNMENT_DEG }
            } else {
                emptyList()
            }
            val pool = if (aligned.isNotEmpty()) aligned else scored

            return pool.minBy { (candidate, diffDeg) ->
                val bearingPenalty = (diffDeg ?: 0.0) * 0.65
                candidate.distanceMeters + bearingPenalty + highwayPenaltyMeters(candidate.tags["highway"])
            }.first
        }

        private fun parseStateFromTags(tags: Map<String, String>): StateCode? {
            val combined = listOfNotNull(
                tags["ISO3166-2"],
                tags["name:en"],
                tags["name"],
                tags["addr:state"],
                tags["is_in:state"],
                tags["short_name"],
            ).joinToString(" ").lowercase(Locale.US)

            return when {
                "in-tn" in combined || "tamil nadu" in combined || combined.trim() == "tn" -> StateCode.TN
                "in-kl" in combined || "kerala" in combined || combined.trim() == "kl" -> StateCode.KL
                else -> null
            }
        }

        private fun parseMunicipalAndCity(
            adminLevel: String,
            tags: Map<String, String>,
        ): Pair<Boolean, String?> {
            val rawName = (tags["name:en"] ?: tags["name"] ?: "").trim()
            val meta = listOfNotNull(
                rawName,
                tags["designation"],
                tags["local_authority"],
                tags["place"],
                tags["government"],
            ).joinToString(" ").lowercase(Locale.US)

            val matchedMajorCity = MAJOR_CITY_NAMES.firstOrNull { city ->
                rawName.contains(city, ignoreCase = true)
            }
            val hasMunicipalKeyword = MUNICIPAL_KEYWORDS.any { kw -> kw in meta }
            val isMunicipal = adminLevel == "8" || hasMunicipalKeyword || matchedMajorCity != null

            val cleanCityName = matchedMajorCity ?: rawName
                .replace(Regex("""\s+(Municipal\s+Corporation|Corporation|Municipality)$""", RegexOption.IGNORE_CASE), "")
                .trim()
                .takeIf { it.isNotEmpty() && isMunicipal }

            return isMunicipal to cleanCityName
        }

        private fun parseHighwayRefs(rawRef: String?): List<String> {
            if (rawRef.isNullOrBlank()) return emptyList()
            return rawRef.split(";")
                .mapNotNull { part ->
                    val match = REF_REGEX.matchEntire(part.trim().uppercase(Locale.US)) ?: return@mapNotNull null
                    "${match.groupValues[1]} ${match.groupValues[2]}"
                }
                .distinct()
        }

        private val MAJOR_CLASSIFIED_NAMING_TAGS = setOf(
            "motorway",
            "trunk",
            "primary",
            "secondary",
            "tertiary",
        )

        private fun highwayPenaltyMeters(highway: String?): Double = when (highway?.lowercase(Locale.US)) {
            "motorway", "trunk", "primary" -> 0.0
            "secondary", "tertiary" -> 1.5
            "unclassified", "residential", "living_street", "service", "track" -> 3.5
            else -> 8.0
        }

        private fun nearestSegmentStats(
            lat: Double,
            lon: Double,
            points: List<Pair<Double, Double>>,
        ): SegmentMatch {
            val metersPerDegLat = 111_320.0
            val metersPerDegLon = 111_320.0 * cos(Math.toRadians(lat))
            var minDist = Double.MAX_VALUE
            var bestBearing: Double? = null

            for (i in 0 until points.lastIndex) {
                val (lat1, lon1) = points[i]
                val (lat2, lon2) = points[i + 1]
                val ax = (lon1 - lon) * metersPerDegLon
                val ay = (lat1 - lat) * metersPerDegLat
                val bx = (lon2 - lon) * metersPerDegLon
                val by = (lat2 - lat) * metersPerDegLat
                val dist = pointToSegmentDistance(ax, ay, bx, by)
                if (dist < minDist) {
                    minDist = dist
                    bestBearing = initialBearingDegrees(lat1, lon1, lat2, lon2)
                }
            }
            return SegmentMatch(minDist, bestBearing)
        }

        private fun pointToSegmentDistance(ax: Double, ay: Double, bx: Double, by: Double): Double {
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            if (lenSq == 0.0) return hypot(ax, ay)
            val t = max(0.0, min(1.0, -(ax * dx + ay * dy) / lenSq))
            val projX = ax + t * dx
            val projY = ay + t * dy
            return hypot(projX, projY)
        }

        private fun initialBearingDegrees(
            lat1: Double,
            lon1: Double,
            lat2: Double,
            lon2: Double,
        ): Double {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLon = Math.toRadians(lon2 - lon1)
            val y = sin(dLon) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
            val theta = atan2(y, x)
            return (Math.toDegrees(theta) + 360.0) % 360.0
        }

        private fun angularDifferenceDeg(a: Double, b: Double): Double =
            abs((a - b + 540.0) % 360.0 - 180.0)

        private data class SegmentMatch(
            val distanceMeters: Double,
            val segmentBearingDeg: Double?,
        )

        private data class RoadWayCandidate(
            val tags: Map<String, String>,
            val distanceMeters: Double,
            val segmentBearingDeg: Double?,
        )
    }
}

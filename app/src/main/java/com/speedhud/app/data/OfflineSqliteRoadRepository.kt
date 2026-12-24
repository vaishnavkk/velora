package com.speedhud.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.speedhud.app.data.model.OsmRoadContext
import com.speedhud.app.data.model.RoadType
import com.speedhud.app.data.model.SchoolPoi
import com.speedhud.app.data.model.StateCode
import com.speedhud.app.domain.SchoolZonePredictor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class OfflineRoadRecord(
    val id: Long,
    val highway: String,
    val ref: String?,
    val name: String?,
    val totalLanes: Int?,
    val isDivided: Boolean,
    val maxSpeedKmh: Int?,
    val points: List<Pair<Double, Double>>,
)

data class OfflineMuniRecord(
    val id: Long,
    val name: String,
    val adminLevel: Int,
    val rings: List<List<Pair<Double, Double>>>,
)

/**
 * Offline SQLite road & municipality repository backed by `assets/kerala_roads.db`.
 * Uses Android's built-in SQLiteDatabase for < 5 ms zero-network lookups across Kerala,
 * and falls back to [OverpassRoadLookupRepository] outside Kerala's bounding box.
 */
class OfflineSqliteRoadRepository(
    private val context: Context,
    private val fallbackRepo: RoadLookupRepository = OverpassRoadLookupRepository(
        cacheFile = File(context.filesDir, "road_cache.json"),
    ),
) : RoadLookupRepository {

    private val dbMutex = Mutex()
    private val dbStateLock = Any()

    @Volatile
    private var database: SQLiteDatabase? = null

    @Volatile
    private var isClosed: Boolean = false

    override suspend fun lookupRoad(
        latitude: Double,
        longitude: Double,
        bearingDegrees: Float?,
    ): OsmRoadContext? = withContext(Dispatchers.IO) {
        if (!isInsideKeralaBounds(latitude, longitude)) {
            return@withContext fallbackRepo.lookupRoad(latitude, longitude, bearingDegrees)
        }

        val db = getOrOpenDatabase()
        if (db == null) {
            return@withContext try {
                fallbackRepo.lookupRoad(latitude, longitude, bearingDegrees)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }

        val sqliteResult = try {
            synchronized(dbStateLock) {
                if (isClosed || !db.isOpen) null
                else Result.success(queryLocalSqlite(db, latitude, longitude, bearingDegrees))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        if (sqliteResult != null && sqliteResult.isSuccess) {
            return@withContext sqliteResult.getOrNull()
        }

        // Corrupted or closed DB on disk: wipe and re-copy cleanly once, otherwise fall back safely
        resetCorruptedDatabaseCopy()
        val recoveredDb = getOrOpenDatabase()
        if (recoveredDb != null) {
            try {
                synchronized(dbStateLock) {
                    if (!isClosed && recoveredDb.isOpen) {
                        return@withContext queryLocalSqlite(recoveredDb, latitude, longitude, bearingDegrees)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }

        try {
            fallbackRepo.lookupRoad(latitude, longitude, bearingDegrees)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    fun findNearbySchools(
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): List<SchoolPoi> {
        if (!isInsideKeralaBounds(lat, lon) || radiusMeters <= 0.0) return emptyList()
        val db = getOpenedDatabaseSync() ?: return emptyList()
        val dLat = radiusMeters / 111_320.0
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        val dLon = radiusMeters / (111_320.0 * cosLat)
        val minLat = (lat - dLat).toString()
        val maxLat = (lat + dLat).toString()
        val minLon = (lon - dLon).toString()
        val maxLon = (lon + dLon).toString()

        return runCatching {
            synchronized(dbStateLock) {
                if (isClosed || !db.isOpen) return emptyList()
                val results = mutableListOf<SchoolPoi>()
                db.rawQuery(
                    """
                    SELECT id, name, lat, lon
                    FROM schools
                    WHERE lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?
                    """.trimIndent(),
                    arrayOf(minLat, maxLat, minLon, maxLon),
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val name = cursor.getString(1).orEmpty().ifBlank { "School Zone" }
                        val sLat = cursor.getDouble(2)
                        val sLon = cursor.getDouble(3)
                        if (SchoolZonePredictor.distanceMeters(lat, lon, sLat, sLon) <= radiusMeters) {
                            results += SchoolPoi(id = id, name = name, lat = sLat, lon = sLon)
                        }
                    }
                }
                results
            }
        }.getOrElse { emptyList() }
    }

    private fun getOpenedDatabaseSync(): SQLiteDatabase? {
        if (isClosed) return null
        database?.takeIf { it.isOpen }?.let { return it }
        return synchronized(dbStateLock) {
            if (isClosed) return@synchronized null
            database?.takeIf { it.isOpen }?.let { return@synchronized it }
            ensureAndOpenDatabaseSync()
        }
    }

    private fun ensureAndOpenDatabaseSync(): SQLiteDatabase? {
        var opened: SQLiteDatabase? = null
        runCatching {
            val dbFile = File(context.filesDir, DB_FILE_NAME)
            val versionFile = File(context.filesDir, DB_VERSION_FILE_NAME)
            val installedVersion = if (versionFile.exists()) versionFile.readText().trim() else ""

            if (!dbFile.exists() || dbFile.length() == 0L || installedVersion != DB_ASSET_VERSION) {
                val tmpFile = File(context.filesDir, "$DB_FILE_NAME.tmp")
                context.assets.open(DB_FILE_NAME).use { input ->
                    tmpFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                if (dbFile.exists()) dbFile.delete()
                tmpFile.renameTo(dbFile)
                versionFile.writeText(DB_ASSET_VERSION)
            }

            opened = SQLiteDatabase.openDatabase(
                dbFile.path,
                null,
                SQLiteDatabase.OPEN_READONLY,
            )
        }
        database = opened
        return opened
    }

    private fun resetCorruptedDatabaseCopy() {
        synchronized(dbStateLock) {
            runCatching { database?.close() }
            database = null
        }
        runCatching { File(context.filesDir, DB_FILE_NAME).delete() }
        runCatching { File(context.filesDir, DB_VERSION_FILE_NAME).delete() }
    }

    fun close() {
        synchronized(dbStateLock) {
            isClosed = true
            runCatching { database?.close() }
            database = null
        }
        (fallbackRepo as? OverpassRoadLookupRepository)?.closeClient()
    }

    private suspend fun getOrOpenDatabase(): SQLiteDatabase? {
        if (isClosed) return null
        database?.takeIf { it.isOpen }?.let { return it }
        return dbMutex.withLock {
            if (isClosed) return@withLock null
            database?.takeIf { it.isOpen }?.let { return@withLock it }
            synchronized(dbStateLock) {
                if (isClosed) null else ensureAndOpenDatabaseSync()
            }
        }
    }

    private fun queryLocalSqlite(
        db: SQLiteDatabase,
        latitude: Double,
        longitude: Double,
        bearingDegrees: Float?,
    ): OsmRoadContext? {
        val minLat = (latitude - BBOX_MARGIN_DEG).toString()
        val maxLat = (latitude + BBOX_MARGIN_DEG).toString()
        val minLon = (longitude - BBOX_MARGIN_DEG).toString()
        val maxLon = (longitude + BBOX_MARGIN_DEG).toString()

        val roads = mutableListOf<OfflineRoadRecord>()
        db.rawQuery(
            """
            SELECT id, highway, ref, name, lanes, is_divided, maxspeed, coords_json
            FROM roads
            WHERE min_lat <= ? AND max_lat >= ? AND min_lon <= ? AND max_lon >= ?
            """.trimIndent(),
            arrayOf(maxLat, minLat, maxLon, minLon),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val highway = cursor.getString(1).orEmpty()
                val ref = if (cursor.isNull(2)) null else cursor.getString(2)
                val name = if (cursor.isNull(3)) null else cursor.getString(3)
                val lanes = if (cursor.isNull(4)) null else cursor.getInt(4)
                val isDivided = !cursor.isNull(5) && cursor.getInt(5) != 0
                val maxSpeed = if (cursor.isNull(6)) null else cursor.getInt(6)
                val coordsJson = cursor.getString(7).orEmpty()
                val points = parseCoordsJson(coordsJson)
                if (points.size >= 2) {
                    roads += OfflineRoadRecord(
                        id = id,
                        highway = highway,
                        ref = ref,
                        name = name,
                        totalLanes = lanes,
                        isDivided = isDivided,
                        maxSpeedKmh = maxSpeed,
                        points = points,
                    )
                }
            }
        }

        if (roads.isEmpty()) return null

        val latStr = latitude.toString()
        val lonStr = longitude.toString()
        val municipalities = mutableListOf<OfflineMuniRecord>()
        db.rawQuery(
            """
            SELECT id, name, admin_level, polygon_json
            FROM municipalities
            WHERE min_lat <= ? AND max_lat >= ? AND min_lon <= ? AND max_lon >= ?
            """.trimIndent(),
            arrayOf(latStr, latStr, lonStr, lonStr),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1).orEmpty()
                val level = cursor.getInt(2)
                val polyJson = cursor.getString(3).orEmpty()
                val rings = parsePolygonsJson(polyJson)
                if (rings.isNotEmpty() && name.isNotBlank()) {
                    municipalities += OfflineMuniRecord(
                        id = id,
                        name = name,
                        adminLevel = level,
                        rings = rings,
                    )
                }
            }
        }

        return matchRecordsLocally(
            roads = roads,
            municipalities = municipalities,
            latitude = latitude,
            longitude = longitude,
            bearingDegrees = bearingDegrees,
        )
    }

    companion object {
        const val DB_FILE_NAME = "kerala_roads.db"
        private const val DB_VERSION_FILE_NAME = "kerala_roads.db.version"
        private const val DB_ASSET_VERSION = "v3_kl_classified_schools_1"

        private const val KL_MIN_LAT = 8.17
        private const val KL_MAX_LAT = 12.82
        private const val KL_MIN_LON = 74.84
        private const val KL_MAX_LON = 77.45

        const val BBOX_MARGIN_DEG = 0.0006
        const val MAJOR_ROAD_SNAP_METERS = 45.0
        const val MINOR_ROAD_SNAP_METERS = 28.0
        const val MAX_BEARING_ALIGNMENT_DEG = 45.0

        private val MAJOR_SNAP_HIGHWAYS = setOf("motorway", "trunk", "primary")

        fun isInsideKeralaBounds(latitude: Double, longitude: Double): Boolean {
            return latitude in KL_MIN_LAT..KL_MAX_LAT && longitude in KL_MIN_LON..KL_MAX_LON
        }

        fun parseCoordsJson(json: String): List<Pair<Double, Double>> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                val result = ArrayList<Pair<Double, Double>>(arr.length())
                for (i in 0 until arr.length()) {
                    val pt = arr.optJSONArray(i) ?: continue
                    if (pt.length() >= 2) {
                        result += pt.getDouble(0) to pt.getDouble(1)
                    }
                }
                result
            }.getOrElse { emptyList() }
        }

        fun parsePolygonsJson(json: String): List<List<Pair<Double, Double>>> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val root = JSONArray(json)
                if (root.length() == 0) return emptyList()
                val first = root.optJSONArray(0) ?: return emptyList()
                if (first.length() == 0) return emptyList()

                // Distinguish [[lat, lon], ...] vs [[[lat, lon], ...], ...]
                val isMultiRing = first.optJSONArray(0) != null
                if (isMultiRing) {
                    val rings = ArrayList<List<Pair<Double, Double>>>(root.length())
                    for (r in 0 until root.length()) {
                        val ringArr = root.optJSONArray(r) ?: continue
                        val ring = ArrayList<Pair<Double, Double>>(ringArr.length())
                        for (i in 0 until ringArr.length()) {
                            val pt = ringArr.optJSONArray(i) ?: continue
                            if (pt.length() >= 2) ring += pt.getDouble(0) to pt.getDouble(1)
                        }
                        if (ring.size >= 3) rings += ring
                    }
                    rings
                } else {
                    val ring = ArrayList<Pair<Double, Double>>(root.length())
                    for (i in 0 until root.length()) {
                        val pt = root.optJSONArray(i) ?: continue
                        if (pt.length() >= 2) ring += pt.getDouble(0) to pt.getDouble(1)
                    }
                    if (ring.size >= 3) listOf(ring) else emptyList()
                }
            }.getOrElse { emptyList() }
        }

        fun isPointInPolygon(
            lat: Double,
            lon: Double,
            ring: List<Pair<Double, Double>>,
        ): Boolean {
            if (ring.size < 3) return false
            var inside = false
            var j = ring.lastIndex
            for (i in ring.indices) {
                val (yi, xi) = ring[i]
                val (yj, xj) = ring[j]
                val denom = if (abs(yj - yi) < 1e-12) 1e-12 else (yj - yi)
                if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / denom + xi) {
                    inside = !inside
                }
                j = i
            }
            return inside
        }

        fun matchRecordsLocally(
            roads: List<OfflineRoadRecord>,
            municipalities: List<OfflineMuniRecord>,
            latitude: Double,
            longitude: Double,
            bearingDegrees: Float?,
        ): OsmRoadContext? {
            val candidates = mutableListOf<CandidateMatch>()
            for (road in roads) {
                if (road.points.size < 2) continue
                val segStats = nearestSegmentStats(latitude, longitude, road.points)
                val maxSnap = if (road.highway.lowercase(Locale.US) in MAJOR_SNAP_HIGHWAYS) {
                    MAJOR_ROAD_SNAP_METERS
                } else {
                    MINOR_ROAD_SNAP_METERS
                }
                if (segStats.distanceMeters <= maxSnap) {
                    val diffDeg = if (bearingDegrees != null && segStats.bearingDeg != null) {
                        minOf(
                            angularDifferenceDeg(bearingDegrees.toDouble(), segStats.bearingDeg),
                            angularDifferenceDeg(bearingDegrees.toDouble(), (segStats.bearingDeg + 180.0) % 360.0),
                        )
                    } else {
                        null
                    }
                    candidates += CandidateMatch(road, segStats.distanceMeters, diffDeg)
                }
            }

            if (candidates.isEmpty()) return null

            val aligned = if (bearingDegrees != null) {
                candidates.filter { it.bearingDiffDeg != null && it.bearingDiffDeg <= MAX_BEARING_ALIGNMENT_DEG }
            } else {
                emptyList()
            }
            val pool = if (aligned.isNotEmpty()) aligned else candidates
            val best = pool.minBy { c ->
                val bearingPenalty = (c.bearingDiffDeg ?: 0.0) * 0.45
                c.distanceMeters + bearingPenalty + highwayClassPenalty(c.road.highway)
            }.road

            val matchedMuni = municipalities.firstOrNull { muni ->
                muni.rings.any { ring -> isPointInPolygon(latitude, longitude, ring) }
            }

            val highway = best.highway.lowercase(Locale.US)
            val normalizedRef = best.ref?.trim()?.takeIf { it.isNotEmpty() }
            val refUpper = normalizedRef?.uppercase(Locale.US).orEmpty()
            val roadType = when {
                refUpper.startsWith("NH") -> RoadType.NH
                refUpper.startsWith("SH") -> RoadType.SH
                highway == "motorway" || highway == "trunk" -> RoadType.NH
                highway == "primary" -> RoadType.SH
                highway == "secondary" -> RoadType.MDR
                else -> RoadType.OTHER
            }

            val displayRoadName = best.name?.trim()?.takeIf { it.isNotEmpty() }
                ?: normalizedRef
                ?: highway.replaceFirstChar { it.uppercaseChar() }

            return OsmRoadContext(
                roadName = displayRoadName,
                roadRef = normalizedRef,
                highwayTag = highway,
                roadType = roadType,
                totalLanes = best.totalLanes,
                isDivided = best.isDivided,
                isResidential = false,
                isMunicipalLimit = matchedMuni != null,
                nearSchool = false,
                nearHospital = false,
                postedMaxSpeedKmh = best.maxSpeedKmh,
                stateCode = StateCode.KL,
                cityName = matchedMuni?.name,
                sourceLabel = "Offline SQLite",
            )
        }

        private fun highwayClassPenalty(highway: String): Double = when (highway.lowercase(Locale.US)) {
            "motorway", "trunk" -> 0.0
            "primary" -> 1.0
            "secondary" -> 2.5
            "tertiary" -> 4.0
            else -> 6.0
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
                val dx = bx - ax
                val dy = by - ay
                val lenSq = dx * dx + dy * dy
                val dist = if (lenSq == 0.0) {
                    hypot(ax, ay)
                } else {
                    val t = max(0.0, min(1.0, -(ax * dx + ay * dy) / lenSq))
                    hypot(ax + t * dx, ay + t * dy)
                }
                if (dist < minDist) {
                    minDist = dist
                    bestBearing = initialBearingDegrees(lat1, lon1, lat2, lon2)
                }
            }
            return SegmentMatch(minDist, bestBearing)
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
            val bearingDeg: Double?,
        )

        private data class CandidateMatch(
            val road: OfflineRoadRecord,
            val distanceMeters: Double,
            val bearingDiffDeg: Double?,
        )
    }
}

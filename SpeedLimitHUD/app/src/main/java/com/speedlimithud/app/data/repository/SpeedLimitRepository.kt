package com.speedlimithud.app.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.speedlimithud.app.data.local.CommunityReportDao
import com.speedlimithud.app.data.local.CommunityReportEntity
import com.speedlimithud.app.data.local.RoadSegmentDao
import com.speedlimithud.app.data.local.RoadSegmentEntity
import com.speedlimithud.app.data.local.VerifiedSignDao
import com.speedlimithud.app.data.local.VerifiedSignEntity
import com.speedlimithud.app.data.remote.OverpassApiClient
import com.speedlimithud.app.domain.engine.GeoMath
import com.speedlimithud.app.domain.model.DataSourceStatus
import com.speedlimithud.app.domain.model.LatLon
import com.speedlimithud.app.domain.model.RoadSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class SpeedLimitRepository(
    private val roadDao: RoadSegmentDao,
    private val verifiedSignDao: VerifiedSignDao,
    private val communityReportDao: CommunityReportDao,
    private val overpassClient: OverpassApiClient,
    private val gson: Gson = Gson()
) {
    private val lastFetchAttemptByTile = ConcurrentHashMap<String, Long>()
    private val pointsListType = object : TypeToken<List<LatLon>>() {}.type

    suspend fun getNearbyRoadsAndStatus(
        lat: Double,
        lon: Double,
        hasInternet: Boolean
    ): Pair<List<RoadSegment>, DataSourceStatus> = withContext(Dispatchers.IO) {
        val currentTile = GeoMath.tileKey(lat, lon)
        val neighboringTiles = neighboringTileKeys(lat, lon)

        var cachedEntities = roadDao.getSegmentsByTiles(neighboringTiles)
        val tileUpdatedAt = roadDao.lastUpdatedForTile(currentTile) ?: 0L
        val now = System.currentTimeMillis()
        val cacheStale = (now - tileUpdatedAt) > TILE_CACHE_TTL_MS
        val lastAttempt = lastFetchAttemptByTile[currentTile] ?: 0L
        val retryAllowed = (now - lastAttempt) > MIN_FETCH_RETRY_INTERVAL_MS

        var status = if (cachedEntities.isNotEmpty()) {
            DataSourceStatus.OFFLINE_CACHE
        } else {
            DataSourceStatus.NO_DATA
        }

        if (hasInternet && (cacheStale || cachedEntities.isEmpty()) && retryAllowed) {
            lastFetchAttemptByTile[currentTile] = now
            val bbox = GeoMath.boundingBox(LatLon(lat, lon), FETCH_RADIUS_M)
            val result = overpassClient.fetchRoadSegments(bbox[0], bbox[1], bbox[2], bbox[3])
            result.onSuccess { fetched ->
                if (fetched.isNotEmpty()) {
                    val entities = fetched.map { it.toEntity(currentTile) }
                    roadDao.upsertAll(entities)
                    cachedEntities = roadDao.getSegmentsByTiles(neighboringTiles)
                    status = DataSourceStatus.ONLINE_CACHED
                } else {
                    status = DataSourceStatus.NO_DATA
                }
            }.onFailure {
                status = if (cachedEntities.isNotEmpty()) {
                    DataSourceStatus.OFFLINE_CACHE
                } else {
                    DataSourceStatus.ERROR
                }
            }
        } else if (hasInternet && cachedEntities.isNotEmpty()) {
            status = DataSourceStatus.ONLINE_CACHED
        }

        val segments = cachedEntities.mapNotNull { it.toDomain() }
        segments to status
    }

    suspend fun getNearbyVerifiedSigns(lat: Double, lon: Double): List<VerifiedSignEntity> =
        withContext(Dispatchers.IO) {
            val bbox = GeoMath.boundingBox(LatLon(lat, lon), 150.0)
            verifiedSignDao.getInBounds(bbox[0], bbox[1], bbox[2], bbox[3])
        }

    suspend fun getCachedSegmentCount(): Int = withContext(Dispatchers.IO) {
        roadDao.countAll()
    }

    suspend fun submitCommunityReport(report: CommunityReportEntity): Long =
        withContext(Dispatchers.IO) {
            communityReportDao.insert(report)
        }

    suspend fun getRecentReports(): List<CommunityReportEntity> =
        withContext(Dispatchers.IO) {
            communityReportDao.getRecentReports()
        }

    suspend fun pruneOldCache() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - CACHE_EXPIRY_MS
        roadDao.pruneExpired(cutoff)
    }

    private fun neighboringTileKeys(lat: Double, lon: Double, step: Double = 0.01): List<String> {
        val keys = mutableListOf<String>()
        for (dLat in -1..1) {
            for (dLon in -1..1) {
                keys.add(GeoMath.tileKey(lat + dLat * step, lon + dLon * step, step))
            }
        }
        return keys
    }

    private fun RoadSegment.toEntity(fallbackTileKey: String): RoadSegmentEntity {
        val mid = points[points.size / 2]
        val tk = GeoMath.tileKey(mid.lat, mid.lon).ifBlank { fallbackTileKey }
        return RoadSegmentEntity(
            wayId = wayId,
            tileKey = tk,
            name = name,
            highwayType = highwayType,
            oneway = oneway,
            lanes = lanes,
            isDualCarriageway = isDualCarriageway,
            isUrbanArea = isUrbanArea,
            maxspeedRaw = maxspeedRaw,
            maxspeedMotorcycle = maxspeedMotorcycle,
            maxspeedMoped = maxspeedMoped,
            maxspeedForward = maxspeedForward,
            maxspeedBackward = maxspeedBackward,
            maxspeedConditional = maxspeedConditional,
            sourceMaxspeed = sourceMaxspeed,
            geometryJson = gson.toJson(points),
            updatedAtMs = updatedAtMs
        )
    }

    private fun RoadSegmentEntity.toDomain(): RoadSegment? {
        return try {
            val pts: List<LatLon> = gson.fromJson(geometryJson, pointsListType)
            RoadSegment(
                wayId = wayId,
                name = name,
                highwayType = highwayType,
                oneway = oneway,
                lanes = lanes,
                isDualCarriageway = isDualCarriageway,
                isUrbanArea = isUrbanArea,
                maxspeedRaw = maxspeedRaw,
                maxspeedMotorcycle = maxspeedMotorcycle,
                maxspeedMoped = maxspeedMoped,
                maxspeedForward = maxspeedForward,
                maxspeedBackward = maxspeedBackward,
                maxspeedConditional = maxspeedConditional,
                sourceMaxspeed = sourceMaxspeed,
                points = pts,
                updatedAtMs = updatedAtMs
            )
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val FETCH_RADIUS_M = 850.0
        private const val TILE_CACHE_TTL_MS = 24L * 60 * 60 * 1000 // 24 hours
        private const val CACHE_EXPIRY_MS = 30L * 24 * 60 * 60 * 1000 // 30 days
        private const val MIN_FETCH_RETRY_INTERVAL_MS = 25_000L
    }
}

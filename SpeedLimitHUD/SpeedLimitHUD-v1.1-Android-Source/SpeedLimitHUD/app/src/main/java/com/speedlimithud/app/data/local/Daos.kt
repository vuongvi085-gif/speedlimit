package com.speedlimithud.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface RoadSegmentDao {
    @Query("SELECT * FROM road_segments WHERE tileKey IN (:tileKeys)")
    suspend fun getSegmentsByTiles(tileKeys: List<String>): List<RoadSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(segments: List<RoadSegmentEntity>)

    @Query("SELECT COUNT(*) FROM road_segments")
    suspend fun countAll(): Int

    @Query("SELECT MAX(updatedAtMs) FROM road_segments WHERE tileKey = :tileKey")
    suspend fun lastUpdatedForTile(tileKey: String): Long?

    @Query("DELETE FROM road_segments WHERE updatedAtMs < :olderThanMs")
    suspend fun pruneExpired(olderThanMs: Long)
}

@Dao
interface VerifiedSignDao {
    @Query("""
        SELECT * FROM verified_signs
        WHERE latitude BETWEEN :south AND :north
          AND longitude BETWEEN :west AND :east
    """)
    suspend fun getInBounds(
        south: Double,
        west: Double,
        north: Double,
        east: Double
    ): List<VerifiedSignEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(signs: List<VerifiedSignEntity>)

    @Query("SELECT COUNT(*) FROM verified_signs")
    suspend fun countAll(): Int
}

@Dao
interface CommunityReportDao {
    @Insert
    suspend fun insert(report: CommunityReportEntity): Long

    @Query("SELECT * FROM community_reports ORDER BY createdAtMs DESC LIMIT 50")
    suspend fun getRecentReports(): List<CommunityReportEntity>

    @Query("SELECT COUNT(*) FROM community_reports")
    suspend fun countAll(): Int
}

package com.speedlimithud.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "road_segments",
    indices = [Index(value = ["tileKey"])]
)
data class RoadSegmentEntity(
    @PrimaryKey val wayId: Long,
    val tileKey: String,
    val name: String,
    val highwayType: String,
    val oneway: String,
    val lanes: Int?,
    val isDualCarriageway: Boolean,
    val isUrbanArea: Boolean?,
    val maxspeedRaw: String?,
    val maxspeedMotorcycle: String?,
    val maxspeedMoped: String?,
    val maxspeedForward: String?,
    val maxspeedBackward: String?,
    val maxspeedConditional: String?,
    val sourceMaxspeed: String?,
    val geometryJson: String,
    val updatedAtMs: Long
)

@Entity(tableName = "verified_signs")
data class VerifiedSignEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val province: String,
    val roadName: String,
    val roadType: String,
    val directionText: String,
    val latitude: Double,
    val longitude: Double,
    val bearingDegrees: Float, // -1f means any direction
    val radiusMeters: Double,
    val speedLimitKmh: Int,
    val vehicleType: String,   // "MOTORCYCLE", "MOPED_UNDER_50CC", "CAR", "ALL"
    val validTimeRange: String,
    val source: String,
    val confidenceScore: Int,  // 1..100
    val updatedAtMs: Long
)

@Entity(tableName = "community_reports")
data class CommunityReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val roadName: String,
    val latitude: Double,
    val longitude: Double,
    val bearingDegrees: Float,
    val speedLimitKmh: Int,
    val vehicleType: String,
    val note: String,
    val status: String = "PENDING_REVIEW", // PENDING_REVIEW, APPROVED, REJECTED
    val createdAtMs: Long
)

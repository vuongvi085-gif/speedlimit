package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.data.local.VerifiedSignEntity
import com.speedlimithud.app.domain.model.*

/**
 * Resolves the active speed limit strictly following the priority hierarchy:
 * 1. Verified physical speed sign (local DB / moderated community data)
 * 2. Structured OSM tags matching vehicle type & travel direction
 * 3. Vietnam traffic law (TT 38/2024/TT-BGTVT) if road type & urban/rural are clear
 * 4. UNKNOWN (?) — never invents or assumes a car speed for motorcycles.
 */
object SpeedLimitResolver {

    fun resolve(
        sample: GpsSample,
        match: MapMatchResult?,
        verifiedSigns: List<VerifiedSignEntity>,
        vehicleType: VehicleType
    ): ResolvedSpeedLimit {
        // Priority 1: Verified physical sign near current position & direction
        val nearbyVerified = findMatchingVerifiedSign(sample, verifiedSigns, vehicleType)
        if (nearbyVerified != null) {
            return ResolvedSpeedLimit(
                speedLimitKmh = nearbyVerified.speedLimitKmh,
                confidence = SpeedConfidence.VERIFIED_SIGN,
                sourceDescription = "Biển báo xác minh (${nearbyVerified.source})",
                matchedRoadName = nearbyVerified.roadName.ifBlank { match?.segment?.name },
                matchedWayId = match?.segment?.wayId,
                matchDistanceMeters = match?.distanceMeters,
                isForwardDirection = match?.isForwardDirection
            )
        }

        // Priority 2: Map-matched OSM structured tags
        if (match == null) {
            return ResolvedSpeedLimit.unknown("Không khớp được đoạn đường gần GPS")
        }

        val seg = match.segment
        val osmSpeed = extractOsmSpeedForVehicle(seg, vehicleType, match.isForwardDirection)
        if (osmSpeed != null) {
            return ResolvedSpeedLimit(
                speedLimitKmh = osmSpeed.first,
                confidence = SpeedConfidence.OSM_STRUCTURED,
                sourceDescription = osmSpeed.second,
                matchedRoadName = seg.name.ifBlank { seg.highwayType },
                matchedWayId = seg.wayId,
                matchDistanceMeters = match.distanceMeters,
                isForwardDirection = match.isForwardDirection
            )
        }

        // Priority 3: Statutory Vietnam speed limit (Circular 38/2024/TT-BGTVT)
        val lawResult = VietnamSpeedLawEngine.inferStatutoryLimit(seg, vehicleType)
        if (lawResult != null) {
            return ResolvedSpeedLimit(
                speedLimitKmh = lawResult.speedKmh,
                confidence = SpeedConfidence.LAW_RULE_INFERRED,
                sourceDescription = lawResult.reason,
                matchedRoadName = seg.name.ifBlank { seg.highwayType },
                matchedWayId = seg.wayId,
                matchDistanceMeters = match.distanceMeters,
                isForwardDirection = match.isForwardDirection
            )
        }

        // Priority 4: Do NOT guess!
        return ResolvedSpeedLimit(
            speedLimitKmh = null,
            confidence = SpeedConfidence.UNKNOWN,
            sourceDescription = "Đường chưa rõ giới hạn cho ${vehicleType.displayNameVi}",
            matchedRoadName = seg.name.ifBlank { seg.highwayType },
            matchedWayId = seg.wayId,
            matchDistanceMeters = match.distanceMeters,
            isForwardDirection = match.isForwardDirection
        )
    }

    private fun extractOsmSpeedForVehicle(
        seg: RoadSegment,
        vehicleType: VehicleType,
        isForward: Boolean
    ): Pair<Int, String>? {
        // 1. Vehicle-specific tag first (never assume car speed for motorcycles if explicit tag exists)
        if (vehicleType == VehicleType.MOTORCYCLE) {
            OsmMaxspeedParser.parseSpeedKmh(seg.maxspeedMotorcycle)?.let {
                return it to "OSM maxspeed:motorcycle"
            }
        }
        if (vehicleType == VehicleType.MOPED_UNDER_50CC) {
            OsmMaxspeedParser.parseSpeedKmh(seg.maxspeedMoped)?.let {
                return it to "OSM maxspeed:moped"
            }
            // Moped cap in Vietnam is 40 km/h unless lower sign exists
            val general = OsmMaxspeedParser.parseSpeedKmh(seg.maxspeedRaw)
            if (general != null && general < 40) {
                return general to "OSM maxspeed (nhỏ hơn trần 40 km/h)"
            }
            return null
        }

        // 2. Conditional time-based limit
        OsmMaxspeedParser.parseConditionalSpeedKmh(seg.maxspeedConditional)?.let {
            return it to "OSM maxspeed:conditional"
        }

        // 3. Directional speed limit
        val dirTag = if (isForward) seg.maxspeedForward else seg.maxspeedBackward
        OsmMaxspeedParser.parseSpeedKmh(dirTag)?.let {
            val label = if (isForward) "OSM maxspeed:forward" else "OSM maxspeed:backward"
            return it to label
        }

        // 4. General maxspeed (for motorcycles, only apply if NOT motorway)
        if (seg.highwayType != "motorway" && seg.highwayType != "motorway_link") {
            OsmMaxspeedParser.parseSpeedKmh(seg.maxspeedRaw)?.let {
                return it to "OSM maxspeed"
            }
        }

        return null
    }

    private fun findMatchingVerifiedSign(
        sample: GpsSample,
        signs: List<VerifiedSignEntity>,
        vehicleType: VehicleType
    ): VerifiedSignEntity? {
        val pos = LatLon(sample.latitude, sample.longitude)
        return signs.filter { sign ->
            sign.vehicleType == "ALL" || sign.vehicleType == vehicleType.name
        }.mapNotNull { sign ->
            val dist = GeoMath.haversineMeters(pos, LatLon(sign.latitude, sign.longitude))
            if (dist > sign.radiusMeters) return@mapNotNull null

            if (sample.hasBearing && sign.bearingDegrees >= 0f) {
                val angleDiff = GeoMath.angleDifference(sample.bearingDegrees.toDouble(), sign.bearingDegrees.toDouble())
                if (angleDiff > 65.0) return@mapNotNull null
            }
            sign to dist
        }.minByOrNull { it.second }?.first
    }
}

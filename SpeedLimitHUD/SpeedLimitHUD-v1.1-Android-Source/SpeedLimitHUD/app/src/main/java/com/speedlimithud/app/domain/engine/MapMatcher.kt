package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.domain.model.GpsSample
import com.speedlimithud.app.domain.model.LatLon
import com.speedlimithud.app.domain.model.RoadSegment

data class MapMatchResult(
    val segment: RoadSegment,
    val distanceMeters: Double,
    val headingDiffDegrees: Double?,
    val isForwardDirection: Boolean,
    val score: Double
)

/**
 * Matches a GPS sample onto the most probable road segment considering:
 * 1. Perpendicular distance to polyline geometry (not just nearest node).
 * 2. Heading alignment vs segment bearing (respecting one-way streets).
 * 3. Route continuity hysteresis (prevents snapping to parallel roads or opposite lanes).
 * 4. Branch/turn detection when the vehicle bearing diverges significantly.
 */
class MapMatcher {

    private var lastMatchedWayId: Long? = null
    private var lastMatchedHeadingDiff: Double? = null

    fun match(sample: GpsSample, candidates: List<RoadSegment>): MapMatchResult? {
        if (candidates.isEmpty()) return null
        val pos = LatLon(sample.latitude, sample.longitude)

        val scored = candidates.mapNotNull { seg ->
            if (seg.points.size < 2) return@mapNotNull null

            var bestDist = Double.MAX_VALUE
            var bestSegBearing = 0.0

            for (i in 0 until seg.points.size - 1) {
                val (dist, bearing) = GeoMath.pointToSegmentProjection(pos, seg.points[i], seg.points[i + 1])
                if (dist < bestDist) {
                    bestDist = dist
                    bestSegBearing = bearing
                }
            }

            if (bestDist > MAX_MATCH_DISTANCE_M) return@mapNotNull null

            // Check direction alignment
            val forwardDiff = if (sample.hasBearing) GeoMath.angleDifference(sample.bearingDegrees.toDouble(), bestSegBearing) else null
            val reverseBearing = (bestSegBearing + 180.0) % 360.0
            val backwardDiff = if (sample.hasBearing) GeoMath.angleDifference(sample.bearingDegrees.toDouble(), reverseBearing) else null

            val isForward: Boolean
            val effectiveHeadingDiff: Double?

            when (seg.oneway) {
                "yes" -> {
                    // Reject wrong-way oneway if moving clearly opposite
                    if (forwardDiff != null && forwardDiff > MAX_ONEWAY_REJECTION_DEG) {
                        return@mapNotNull null
                    }
                    isForward = true
                    effectiveHeadingDiff = forwardDiff
                }
                "-1" -> {
                    if (backwardDiff != null && backwardDiff > MAX_ONEWAY_REJECTION_DEG) {
                        return@mapNotNull null
                    }
                    isForward = false
                    effectiveHeadingDiff = backwardDiff
                }
                else -> {
                    if (forwardDiff != null && backwardDiff != null) {
                        if (forwardDiff <= backwardDiff) {
                            isForward = true
                            effectiveHeadingDiff = forwardDiff
                        } else {
                            isForward = false
                            effectiveHeadingDiff = backwardDiff
                        }
                    } else {
                        isForward = true
                        effectiveHeadingDiff = null
                    }
                }
            }

            // Lower score = better match
            var score = bestDist * DISTANCE_WEIGHT

            if (effectiveHeadingDiff != null) {
                score += effectiveHeadingDiff * HEADING_WEIGHT
                if (effectiveHeadingDiff > TURN_DIVERGENCE_DEG) {
                    score += HEAVY_TURN_PENALTY
                }
            }

            // Continuity bonus prevents jumping to parallel service roads / opposite carriageways
            if (seg.wayId == lastMatchedWayId && bestDist <= 28.0) {
                if (effectiveHeadingDiff == null || effectiveHeadingDiff <= 45.0) {
                    score -= CONTINUITY_BONUS
                }
            }

            // Slight preference against snapping to tiny service alleys when a major road is nearby
            if (seg.highwayType == "service" || seg.highwayType == "residential") {
                score += 4.0
            }

            MapMatchResult(
                segment = seg,
                distanceMeters = bestDist,
                headingDiffDegrees = effectiveHeadingDiff,
                isForwardDirection = isForward,
                score = score
            )
        }

        val best = scored.minByOrNull { it.score } ?: run {
            lastMatchedWayId = null
            lastMatchedHeadingDiff = null
            return null
        }

        lastMatchedWayId = best.segment.wayId
        lastMatchedHeadingDiff = best.headingDiffDegrees
        return best
    }

    fun reset() {
        lastMatchedWayId = null
        lastMatchedHeadingDiff = null
    }

    companion object {
        const val MAX_MATCH_DISTANCE_M = 45.0
        const val MAX_ONEWAY_REJECTION_DEG = 105.0
        const val TURN_DIVERGENCE_DEG = 60.0

        private const val DISTANCE_WEIGHT = 1.0
        private const val HEADING_WEIGHT = 0.65
        private const val HEAVY_TURN_PENALTY = 18.0
        private const val CONTINUITY_BONUS = 10.0
    }
}

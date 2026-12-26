package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.domain.model.LatLon
import kotlin.math.*

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun haversineMeters(a: LatLon, b: LatLon): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon
        return 2.0 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
    }

    /**
     * Initial bearing from point [a] to [b] in degrees [0, 360).
     */
    fun bearingDegrees(a: LatLon, b: LatLon): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    /**
     * Smallest angular difference between two headings in degrees [0, 180].
     */
    fun angleDifference(aDeg: Double, bDeg: Double): Double {
        val diff = abs(aDeg - bDeg) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }

    /**
     * Projects point [p] onto segment [a]-[b] using a local equirectangular approximation
     * (accurate to < 0.1% for segments under a few kilometers).
     * Returns pair of (distance in meters, segment bearing in degrees).
     */
    fun pointToSegmentProjection(p: LatLon, a: LatLon, b: LatLon): Pair<Double, Double> {
        val refLatRad = Math.toRadians(p.lat)
        val cosLat = cos(refLatRad)

        val ax = Math.toRadians(a.lon - p.lon) * cosLat * EARTH_RADIUS_M
        val ay = Math.toRadians(a.lat - p.lat) * EARTH_RADIUS_M
        val bx = Math.toRadians(b.lon - p.lon) * cosLat * EARTH_RADIUS_M
        val by = Math.toRadians(b.lat - p.lat) * EARTH_RADIUS_M

        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val bearing = bearingDegrees(a, b)

        if (lenSq < 1e-6) {
            return hypot(ax, ay) to bearing
        }

        val t = (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
        val projX = ax + t * dx
        val projY = ay + t * dy
        return hypot(projX, projY) to bearing
    }

    /**
     * Bounding box (south, west, north, east) centered on [center] with half-size [radiusMeters].
     */
    fun boundingBox(center: LatLon, radiusMeters: Double): DoubleArray {
        val dLat = Math.toDegrees(radiusMeters / EARTH_RADIUS_M)
        val dLon = Math.toDegrees(radiusMeters / (EARTH_RADIUS_M * max(0.01, cos(Math.toRadians(center.lat)))))
        return doubleArrayOf(
            center.lat - dLat, // south
            center.lon - dLon, // west
            center.lat + dLat, // north
            center.lon + dLon  // east
        )
    }

    /**
     * Coarse grid tile key (~1.1 km x 1.1 km) for caching OSM Overpass fetches.
     */
    fun tileKey(lat: Double, lon: Double, gridStepDeg: Double = 0.01): String {
        val rLat = floor(lat / gridStepDeg).toLong()
        val rLon = floor(lon / gridStepDeg).toLong()
        return "${rLat}_${rLon}"
    }
}

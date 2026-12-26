package com.speedlimithud.app.domain.engine

import android.location.Location
import com.speedlimithud.app.domain.model.GpsSample
import kotlin.math.abs

/**
 * Filters noisy GPS speed readings using accuracy gating, spike rejection,
 * and exponential moving average (EMA) smoothing so the HUD doesn't flicker
 * or fire false overspeed alerts.
 */
class GpsSpeedFilter {
    private var lastSmoothedSpeedKmh: Float = 0f
    private var lastSampleTimeMs: Long = 0L
    private var initialized = false

    fun process(location: Location): GpsSample {
        val now = if (location.time > 0L) location.time else System.currentTimeMillis()
        val rawKmh = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
        val accuracy = if (location.hasAccuracy()) location.accuracy else 999f

        val smoothed: Float = when {
            accuracy > MAX_ACCEPTABLE_ACCURACY_M -> {
                // Keep previous stable value when GPS fix is poor
                if (initialized) lastSmoothedSpeedKmh else 0f
            }
            rawKmh < STATIONARY_SPEED_KMH -> 0f
            !initialized -> {
                initialized = true
                rawKmh
            }
            else -> {
                val dtSec = ((now - lastSampleTimeMs) / 1000f).coerceIn(0.2f, 5f)
                val maxDeltaKmh = MAX_PLAUSIBLE_ACCEL_KMH_PER_SEC * dtSec
                val clamped = if (abs(rawKmh - lastSmoothedSpeedKmh) > maxDeltaKmh) {
                    lastSmoothedSpeedKmh + if (rawKmh > lastSmoothedSpeedKmh) maxDeltaKmh else -maxDeltaKmh
                } else {
                    rawKmh
                }
                val alpha = if (accuracy <= 10f) 0.55f else 0.35f
                alpha * clamped + (1f - alpha) * lastSmoothedSpeedKmh
            }
        }

        lastSmoothedSpeedKmh = smoothed
        lastSampleTimeMs = now

        val isMoving = smoothed >= MOVING_THRESHOLD_KMH

        return GpsSample(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = accuracy,
            rawSpeedKmh = rawKmh,
            smoothedSpeedKmh = smoothed,
            bearingDegrees = if (location.hasBearing()) location.bearing else 0f,
            hasBearing = location.hasBearing() && isMoving,
            timestampMs = now,
            isMoving = isMoving
        )
    }

    fun reset() {
        lastSmoothedSpeedKmh = 0f
        lastSampleTimeMs = 0L
        initialized = false
    }

    companion object {
        const val MAX_ACCEPTABLE_ACCURACY_M = 30f
        const val STATIONARY_SPEED_KMH = 1.8f
        const val MOVING_THRESHOLD_KMH = 3.0f
        const val MAX_PLAUSIBLE_ACCEL_KMH_PER_SEC = 18f
    }
}

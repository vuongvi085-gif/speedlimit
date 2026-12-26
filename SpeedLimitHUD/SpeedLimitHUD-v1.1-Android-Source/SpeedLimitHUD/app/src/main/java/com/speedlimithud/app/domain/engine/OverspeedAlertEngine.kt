package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.domain.model.HudConfig
import com.speedlimithud.app.domain.model.SpeedAlertState

data class AlertEvaluation(
    val state: SpeedAlertState,
    val shouldTriggerSoundOrVibrate: Boolean
)

/**
 * Computes color-coded HUD alert state with hysteresis/debounce
 * to prevent repeated alerts caused by GPS speed jitter.
 */
class OverspeedAlertEngine {

    private var overspeedStartMs: Long = 0L
    private var lastAlertTriggeredMs: Long = 0L

    fun evaluate(
        currentSpeedKmh: Int,
        speedLimitKmh: Int?,
        config: HudConfig,
        nowMs: Long = System.currentTimeMillis()
    ): AlertEvaluation {
        if (speedLimitKmh == null) {
            overspeedStartMs = 0L
            return AlertEvaluation(SpeedAlertState.UNKNOWN, false)
        }

        val triggerSpeed = speedLimitKmh + config.alertThresholdKmh
        val warningStart = (speedLimitKmh - config.warningMarginKmh).coerceAtLeast(0)

        return when {
            currentSpeedKmh > triggerSpeed -> {
                if (overspeedStartMs == 0L) overspeedStartMs = nowMs
                val sustained = (nowMs - overspeedStartMs) >= DEBOUNCE_DURATION_MS
                val cooledDown = (nowMs - lastAlertTriggeredMs) >= ALERT_COOLDOWN_MS
                val fire = sustained && cooledDown
                if (fire) lastAlertTriggeredMs = nowMs
                AlertEvaluation(SpeedAlertState.OVERSPEED, fire)
            }
            currentSpeedKmh >= warningStart -> {
                overspeedStartMs = 0L
                AlertEvaluation(SpeedAlertState.WARNING, false)
            }
            else -> {
                overspeedStartMs = 0L
                AlertEvaluation(SpeedAlertState.SAFE, false)
            }
        }
    }

    fun reset() {
        overspeedStartMs = 0L
        lastAlertTriggeredMs = 0L
    }

    companion object {
        const val DEBOUNCE_DURATION_MS = 1_500L
        const val ALERT_COOLDOWN_MS = 8_000L
    }
}

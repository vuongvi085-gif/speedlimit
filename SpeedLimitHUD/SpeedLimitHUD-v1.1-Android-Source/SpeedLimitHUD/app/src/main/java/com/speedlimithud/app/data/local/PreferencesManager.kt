package com.speedlimithud.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.speedlimithud.app.domain.model.AreaMode
import com.speedlimithud.app.domain.model.HudConfig
import com.speedlimithud.app.domain.model.VehicleType

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("speedlimit_hud_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): HudConfig {
        val vehicleName = prefs.getString(KEY_VEHICLE_TYPE, VehicleType.MOTORCYCLE.name)
        val vehicle = VehicleType.entries.firstOrNull { it.name == vehicleName }
            ?: VehicleType.MOTORCYCLE

        val areaName = prefs.getString(KEY_AREA_MODE, AreaMode.AUTO_SMART.name)
        val area = AreaMode.entries.firstOrNull { it.name == areaName }
            ?: AreaMode.AUTO_SMART

        return HudConfig(
            scaleFactor = prefs.getFloat(KEY_SCALE, 1.0f).coerceIn(0.75f, 1.45f),
            alpha = prefs.getFloat(KEY_ALPHA, 0.92f).coerceIn(0.35f, 1.0f),
            posX = prefs.getInt(KEY_POS_X, 24),
            posY = prefs.getInt(KEY_POS_Y, 240),
            isMinimized = prefs.getBoolean(KEY_MINIMIZED, false),
            alertThresholdKmh = prefs.getInt(KEY_THRESHOLD, 0),
            warningMarginKmh = prefs.getInt(KEY_WARNING_MARGIN, 5),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true),
            batterySaverEnabled = prefs.getBoolean(KEY_BATTERY_SAVER, false),
            vehicleType = vehicle,
            areaMode = area,
            verifiedSignsUrl = prefs.getString(KEY_VERIFIED_SIGNS_URL, "").orEmpty()
        )
    }

    fun saveConfig(config: HudConfig) {
        prefs.edit()
            .putFloat(KEY_SCALE, config.scaleFactor)
            .putFloat(KEY_ALPHA, config.alpha)
            .putInt(KEY_POS_X, config.posX)
            .putInt(KEY_POS_Y, config.posY)
            .putBoolean(KEY_MINIMIZED, config.isMinimized)
            .putInt(KEY_THRESHOLD, config.alertThresholdKmh)
            .putInt(KEY_WARNING_MARGIN, config.warningMarginKmh)
            .putBoolean(KEY_SOUND, config.soundEnabled)
            .putBoolean(KEY_VIBRATION, config.vibrationEnabled)
            .putBoolean(KEY_BATTERY_SAVER, config.batterySaverEnabled)
            .putString(KEY_VEHICLE_TYPE, config.vehicleType.name)
            .putString(KEY_AREA_MODE, config.areaMode.name)
            .putString(KEY_VERIFIED_SIGNS_URL, config.verifiedSignsUrl)
            .apply()
    }

    fun savePosition(x: Int, y: Int) {
        prefs.edit()
            .putInt(KEY_POS_X, x)
            .putInt(KEY_POS_Y, y)
            .apply()
    }

    fun saveMinimized(minimized: Boolean) {
        prefs.edit().putBoolean(KEY_MINIMIZED, minimized).apply()
    }

    companion object {
        private const val KEY_SCALE = "hud_scale"
        private const val KEY_ALPHA = "hud_alpha"
        private const val KEY_POS_X = "hud_pos_x"
        private const val KEY_POS_Y = "hud_pos_y"
        private const val KEY_MINIMIZED = "hud_minimized"
        private const val KEY_THRESHOLD = "alert_threshold_kmh"
        private const val KEY_WARNING_MARGIN = "warning_margin_kmh"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_VIBRATION = "vibration_enabled"
        private const val KEY_BATTERY_SAVER = "battery_saver_enabled"
        private const val KEY_VEHICLE_TYPE = "vehicle_type"
        private const val KEY_AREA_MODE = "area_mode"
        private const val KEY_VERIFIED_SIGNS_URL = "verified_signs_url"
    }
}

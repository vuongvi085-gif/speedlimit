package com.speedlimithud.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.speedlimithud.app.SpeedLimitApp
import com.speedlimithud.app.databinding.ActivitySettingsBinding
import com.speedlimithud.app.domain.model.AreaMode
import com.speedlimithud.app.domain.model.VehicleType
import com.speedlimithud.app.service.SpeedLimitHudService
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var app: SpeedLimitApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as SpeedLimitApp

        supportActionBar?.title = "Cài đặt HUD"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        loadCurrentValues()

        binding.sliderScale.addOnChangeListener { _, value, _ ->
            binding.tvScaleValue.text = "${(value * 100).toInt()}%"
        }
        binding.sliderAlpha.addOnChangeListener { _, value, _ ->
            binding.tvAlphaValue.text = "${(value * 100).toInt()}%"
        }

        binding.btnResetPosition.setOnClickListener {
            val updated = app.preferences.loadConfig().copy(posX = 24, posY = 240, isMinimized = false)
            app.preferences.saveConfig(updated)
            notifyServiceReload()
            Toast.makeText(this, "Đã đặt lại vị trí HUD", Toast.LENGTH_SHORT).show()
        }

        binding.btnSyncSigns.setOnClickListener {
            syncVerifiedSigns()
        }

        binding.btnSaveSettings.setOnClickListener {
            saveValues()
        }
    }

    private fun loadCurrentValues() {
        val cfg = app.preferences.loadConfig()
        binding.sliderScale.value = cfg.scaleFactor.coerceIn(0.75f, 1.45f)
        binding.tvScaleValue.text = "${(cfg.scaleFactor * 100).toInt()}%"

        binding.sliderAlpha.value = cfg.alpha.coerceIn(0.35f, 1.0f)
        binding.tvAlphaValue.text = "${(cfg.alpha * 100).toInt()}%"

        when (cfg.alertThresholdKmh) {
            3 -> binding.rbThreshold3.isChecked = true
            5 -> binding.rbThreshold5.isChecked = true
            else -> binding.rbThreshold0.isChecked = true
        }

        when (cfg.vehicleType) {
            VehicleType.MOTORCYCLE -> binding.rbVehicleMotorcycle.isChecked = true
            VehicleType.MOPED_UNDER_50CC -> binding.rbVehicleMoped.isChecked = true
            VehicleType.CAR -> binding.rbVehicleCar.isChecked = true
        }

        when (cfg.areaMode) {
            AreaMode.AUTO_SMART -> binding.rbAreaAuto.isChecked = true
            AreaMode.URBAN -> binding.rbAreaUrban.isChecked = true
            AreaMode.RURAL -> binding.rbAreaRural.isChecked = true
            AreaMode.STRICT -> binding.rbAreaStrict.isChecked = true
        }

        binding.switchSound.isChecked = cfg.soundEnabled
        binding.switchVibration.isChecked = cfg.vibrationEnabled
        binding.switchBatterySaver.isChecked = cfg.batterySaverEnabled
        binding.etSignsUrl.setText(cfg.verifiedSignsUrl)
    }

    private fun syncVerifiedSigns() {
        val url = binding.etSignsUrl.text?.toString()?.trim().orEmpty()
        if (url.isBlank()) {
            Toast.makeText(this, "Vui lòng nhập URL JSON (https://...)", Toast.LENGTH_SHORT).show()
            return
        }
        binding.btnSyncSigns.isEnabled = false
        lifecycleScope.launch {
            val result = app.repository.syncVerifiedSignsFromUrl(url)
            binding.btnSyncSigns.isEnabled = true
            result.onSuccess { count ->
                val current = app.preferences.loadConfig()
                app.preferences.saveConfig(current.copy(verifiedSignsUrl = url))
                Toast.makeText(this@SettingsActivity, "Đã đồng bộ $count biển báo xác minh!", Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                Toast.makeText(this@SettingsActivity, "Lỗi đồng bộ: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveValues() {
        val current = app.preferences.loadConfig()
        val threshold = when {
            binding.rbThreshold3.isChecked -> 3
            binding.rbThreshold5.isChecked -> 5
            else -> 0
        }
        val vehicle = when {
            binding.rbVehicleMoped.isChecked -> VehicleType.MOPED_UNDER_50CC
            binding.rbVehicleCar.isChecked -> VehicleType.CAR
            else -> VehicleType.MOTORCYCLE
        }
        val areaMode = when {
            binding.rbAreaUrban.isChecked -> AreaMode.URBAN
            binding.rbAreaRural.isChecked -> AreaMode.RURAL
            binding.rbAreaStrict.isChecked -> AreaMode.STRICT
            else -> AreaMode.AUTO_SMART
        }

        val updated = current.copy(
            scaleFactor = binding.sliderScale.value,
            alpha = binding.sliderAlpha.value,
            alertThresholdKmh = threshold,
            vehicleType = vehicle,
            areaMode = areaMode,
            soundEnabled = binding.switchSound.isChecked,
            vibrationEnabled = binding.switchVibration.isChecked,
            batterySaverEnabled = binding.switchBatterySaver.isChecked,
            verifiedSignsUrl = binding.etSignsUrl.text?.toString()?.trim().orEmpty()
        )
        app.preferences.saveConfig(updated)
        notifyServiceReload()
        Toast.makeText(this, "Đã lưu cài đặt HUD", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun notifyServiceReload() {
        val intent = Intent(this, SpeedLimitHudService::class.java).apply {
            action = SpeedLimitHudService.ACTION_RELOAD_CONFIG
        }
        startService(intent)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

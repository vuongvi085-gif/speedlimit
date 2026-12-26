package com.speedlimithud.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.speedlimithud.app.SpeedLimitApp
import com.speedlimithud.app.databinding.ActivitySettingsBinding
import com.speedlimithud.app.domain.model.VehicleType
import com.speedlimithud.app.service.SpeedLimitHudService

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

        binding.switchSound.isChecked = cfg.soundEnabled
        binding.switchVibration.isChecked = cfg.vibrationEnabled
        binding.switchBatterySaver.isChecked = cfg.batterySaverEnabled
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

        val updated = current.copy(
            scaleFactor = binding.sliderScale.value,
            alpha = binding.sliderAlpha.value,
            alertThresholdKmh = threshold,
            vehicleType = vehicle,
            soundEnabled = binding.switchSound.isChecked,
            vibrationEnabled = binding.switchVibration.isChecked,
            batterySaverEnabled = binding.switchBatterySaver.isChecked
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

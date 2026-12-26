package com.speedlimithud.app.ui

import android.Manifest
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.speedlimithud.app.R
import com.speedlimithud.app.SpeedLimitApp
import com.speedlimithud.app.databinding.ActivityMainBinding
import com.speedlimithud.app.domain.model.SpeedAlertState
import com.speedlimithud.app.service.HudSessionState
import com.speedlimithud.app.service.SpeedLimitHudService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var app: SpeedLimitApp

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updatePermissionBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as SpeedLimitApp

        setupClickListeners()
        observeSessionState()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
        val config = app.preferences.loadConfig()
        binding.tvVehicleBadge.text = "${config.vehicleType.displayNameVi} • ${config.areaMode.shortLabel}"
    }

    private fun setupClickListeners() {
        binding.btnStartHud.setOnClickListener {
            startHudWithChecks()
        }

        binding.btnStopHud.setOnClickListener {
            stopHudService()
        }

        binding.btnOpenMaps.setOnClickListener {
            openGoogleMaps()
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnReportSign.setOnClickListener {
            startActivity(Intent(this, CommunityReportActivity::class.java))
        }

        binding.btnFixPermissions.setOnClickListener {
            showPermissionWizard()
        }
    }

    private fun observeSessionState() {
        lifecycleScope.launch {
            HudSessionState.state.collect { state ->
                binding.tvGpsStatus.text = state.gpsStatusText
                binding.tvMapStatus.text = "${state.dataStatus.labelVi} (${state.cachedSegmentsCount} đoạn | ${state.verifiedSignsCount} biển)"
                binding.tvCurrentSpeed.text = state.currentSpeedKmh.toString()

                val limit = state.speedLimit.speedLimitKmh
                binding.tvLimitSignValue.text = limit?.toString() ?: "?"
                binding.tvLimitUnit.text = if (limit != null) "km/h" else "Chưa rõ"
                binding.tvConfidenceInfo.text = buildString {
                    append(state.speedLimit.confidence.labelVi)
                    state.speedLimit.matchedRoadName?.takeIf { it.isNotBlank() }?.let {
                        append(" • ")
                        append(it)
                    }
                }
                binding.tvSourceDetail.text = state.speedLimit.sourceDescription

                val ringColorRes = when (state.alertState) {
                    SpeedAlertState.SAFE -> R.color.hud_safe_green
                    SpeedAlertState.WARNING -> R.color.hud_warning_yellow
                    SpeedAlertState.OVERSPEED -> R.color.hud_danger_red
                    SpeedAlertState.UNKNOWN -> R.color.hud_unknown_gray
                }
                val bg = binding.mainSignCircle.background?.mutate() as? GradientDrawable
                val strokePx = (10f * resources.displayMetrics.density).roundToInt()
                bg?.setStroke(strokePx, ContextCompat.getColor(this@MainActivity, ringColorRes))

                binding.btnStartHud.isEnabled = !state.isServiceRunning
                binding.btnStopHud.isEnabled = state.isServiceRunning
            }
        }
    }

    private fun startHudWithChecks() {
        if (!PermissionHelper.hasFineLocation(this)) {
            requestRuntimePermissions()
            return
        }
        if (!PermissionHelper.hasOverlayPermission(this)) {
            AlertDialog.Builder(this)
                .setTitle("Cấp quyền hiển thị trên ứng dụng khác")
                .setMessage("SpeedLimit HUD cần quyền 'Hiển thị trên ứng dụng khác' để nổi phía trên Google Maps.")
                .setPositiveButton("Mở Cài đặt") { _, _ ->
                    PermissionHelper.openOverlaySettings(this)
                }
                .setNegativeButton("Hủy", null)
                .show()
            return
        }
        if (!PermissionHelper.hasNotificationPermission(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }

        val intent = Intent(this, SpeedLimitHudService::class.java).apply {
            action = SpeedLimitHudService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
        Toast.makeText(this, "Đã bật SpeedLimit HUD", Toast.LENGTH_SHORT).show()
    }

    private fun stopHudService() {
        val intent = Intent(this, SpeedLimitHudService::class.java).apply {
            action = SpeedLimitHudService.ACTION_STOP
        }
        startService(intent)
    }

    private fun openGoogleMaps() {
        val launchIntent = packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        } else {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com"))
            startActivity(webIntent)
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun showPermissionWizard() {
        when {
            !PermissionHelper.hasFineLocation(this) -> requestRuntimePermissions()
            !PermissionHelper.hasOverlayPermission(this) -> PermissionHelper.openOverlaySettings(this)
            !PermissionHelper.hasBackgroundLocation(this) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                AlertDialog.Builder(this)
                    .setTitle("Quyền vị trí khi chạy nền")
                    .setMessage("Để HUD cập nhật liên tục khi bạn đang ở Google Maps, hãy chọn 'Cho phép mọi lúc' trong phần quyền vị trí.")
                    .setPositiveButton("Cấp quyền") { _, _ ->
                        permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                    .setNegativeButton("Để sau", null)
                    .show()
            }
            !PermissionHelper.isIgnoringBatteryOptimizations(this) -> {
                PermissionHelper.openBatteryOptimizationSettings(this)
            }
            else -> {
                Toast.makeText(this, "Tất cả quyền cần thiết đã sẵn sàng!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updatePermissionBanner() {
        val missing = mutableListOf<String>()
        if (!PermissionHelper.hasFineLocation(this)) missing.add("Vị trí chính xác")
        if (!PermissionHelper.hasOverlayPermission(this)) missing.add("Cửa sổ nổi")
        if (!PermissionHelper.hasNotificationPermission(this)) missing.add("Thông báo")
        if (!PermissionHelper.hasBackgroundLocation(this)) missing.add("Vị trí nền")

        if (missing.isEmpty()) {
            binding.permissionBanner.visibility = View.GONE
        } else {
            binding.permissionBanner.visibility = View.VISIBLE
            binding.tvPermissionMessage.text = "Cần cấp quyền: ${missing.joinToString(", ")}"
        }
    }
}

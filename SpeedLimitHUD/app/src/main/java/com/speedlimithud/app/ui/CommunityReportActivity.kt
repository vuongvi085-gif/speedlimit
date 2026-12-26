package com.speedlimithud.app.ui

import android.annotation.SuppressLint
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.speedlimithud.app.SpeedLimitApp
import com.speedlimithud.app.data.local.CommunityReportEntity
import com.speedlimithud.app.databinding.ActivityCommunityReportBinding
import com.speedlimithud.app.domain.model.VehicleType
import kotlinx.coroutines.launch

/**
 * Lets riders report actual physical speed signs for later server sync & moderation.
 * Reports are saved with status = PENDING_REVIEW so unverified data never overrides official signs.
 */
class CommunityReportActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCommunityReportBinding
    private lateinit var app: SpeedLimitApp
    private var currentLat: Double? = null
    private var currentLon: Double? = null
    private var currentBearing: Float = -1f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCommunityReportBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as SpeedLimitApp

        supportActionBar?.title = "Báo cáo biển báo tốc độ"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        fetchLastLocation()
        loadRecentCount()

        binding.btnSubmitReport.setOnClickListener {
            submitReport()
        }
    }

    @SuppressLint("MissingPermission")
    private fun fetchLastLocation() {
        if (!PermissionHelper.hasFineLocation(this)) {
            binding.tvReportCoords.text = "Chưa có quyền vị trí để gắn tọa độ"
            return
        }
        val client = LocationServices.getFusedLocationProviderClient(this)
        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                currentLat = loc.latitude
                currentLon = loc.longitude
                currentBearing = if (loc.hasBearing()) loc.bearing else -1f
                binding.tvReportCoords.text = String.format("Tọa độ: %.5f, %.5f", loc.latitude, loc.longitude)
            } else {
                binding.tvReportCoords.text = "Không lấy được GPS hiện tại"
            }
        }
    }

    private fun submitReport() {
        val roadName = binding.etRoadName.text?.toString()?.trim().orEmpty()
        val speedStr = binding.etSpeedValue.text?.toString()?.trim().orEmpty()
        val note = binding.etNote.text?.toString()?.trim().orEmpty()

        val speed = speedStr.toIntOrNull()
        if (speed == null || speed !in 20..120) {
            Toast.makeText(this, "Vui lòng nhập tốc độ hợp lệ (20–120 km/h)", Toast.LENGTH_SHORT).show()
            return
        }

        val lat = currentLat
        val lon = currentLon
        if (lat == null || lon == null) {
            Toast.makeText(this, "Cần tọa độ GPS để lưu báo cáo biển báo", Toast.LENGTH_SHORT).show()
            return
        }

        val entity = CommunityReportEntity(
            roadName = roadName.ifBlank { "Không rõ tên đường" },
            latitude = lat,
            longitude = lon,
            bearingDegrees = currentBearing,
            speedLimitKmh = speed,
            vehicleType = VehicleType.MOTORCYCLE.name,
            note = note,
            status = "PENDING_REVIEW",
            createdAtMs = System.currentTimeMillis()
        )

        lifecycleScope.launch {
            app.repository.submitCommunityReport(entity)
            Toast.makeText(this@CommunityReportActivity, "Đã lưu báo cáo (chờ kiểm duyệt)", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun loadRecentCount() {
        lifecycleScope.launch {
            val reports = app.repository.getRecentReports()
            binding.tvReportHistory.text = "Số báo cáo chờ kiểm duyệt trên thiết bị: ${reports.size}"
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

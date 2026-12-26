package com.speedlimithud.app.domain.model

enum class VehicleType(val displayNameVi: String, val osmKey: String) {
    MOTORCYCLE("Xe mô tô (xe máy)", "maxspeed:motorcycle"),
    MOPED_UNDER_50CC("Xe gắn máy (<50cc / điện)", "maxspeed:moped"),
    CAR("Ô tô con", "maxspeed:motorcar")
}

enum class AreaMode(val displayNameVi: String, val shortLabel: String) {
    AUTO_SMART("Tự nhận diện (OSM + mật độ đường)", "Tự động"),
    URBAN("Trong khu dân cư (mặc định nội thành)", "Trong KDC"),
    RURAL("Ngoài khu dân cư (quốc lộ / đi tỉnh)", "Ngoài KDC"),
    STRICT("Nghiêm ngặt (hiện ? khi OSM thiếu thẻ)", "Nghiêm ngặt")
}

enum class SpeedConfidence(val labelVi: String, val shortTag: String) {
    VERIFIED_SIGN("Biển báo đã xác minh", "Xác minh"),
    OSM_STRUCTURED("Dữ liệu bản đồ OSM", "OSM"),
    LAW_RULE_INFERRED("Quy định TT 38/2024 (gợi ý)", "Luật VN"),
    UNKNOWN("Chưa xác định", "Chưa rõ")
}

enum class SpeedAlertState {
    SAFE,       // Xanh: dưới giới hạn an toàn
    WARNING,    // Vàng: gần đạt giới hạn
    OVERSPEED,  // Đỏ: vượt giới hạn
    UNKNOWN     // Xám: chưa xác định dữ liệu tốc độ
}

enum class DataSourceStatus(val labelVi: String) {
    IDLE("Sẵn sàng"),
    LOADING("Đang tải OSM..."),
    ONLINE_CACHED("Trực tuyến + Đã lưu cache"),
    OFFLINE_CACHE("Ngoại tuyến (dùng cache)"),
    NO_DATA("Không có dữ liệu khu vực"),
    ERROR("Lỗi kết nối (chờ thử lại)")
}

data class LatLon(val lat: Double, val lon: Double)

data class GpsSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val rawSpeedKmh: Float,
    val smoothedSpeedKmh: Float,
    val bearingDegrees: Float,
    val hasBearing: Boolean,
    val timestampMs: Long,
    val isMoving: Boolean
)

data class RoadSegment(
    val wayId: Long,
    val name: String,
    val highwayType: String,
    val oneway: String,            // "yes", "-1", "no"
    val lanes: Int?,
    val isDualCarriageway: Boolean,
    val isUrbanArea: Boolean?,     // explicit OSM tag OR smart tile heuristic
    val maxspeedRaw: String?,
    val maxspeedMotorcycle: String?,
    val maxspeedMoped: String?,
    val maxspeedForward: String?,
    val maxspeedBackward: String?,
    val maxspeedConditional: String?,
    val sourceMaxspeed: String?,
    val points: List<LatLon>,
    val updatedAtMs: Long
)

data class ResolvedSpeedLimit(
    val speedLimitKmh: Int?,
    val confidence: SpeedConfidence,
    val sourceDescription: String,
    val matchedRoadName: String?,
    val matchedWayId: Long?,
    val matchDistanceMeters: Double?,
    val isForwardDirection: Boolean?
) {
    companion object {
        fun unknown(reason: String = "Chưa có dữ liệu tốc độ") = ResolvedSpeedLimit(
            speedLimitKmh = null,
            confidence = SpeedConfidence.UNKNOWN,
            sourceDescription = reason,
            matchedRoadName = null,
            matchedWayId = null,
            matchDistanceMeters = null,
            isForwardDirection = null
        )
    }
}

data class HudConfig(
    val scaleFactor: Float = 1.0f,        // 0.75f .. 1.45f
    val alpha: Float = 0.92f,             // 0.35f .. 1.0f
    val posX: Int = 24,
    val posY: Int = 240,
    val isMinimized: Boolean = false,
    val alertThresholdKmh: Int = 0,       // 0, 3, 5
    val warningMarginKmh: Int = 5,        // Yellow when within 5 km/h below limit
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val batterySaverEnabled: Boolean = false,
    val vehicleType: VehicleType = VehicleType.MOTORCYCLE,
    val areaMode: AreaMode = AreaMode.AUTO_SMART,
    val verifiedSignsUrl: String = ""
)

data class HudUiState(
    val isServiceRunning: Boolean = false,
    val isHudVisible: Boolean = false,
    val gpsStatusText: String = "GPS chưa bật",
    val gpsAccuracyMeters: Float? = null,
    val currentSpeedKmh: Int = 0,
    val speedLimit: ResolvedSpeedLimit = ResolvedSpeedLimit.unknown(),
    val alertState: SpeedAlertState = SpeedAlertState.UNKNOWN,
    val dataStatus: DataSourceStatus = DataSourceStatus.IDLE,
    val cachedSegmentsCount: Int = 0,
    val verifiedSignsCount: Int = 0,
    val vehicleType: VehicleType = VehicleType.MOTORCYCLE,
    val areaMode: AreaMode = AreaMode.AUTO_SMART,
    val lastUpdatedMs: Long = 0L
)

package com.speedlimithud.app.data.remote

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.speedlimithud.app.data.local.VerifiedSignEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class RemoteVerifiedSignDto(
    val province: String = "",
    val roadName: String = "",
    val roadType: String = "",
    val directionText: String = "",
    val latitude: Double,
    val longitude: Double,
    val bearingDegrees: Float = -1f,
    val radiusMeters: Double = 60.0,
    val speedLimitKmh: Int,
    val vehicleType: String = "MOTORCYCLE",
    val validTimeRange: String = "",
    val source: String = "JSON sync",
    val confidenceScore: Int = 90
)

/**
 * Downloads a moderated JSON array of verified speed signs from a user-provided HTTPS URL
 * (e.g. a GitHub raw file or backend endpoint) and maps them into Room entities.
 * Never fabricates any speed sign entries.
 */
class VerifiedSignsSyncClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val gson: Gson = Gson()
) {
    private val listType = object : TypeToken<List<RemoteVerifiedSignDto>>() {}.type

    suspend fun fetchFromUrl(url: String): Result<List<VerifiedSignEntity>> = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("URL phải bắt đầu bằng https://"))
        }

        try {
            val request = Request.Builder()
                .url(trimmed)
                .header("User-Agent", "SpeedLimitHUD-Vietnam-Android/1.1")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val dtos: List<RemoteVerifiedSignDto> = gson.fromJson(body, listType) ?: emptyList()
                val now = System.currentTimeMillis()
                val entities = dtos.filter { it.speedLimitKmh in 20..120 }.map { dto ->
                    VerifiedSignEntity(
                        province = dto.province,
                        roadName = dto.roadName,
                        roadType = dto.roadType,
                        directionText = dto.directionText,
                        latitude = dto.latitude,
                        longitude = dto.longitude,
                        bearingDegrees = dto.bearingDegrees,
                        radiusMeters = dto.radiusMeters.coerceIn(20.0, 250.0),
                        speedLimitKmh = dto.speedLimitKmh,
                        vehicleType = dto.vehicleType.ifBlank { "MOTORCYCLE" },
                        validTimeRange = dto.validTimeRange,
                        source = dto.source.ifBlank { "JSON đồng bộ" },
                        confidenceScore = dto.confidenceScore.coerceIn(1, 100),
                        updatedAtMs = now
                    )
                }
                Result.success(entities)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

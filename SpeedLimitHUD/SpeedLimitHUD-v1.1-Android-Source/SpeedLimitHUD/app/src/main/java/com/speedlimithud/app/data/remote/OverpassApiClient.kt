package com.speedlimithud.app.data.remote

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.speedlimithud.app.domain.model.LatLon
import com.speedlimithud.app.domain.model.RoadSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList()
)

data class OverpassElement(
    val type: String = "",
    val id: Long = 0L,
    val geometry: List<OverpassPoint>? = null,
    val tags: Map<String, String>? = null
)

data class OverpassPoint(
    @SerializedName("lat") val lat: Double,
    @SerializedName("lon") val lon: Double
)

data class OverpassFetchResult(
    val segments: List<RoadSegment>,
    val tileLikelyUrban: Boolean?
)

/**
 * Fetches road geometry, structured speed tags, and lightweight urban indicators
 * (place nodes + residential density) from OpenStreetMap Overpass API.
 */
class OverpassApiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val gson: Gson = Gson()
) {
    private val endpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    suspend fun fetchRoadSegments(
        south: Double,
        west: Double,
        north: Double,
        east: Double
    ): Result<OverpassFetchResult> = withContext(Dispatchers.IO) {
        val query = """
            [out:json][timeout:12];
            (
              way["highway"~"^(motorway|motorway_link|trunk|trunk_link|primary|primary_link|secondary|secondary_link|tertiary|tertiary_link|unclassified|residential|service|living_street)$"]($south,$west,$north,$east);
              node["place"~"^(city|town|suburb|quarter|neighbourhood)$"]($south,$west,$north,$east);
            );
            out geom tags;
        """.trimIndent()

        var lastError: Exception? = null
        for (url in endpoints) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "SpeedLimitHUD-Vietnam-Android/1.1")
                    .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = IllegalStateException("Overpass HTTP ${response.code} from $url")
                        return@use
                    }
                    val body = response.body?.string().orEmpty()
                    val parsed = gson.fromJson(body, OverpassResponse::class.java)
                    val now = System.currentTimeMillis()

                    var hasUrbanPlaceNode = false
                    var residentialCount = 0
                    var majorRoadCount = 0

                    val rawWays = mutableListOf<Pair<OverpassElement, Map<String, String>>>()

                    for (el in parsed.elements) {
                        val tags = el.tags ?: emptyMap()
                        if (el.type == "node") {
                            val place = tags["place"]?.lowercase()
                            if (place in setOf("city", "town", "suburb", "quarter", "neighbourhood")) {
                                hasUrbanPlaceNode = true
                            }
                        } else if (el.type == "way") {
                            val hw = tags["highway"]?.lowercase() ?: continue
                            if (hw == "residential" || hw == "living_street") residentialCount++
                            if (hw in setOf("trunk", "primary", "secondary")) majorRoadCount++
                            rawWays.add(el to tags)
                        }
                    }

                    val totalWays = rawWays.size
                    val residentialRatio = if (totalWays > 0) residentialCount.toDouble() / totalWays else 0.0
                    val tileLikelyUrban: Boolean? = when {
                        hasUrbanPlaceNode || residentialCount >= 8 || residentialRatio >= 0.35 -> true
                        totalWays >= 3 && majorRoadCount >= 1 && residentialCount <= 2 -> false
                        else -> null
                    }

                    val segments = rawWays.mapNotNull { (el, tags) ->
                        val pts = el.geometry?.map { LatLon(it.lat, it.lon) } ?: return@mapNotNull null
                        if (pts.size < 2) return@mapNotNull null
                        val highway = tags["highway"] ?: return@mapNotNull null

                        RoadSegment(
                            wayId = el.id,
                            name = tags["name"] ?: tags["ref"] ?: "",
                            highwayType = highway,
                            oneway = tags["oneway"] ?: "no",
                            lanes = tags["lanes"]?.toIntOrNull(),
                            isDualCarriageway = tags["dual_carriageway"] == "yes" ||
                                tags["divider"] == "yes" ||
                                (tags["oneway"] == "yes" && (tags["lanes"]?.toIntOrNull() ?: 0) >= 2),
                            isUrbanArea = inferExplicitUrbanTag(tags),
                            maxspeedRaw = tags["maxspeed"],
                            maxspeedMotorcycle = tags["maxspeed:motorcycle"],
                            maxspeedMoped = tags["maxspeed:moped"],
                            maxspeedForward = tags["maxspeed:forward"],
                            maxspeedBackward = tags["maxspeed:backward"],
                            maxspeedConditional = tags["maxspeed:conditional"],
                            sourceMaxspeed = tags["source:maxspeed"] ?: tags["maxspeed:type"],
                            points = pts,
                            updatedAtMs = now
                        )
                    }
                    return@withContext Result.success(OverpassFetchResult(segments, tileLikelyUrban))
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException("All Overpass mirrors failed"))
    }

    private fun inferExplicitUrbanTag(tags: Map<String, String>): Boolean? {
        val zone = (tags["zone:traffic"] ?: tags["source:maxspeed"] ?: tags["maxspeed:type"] ?: "").lowercase()
        return when {
            zone.contains("urban") -> true
            zone.contains("rural") -> false
            else -> null
        }
    }
}

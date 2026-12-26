package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.domain.model.AreaMode
import com.speedlimithud.app.domain.model.RoadSegment
import com.speedlimithud.app.domain.model.VehicleType

/**
 * Applies statutory Vietnam speed limits per Circular 38/2024/TT-BGTVT
 * (effective Jan 1, 2025, replacing Circular 31/2019/TT-BGTVT).
 *
 * Area context resolution:
 * - STRICT: requires explicit segment.isUrbanArea (never falls back to user override).
 * - URBAN / RURAL: uses explicit OSM tag if present, otherwise applies the rider's selected zone.
 * - AUTO_SMART: uses explicit OSM tag or tile-density urban/rural inference from Overpass.
 */
object VietnamSpeedLawEngine {

    data class LawResult(val speedKmh: Int, val reason: String)

    fun inferStatutoryLimit(
        segment: RoadSegment,
        vehicleType: VehicleType,
        areaMode: AreaMode = AreaMode.AUTO_SMART,
        inferredTileUrban: Boolean? = null
    ): LawResult? {
        val hw = segment.highwayType.lowercase()

        // Expressways (cao tốc): motorcycles/mopeds are prohibited; cars follow posted signs.
        if (hw == "motorway" || hw == "motorway_link") {
            return null
        }

        // Tiny alleys / tracks / footpaths without signage cannot safely use highway limits
        if (hw in setOf("service", "track", "path", "footway", "pedestrian", "cycleway", "living_street")) {
            return null
        }

        // Moped / electric bike <= 4kW (xe gắn máy): 40 km/h on all non-expressway roads (Art. 7)
        if (vehicleType == VehicleType.MOPED_UNDER_50CC) {
            return LawResult(40, "TT 38/2024 Điều 7: Xe gắn máy tối đa 40 km/h")
        }

        val (isUrban, sourceLabel) = when (areaMode) {
            AreaMode.STRICT -> {
                val u = segment.isUrbanArea ?: return null
                u to "thẻ OSM"
            }
            AreaMode.URBAN -> {
                val u = segment.isUrbanArea ?: true
                u to if (segment.isUrbanArea != null) "thẻ OSM" else "chế độ Trong KDC"
            }
            AreaMode.RURAL -> {
                val u = segment.isUrbanArea ?: false
                u to if (segment.isUrbanArea != null) "thẻ OSM" else "chế độ Ngoài KDC"
            }
            AreaMode.AUTO_SMART -> {
                when {
                    segment.isUrbanArea != null -> segment.isUrbanArea to "thẻ OSM"
                    inferredTileUrban != null -> inferredTileUrban to "nhận diện khu vực OSM"
                    else -> return null
                }
            }
        }

        val isMultiLaneOrDual = segment.isDualCarriageway ||
            (segment.oneway == "yes" && (segment.lanes ?: 0) >= 2) ||
            (segment.oneway == "-1" && (segment.lanes ?: 0) >= 2) ||
            (hw in setOf("trunk", "primary") && segment.oneway == "yes")

        return when (vehicleType) {
            VehicleType.MOTORCYCLE -> {
                if (isUrban) {
                    if (isMultiLaneOrDual) {
                        LawResult(60, "TT 38/2024 ($sourceLabel): Trong KDC, đường đôi/1 chiều ≥2 làn")
                    } else {
                        LawResult(50, "TT 38/2024 ($sourceLabel): Trong KDC, đường 2 chiều/1 chiều 1 làn")
                    }
                } else {
                    if (isMultiLaneOrDual) {
                        LawResult(70, "TT 38/2024 ($sourceLabel): Ngoài KDC, đường đôi/1 chiều ≥2 làn")
                    } else {
                        LawResult(60, "TT 38/2024 ($sourceLabel): Ngoài KDC, đường 2 chiều/1 chiều 1 làn")
                    }
                }
            }
            VehicleType.CAR -> {
                if (isUrban) {
                    if (isMultiLaneOrDual) {
                        LawResult(60, "TT 38/2024 ($sourceLabel): Trong KDC, đường đôi/1 chiều ≥2 làn")
                    } else {
                        LawResult(50, "TT 38/2024 ($sourceLabel): Trong KDC, đường 2 chiều/1 chiều 1 làn")
                    }
                } else {
                    if (isMultiLaneOrDual) {
                        LawResult(90, "TT 38/2024 ($sourceLabel): Ngoài KDC, đường đôi/1 chiều ≥2 làn")
                    } else {
                        LawResult(80, "TT 38/2024 ($sourceLabel): Ngoài KDC, đường 2 chiều/1 chiều 1 làn")
                    }
                }
            }
            VehicleType.MOPED_UNDER_50CC -> LawResult(40, "TT 38/2024 Điều 7: Xe gắn máy tối đa 40 km/h")
        }
    }
}

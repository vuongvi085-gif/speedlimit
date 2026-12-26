package com.speedlimithud.app.domain.engine

import com.speedlimithud.app.domain.model.RoadSegment
import com.speedlimithud.app.domain.model.VehicleType

/**
 * Applies statutory Vietnam speed limits per Circular 38/2024/TT-BGTVT
 * (effective Jan 1, 2025, replacing Circular 31/2019/TT-BGTVT).
 *
 * STRICT SAFETY RULE: Only returns a value when the road class and urban/rural
 * context are explicitly known from map tags. Never guesses missing context.
 */
object VietnamSpeedLawEngine {

    data class LawResult(val speedKmh: Int, val reason: String)

    fun inferStatutoryLimit(segment: RoadSegment, vehicleType: VehicleType): LawResult? {
        val hw = segment.highwayType.lowercase()

        // Expressways (cao tốc): motorcycles/mopeds are prohibited; cars follow posted signs.
        if (hw == "motorway" || hw == "motorway_link") {
            return null
        }

        // Non-public / service / residential alleys without signage cannot safely use highway rules
        if (hw in setOf("service", "track", "path", "footway", "pedestrian", "cycleway", "living_street")) {
            return null
        }

        // Moped / electric bike <= 4kW (xe gắn máy): 40 km/h on all roads except expressways (Art. 7)
        if (vehicleType == VehicleType.MOPED_UNDER_50CC) {
            return LawResult(40, "TT 38/2024 Điều 7: Xe gắn máy tối đa 40 km/h")
        }

        // Require explicit urban/rural classification — do NOT guess!
        val isUrban = segment.isUrbanArea ?: return null

        val isMultiLaneOrDual = segment.isDualCarriageway ||
            (segment.oneway == "yes" && (segment.lanes ?: 0) >= 2) ||
            (segment.oneway == "-1" && (segment.lanes ?: 0) >= 2)

        return when (vehicleType) {
            VehicleType.MOTORCYCLE -> {
                if (isUrban) {
                    if (isMultiLaneOrDual) {
                        LawResult(60, "TT 38/2024: Trong khu dân cư, đường đôi/1 chiều ≥2 làn (mô tô)")
                    } else {
                        LawResult(50, "TT 38/2024: Trong khu dân cư, đường 2 chiều/1 chiều 1 làn (mô tô)")
                    }
                } else {
                    if (isMultiLaneOrDual) {
                        LawResult(70, "TT 38/2024: Ngoài khu dân cư, đường đôi/1 chiều ≥2 làn (mô tô)")
                    } else {
                        LawResult(60, "TT 38/2024: Ngoài khu dân cư, đường 2 chiều/1 chiều 1 làn (mô tô)")
                    }
                }
            }
            VehicleType.CAR -> {
                if (isUrban) {
                    if (isMultiLaneOrDual) {
                        LawResult(60, "TT 38/2024: Trong khu dân cư, đường đôi/1 chiều ≥2 làn (ô tô con)")
                    } else {
                        LawResult(50, "TT 38/2024: Trong khu dân cư, đường 2 chiều/1 chiều 1 làn (ô tô con)")
                    }
                } else {
                    if (isMultiLaneOrDual) {
                        LawResult(90, "TT 38/2024: Ngoài khu dân cư, đường đôi/1 chiều ≥2 làn (ô tô con)")
                    } else {
                        LawResult(80, "TT 38/2024: Ngoài khu dân cư, đường 2 chiều/1 chiều 1 làn (ô tô con)")
                    }
                }
            }
            VehicleType.MOPED_UNDER_50CC -> LawResult(40, "TT 38/2024 Điều 7: Xe gắn máy tối đa 40 km/h")
        }
    }
}

package com.speedlimithud.app

import com.speedlimithud.app.domain.engine.OsmMaxspeedParser
import com.speedlimithud.app.domain.engine.VietnamSpeedLawEngine
import com.speedlimithud.app.domain.model.LatLon
import com.speedlimithud.app.domain.model.RoadSegment
import com.speedlimithud.app.domain.model.VehicleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedLimitLogicTest {

    @Test
    fun parseOsmSpeeds() {
        assertEquals(60, OsmMaxspeedParser.parseSpeedKmh("60"))
        assertEquals(50, OsmMaxspeedParser.parseSpeedKmh("50 km/h"))
        assertNull(OsmMaxspeedParser.parseSpeedKmh("signals"))
        assertNull(OsmMaxspeedParser.parseSpeedKmh("none"))
    }

    @Test
    fun vietnamLawMotorcycleUrbanVsRural() {
        val urbanTwoWay = RoadSegment(
            wayId = 1L, name = "Test", highwayType = "primary", oneway = "no",
            lanes = 2, isDualCarriageway = false, isUrbanArea = true,
            maxspeedRaw = null, maxspeedMotorcycle = null, maxspeedMoped = null,
            maxspeedForward = null, maxspeedBackward = null, maxspeedConditional = null,
            sourceMaxspeed = null, points = listOf(LatLon(10.0, 106.0), LatLon(10.001, 106.001)),
            updatedAtMs = 0L
        )
        assertEquals(50, VietnamSpeedLawEngine.inferStatutoryLimit(urbanTwoWay, VehicleType.MOTORCYCLE)?.speedKmh)

        val ruralDual = urbanTwoWay.copy(isUrbanArea = false, isDualCarriageway = true)
        assertEquals(70, VietnamSpeedLawEngine.inferStatutoryLimit(ruralDual, VehicleType.MOTORCYCLE)?.speedKmh)
        assertEquals(90, VietnamSpeedLawEngine.inferStatutoryLimit(ruralDual, VehicleType.CAR)?.speedKmh)
        assertEquals(40, VietnamSpeedLawEngine.inferStatutoryLimit(ruralDual, VehicleType.MOPED_UNDER_50CC)?.speedKmh)
    }

    @Test
    fun unknownUrbanContextReturnsNull() {
        val ambiguous = RoadSegment(
            wayId = 2L, name = "Unknown", highwayType = "secondary", oneway = "no",
            lanes = 2, isDualCarriageway = false, isUrbanArea = null,
            maxspeedRaw = null, maxspeedMotorcycle = null, maxspeedMoped = null,
            maxspeedForward = null, maxspeedBackward = null, maxspeedConditional = null,
            sourceMaxspeed = null, points = listOf(LatLon(10.0, 106.0), LatLon(10.001, 106.001)),
            updatedAtMs = 0L
        )
        assertNull(VietnamSpeedLawEngine.inferStatutoryLimit(ambiguous, VehicleType.MOTORCYCLE))
    }
}

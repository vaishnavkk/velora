package com.speedhud.app.domain

import com.speedhud.app.data.model.SchoolPoi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class SchoolZonePredictorTest {

    private fun offsetNorthLatLon(lat: Double, lon: Double, northMeters: Double, eastMeters: Double): Pair<Double, Double> {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * cos(Math.toRadians(lat)))
        return (lat + dLat) to (lon + dLon)
    }

    @Test
    fun school100mAheadAt72KmhTriggersPrediction() {
        val predictor = SchoolZonePredictor()
        val originLat = 10.0250
        val originLon = 76.3080
        val (schoolLat, schoolLon) = offsetNorthLatLon(originLat, originLon, northMeters = 100.0, eastMeters = 0.0)
        val school = SchoolPoi(id = 101L, name = "Edappally GHSS", lat = schoolLat, lon = schoolLon)

        val prediction = predictor.evaluate(
            fix = PredictorFix(
                lat = originLat,
                lon = originLon,
                speedMps = 20.0, // 72 km/h
                bearingDeg = 0.0, // North
                elapsedMs = 1_000L,
            ),
            nearbySchools = listOf(school),
        )

        assertTrue(prediction.isSchoolZoneAhead)
        assertEquals(101L, prediction.matchedSchool?.id)
        assertEquals(5.0, prediction.etaSeconds ?: -1.0, 0.25)
    }

    @Test
    fun school180mAheadAt72KmhDoesNotTriggerYet() {
        val predictor = SchoolZonePredictor()
        val originLat = 10.0250
        val originLon = 76.3080
        val (schoolLat, schoolLon) = offsetNorthLatLon(originLat, originLon, northMeters = 180.0, eastMeters = 0.0)
        val school = SchoolPoi(id = 102L, name = "Distant School", lat = schoolLat, lon = schoolLon)

        val prediction = predictor.evaluate(
            fix = PredictorFix(
                lat = originLat,
                lon = originLon,
                speedMps = 20.0, // 72 km/h -> 9.0 s ETA > 5.5 s
                bearingDeg = 0.0,
                elapsedMs = 1_000L,
            ),
            nearbySchools = listOf(school),
        )

        assertFalse(prediction.isSchoolZoneAhead)
    }

    @Test
    fun school40mBehindVehicleDoesNotTrigger() {
        val predictor = SchoolZonePredictor()
        val originLat = 10.0250
        val originLon = 76.3080
        val (schoolLat, schoolLon) = offsetNorthLatLon(originLat, originLon, northMeters = -40.0, eastMeters = 0.0)
        val school = SchoolPoi(id = 103L, name = "Passed School", lat = schoolLat, lon = schoolLon)

        val prediction = predictor.evaluate(
            fix = PredictorFix(
                lat = originLat,
                lon = originLon,
                speedMps = 20.0,
                bearingDeg = 0.0,
                elapsedMs = 1_000L,
            ),
            nearbySchools = listOf(school),
        )

        assertFalse(prediction.isSchoolZoneAhead)
    }

    @Test
    fun school70mOffToSideDoesNotTrigger() {
        val predictor = SchoolZonePredictor()
        val originLat = 10.0250
        val originLon = 76.3080
        val (schoolLat, schoolLon) = offsetNorthLatLon(originLat, originLon, northMeters = 60.0, eastMeters = 70.0)
        val school = SchoolPoi(id = 104L, name = "Side Street School", lat = schoolLat, lon = schoolLon)

        val prediction = predictor.evaluate(
            fix = PredictorFix(
                lat = originLat,
                lon = originLon,
                speedMps = 20.0,
                bearingDeg = 0.0,
                elapsedMs = 1_000L,
            ),
            nearbySchools = listOf(school),
        )

        assertFalse(prediction.isSchoolZoneAhead)
    }

    @Test
    fun predictionAutoClearsWhenPassedOrSlowingBelowThreshold() {
        val predictor = SchoolZonePredictor()
        val originLat = 10.0250
        val originLon = 76.3080
        val (schoolLat, schoolLon) = offsetNorthLatLon(originLat, originLon, northMeters = 80.0, eastMeters = 0.0)
        val school = SchoolPoi(id = 105L, name = "Clearing School", lat = schoolLat, lon = schoolLon)

        val approaching = predictor.evaluate(
            fix = PredictorFix(originLat, originLon, speedMps = 18.0, bearingDeg = 0.0, elapsedMs = 1_000L),
            nearbySchools = listOf(school),
        )
        assertTrue(approaching.isSchoolZoneAhead)

        val (pastLat, pastLon) = offsetNorthLatLon(schoolLat, schoolLon, northMeters = 20.0, eastMeters = 0.0)
        val passed = predictor.evaluate(
            fix = PredictorFix(pastLat, pastLon, speedMps = 18.0, bearingDeg = 0.0, elapsedMs = 5_000L),
            nearbySchools = listOf(school),
        )
        assertFalse(passed.isSchoolZoneAhead)

        val stopped = predictor.evaluate(
            fix = PredictorFix(originLat, originLon, speedMps = 1.5, bearingDeg = 0.0, elapsedMs = 6_000L),
            nearbySchools = listOf(school),
        )
        assertFalse(stopped.isSchoolZoneAhead)
    }
}

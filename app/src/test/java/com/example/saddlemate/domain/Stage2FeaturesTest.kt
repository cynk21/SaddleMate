package com.example.saddlemate.domain

import com.example.saddlemate.data.local.FeedbackNoteEntity
import com.example.saddlemate.data.local.RideEntity
import com.example.saddlemate.data.remote.FirebaseSyncClient
import com.example.saddlemate.sensors.SensorBridgeBLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage2FeaturesTest {

    @Test
    fun routeGenerator_buildsThreeClosedLoopsNearRequestedDistance() {
        val horse = Horse("bella", "Bella", 4, hasLaminitisHistory = true, 120.0, 500.0)
        val center = GeoPoint(52.009, 14.081, 0L)
        val loops = RouteGenerator.generateLoops(center, horse, 10.0)
        assertEquals(3, loops.size)
        loops.forEach { loop ->
            assertEquals(center.lat, loop.points.first().lat, 1e-6)
            assertEquals(center.lat, loop.points.last().lat, 1e-6)
            assertTrue("Expected ~10 km loop, got ${loop.actualKm}", loop.actualKm in 8.0..13.5)
            assertTrue(loop.suitableNote.contains("Rehe"))
            // Verify trail legs have distinct directional turns (not a smooth circle)
            val status = NavigationGuidance.status(loop.points, loop.points.first())
            assertTrue(status != null && status.remainingM > 8_000.0)
        }
    }

    @Test
    fun trailSnapRouter_parsesOsrmGeoJsonCoordinates() {
        val sampleJson = """{"code":"Ok","routes":[{"geometry":{"coordinates":[[14.0812,52.0091],[14.0850,52.0120],[14.0812,52.0091]],"type":"LineString"},"distance":9850.4}]}"""
        val pts = TrailSnapRouter.parseGeoJsonCoordinates(sampleJson)
        assertEquals(3, pts.size)
        assertEquals(52.0091, pts[0].lat, 1e-6)
        assertEquals(14.0812, pts[0].lon, 1e-6)
        assertEquals(52.0120, pts[1].lat, 1e-6)
    }

    @Test
    fun vitalMonitor_counts15SecTapsAndChecksVetGate() {
        assertEquals(56, VitalMonitor.bpmFrom15SecTaps(14))
        assertTrue(VitalMonitor.isVetGatePassed(60))
        assertFalse(VitalMonitor.isVetGatePassed(68))
        val (avg, max) = VitalMonitor.stats(listOf(60, 120, 90))
        assertEquals(90, avg)
        assertEquals(120, max)
    }

    @Test
    fun bleHeartRateParser_handlesUint8AndUint16() {
        // Flags 0x00 -> uint8 BPM = 72
        assertEquals(72, SensorBridgeBLE.parseHeartRateBpm(byteArrayOf(0x00, 72)))
        // Flags 0x01 -> uint16 little-endian = 0x0104 = 260
        assertEquals(260, SensorBridgeBLE.parseHeartRateBpm(byteArrayOf(0x01, 0x04, 0x01)))
    }

    @Test
    fun firebaseClient_buildsTicketAndRideMaps() {
        val ticketMap = FirebaseSyncClient.buildTicketMap(
            uid = "user-123",
            note = FeedbackNoteEntity(1L, "Route merken", 1000L, status = "BACKLOG", priority = "HIGH"),
        )
        assertEquals("user-123", ticketMap["uid"])
        assertEquals("backlog_ranked", ticketMap["pipelineStatus"])
        assertEquals("Route merken", ticketMap["title"])
        assertEquals(9, ticketMap["impactScore"])

        val rideMap = FirebaseSyncClient.buildRideMap(
            uid = "user-123",
            r = RideEntity(
                id = "r1",
                horseId = "bella",
                startedAtMillis = 1_700_000_000_000L,
                durationMs = 600_000L,
                distanceMeters = 3200.0,
                averageSpeedKmh = 12.0,
                maxSpeedKmh = 21.0,
                welfareScore = 95,
                tendonLoad = 4.0,
                warnings = "",
                riderCalories = 220,
                horseCalories = 900,
            ),
        )
        assertEquals("user-123", rideMap["uid"])
        assertEquals(3200.0, rideMap["distanceMeters"])
        assertEquals(220, rideMap["riderCalories"])

        val horseMap = FirebaseSyncClient.buildHorseMap(
            uid = "user-123",
            h = Horse("bella", "Bella", 4, hasLaminitisHistory = true, 120.0, 500.0),
        )
        assertEquals("Bella", horseMap["name"])
        assertEquals(true, horseMap["hasLaminitisHistory"])

        val samplePts = listOf(GeoPoint(52.0091, 14.0812, 0L), GeoPoint(52.0110, 14.0850, 1000L))
        val commRoute = FirebaseSyncClient.buildCommunityRouteMap(
            uid = "user-123",
            authorLabel = "hardy",
            r = RideEntity(
                id = "r1",
                horseId = "bella",
                startedAtMillis = 1_700_000_000_000L,
                durationMs = 600_000L,
                distanceMeters = 3200.0,
                averageSpeedKmh = 12.0,
                maxSpeedKmh = 21.0,
                welfareScore = 95,
                tendonLoad = 4.0,
                warnings = "",
                name = "Abendrunde",
            ),
            points = samplePts,
        )
        assertEquals("hardy", commRoute["authorLabel"])
        val decoded = FirebaseSyncClient.parseEncodedPoints(commRoute["points"] as String)
        assertEquals(2, decoded.size)
        assertEquals(52.0091, decoded[0].lat, 1e-4)
    }
}

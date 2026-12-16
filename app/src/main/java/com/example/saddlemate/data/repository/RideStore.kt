package com.example.saddlemate.data.repository

import com.example.saddlemate.data.local.RideDao
import com.example.saddlemate.data.local.RideEntity
import com.example.saddlemate.data.local.RideSampleEntity
import com.example.saddlemate.domain.GeoPoint
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes the GPS track of the running ride to the database as it arrives.
 *
 * The ride row is created at the start, before any fix is written. The track references it
 * through a foreign key, so the row must exist first. The row is completed when the ride ends.
 */
@Singleton
class RideStore @Inject constructor(
    private val rideDao: RideDao,
) {
    /** Id of the ride being recorded, or null when no ride runs. */
    @Volatile
    var activeRideId: String? = null
        private set

    /** True while ride is prepared/paused: fixes are not persisted until resumed. */
    @Volatile
    var paused: Boolean = false

    /** Starts a ride: creates its row so the track can reference it. */
    suspend fun begin(rideId: String, horseId: String, startedAtMillis: Long) {
        rideDao.insertRide(
            RideEntity(
                id = rideId,
                horseId = horseId,
                startedAtMillis = startedAtMillis,
                durationMs = 0L,
                distanceMeters = 0.0,
                averageSpeedKmh = 0.0,
                maxSpeedKmh = 0.0,
                welfareScore = 100,
                tendonLoad = 0.0,
                warnings = "",
            ),
        )
        paused = false
        activeRideId = rideId
    }

    fun end() {
        activeRideId = null
        paused = false
    }

    /** Stores one fix of the running ride. Ignored when no ride runs or while paused. */
    suspend fun appendSample(point: GeoPoint) {
        if (paused) return
        val id = activeRideId ?: return
        rideDao.insertSamples(
            listOf(RideSampleEntity(rideId = id, lat = point.lat, lon = point.lon, timeMillis = point.timeMillis)),
        )
    }
}

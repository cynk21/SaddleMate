package com.example.saddlemate.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** A rider's saved Home Stable location (e.g. Glietz / home barn). */
data class HomeStable(
    val name: String,
    val lat: Double,
    val lon: Double,
) {
    fun toGeoPoint(): GeoPoint = GeoPoint(lat, lon, 0L)
}

/** A dynamically loaded regional riding or hiking trail (from OSM Overpass or local offline cache). */
data class RegionalTrail(
    val id: String,
    val name: String,
    val kind: String, // "horse" or "hiking"
    val lengthKm: Double,
    val surfaceSummary: String,
    val points: List<GeoPoint>,
    val offlineSaved: Boolean = false,
)

/**
 * Coarse ~20x20 km grid helper for location-scoped queries and region detection
 * (e.g. "am I at my Home Stable or away on a trip?").
 */
object RegionGeo {
    private const val EARTH_RADIUS_M = 6_371_000.0
    const val HOME_RADIUS_KM = 20.0
    const val NEARBY_RADIUS_KM = 30.0

    /** Returns a coarse grid cell id (~20 km x ~20 km at Central European latitudes). */
    fun cellFor(lat: Double, lon: Double): String {
        val latCell = floor(lat / 0.18).toInt()
        val lonCell = floor(lon / 0.28).toInt()
        return "${latCell}_$lonCell"
    }

    /** Returns the 3x3 neighbourhood of cells around (lat, lon) (~30-40 km coverage). */
    fun nearbyCells(lat: Double, lon: Double): List<String> {
        val latCell = floor(lat / 0.18).toInt()
        val lonCell = floor(lon / 0.28).toInt()
        val cells = mutableListOf<String>()
        for (dLat in -1..1) {
            for (dLon in -1..1) {
                cells += "${latCell + dLat}_${lonCell + dLon}"
            }
        }
        return cells
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return (2 * EARTH_RADIUS_M * asin(sqrt(h))) / 1000.0
    }

    fun isNearHome(current: GeoPoint, home: HomeStable?): Boolean {
        if (home == null) return false
        return distanceKm(current.lat, current.lon, home.lat, home.lon) <= HOME_RADIUS_KM
    }
}

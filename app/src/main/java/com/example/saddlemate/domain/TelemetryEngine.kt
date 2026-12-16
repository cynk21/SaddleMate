package com.example.saddlemate.domain

import kotlin.math.asin
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.sin
import kotlin.math.cos

/**
 * Pure GPS analysis: spike/gap filtering, smoothed speed, distance, gait inference and km splits.
 * Free of Android dependencies so it can be unit tested on the JVM.
 */
class TelemetryEngine(private val maxPlausibleSpeedMps: Double = 18.0) {

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val r = EARTH_RADIUS_M
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    /** Drops non-monotonic timestamps and GPS teleport jumps that imply implausible horse speed (> ~65 km/h). */
    fun filter(points: List<GeoPoint>): List<GeoPoint> {
        val out = mutableListOf<GeoPoint>()
        for (p in points) {
            val last = out.lastOrNull()
            if (last == null) {
                out += p
                continue
            }
            val dtSec = (p.timeMillis - last.timeMillis) / 1000.0
            if (dtSec <= 0.0) continue
            val speedMps = distanceMeters(last, p) / dtSec
            if (speedMps > maxPlausibleSpeedMps) continue
            out += p
        }
        return out
    }

    /**
     * Returns true when consecutive fixes represent a real continuous movement rather than
     * a GPS dropout gap (e.g. phone sleep / pause) or an implausible straight-line jump.
     */
    fun isContinuousSegment(a: GeoPoint, b: GeoPoint): Boolean {
        val dtSec = (b.timeMillis - a.timeMillis) / 1000.0
        if (dtSec <= 0.0 || dtSec > MAX_SEGMENT_GAP_SEC) return false
        val dist = distanceMeters(a, b)
        if (dist > MAX_SEGMENT_DIST_M) return false
        return (dist / dtSec) <= maxPlausibleSpeedMps
    }

    /** Smoothed speed in km/h over the last ~3 seconds to suppress single-fix GPS jitter. */
    fun smoothedSpeedKmh(points: List<GeoPoint>, windowMs: Long = 3_000L): Double {
        if (points.size < 2) return 0.0
        val last = points.last()
        var startIdx = points.lastIndex - 1
        while (startIdx > 0 && last.timeMillis - points[startIdx].timeMillis < windowMs) {
            val prev = points[startIdx - 1]
            val curr = points[startIdx]
            if (!isContinuousSegment(prev, curr)) break
            startIdx--
        }
        var dist = 0.0
        var dtMs = 0L
        for (i in (startIdx + 1)..points.lastIndex) {
            val a = points[i - 1]
            val b = points[i]
            if (!isContinuousSegment(a, b)) continue
            dist += distanceMeters(a, b)
            dtMs += (b.timeMillis - a.timeMillis)
        }
        if (dtMs <= 0L) return 0.0
        return (dist / (dtMs / 1000.0)) * 3.6
    }

    /**
     * Realistic horse gait thresholds (km/h):
     * Stand < 0.8 · Schritt < 7.0 · Trab < 15.0 · Galopp < 22.0 · Renngalopp >= 22.0.
     */
    fun inferGait(speedKmh: Double): Gait = when {
        speedKmh < 0.8 -> Gait.STANDSTILL
        speedKmh < 7.0 -> Gait.WALK
        speedKmh < 15.0 -> Gait.TROT
        speedKmh < 22.0 -> Gait.CANTER
        else -> Gait.GALLOP
    }

    fun analyze(rawPoints: List<GeoPoint>): RideAnalysis {
        val pts = filter(rawPoints)
        if (pts.size < 2) return RideAnalysis.EMPTY

        var total = 0.0
        var activeDurationMs = 0L
        var maxSpeed = 0.0
        val splits = mutableListOf<KmSplit>()
        var nextKmMark = 1000.0
        var splitStart = pts.first().timeMillis
        val gaitTime = mutableMapOf<Gait, Long>()

        for (i in 1 until pts.size) {
            val a = pts[i - 1]
            val b = pts[i]
            val dt = b.timeMillis - a.timeMillis
            val segment = distanceMeters(a, b)
            // Skip straight-line dropout gaps (e.g. > 60s GPS silence or > 250m jump)
            if (dt > MAX_SEGMENT_GAP_SEC * 1000L || segment > MAX_SEGMENT_DIST_M) {
                continue
            }
            val speedKmh = if (dt > 0) segment / (dt / 1000.0) * 3.6 else 0.0
            maxSpeed = max(maxSpeed, speedKmh)
            val gait = inferGait(speedKmh)
            gaitTime[gait] = (gaitTime[gait] ?: 0L) + dt
            total += segment
            activeDurationMs += dt

            while (total >= nextKmMark) {
                splits += KmSplit(index = splits.size + 1, durationMs = b.timeMillis - splitStart)
                splitStart = b.timeMillis
                nextKmMark += 1000.0
            }
        }

        val duration = if (activeDurationMs > 0L) activeDurationMs else (pts.last().timeMillis - pts.first().timeMillis)
        val avg = if (duration > 0) total / (duration / 1000.0) * 3.6 else 0.0
        // Only fixes with altitude count; their order is the track order.
        val altitudes = pts.mapNotNull { it.altitudeM }
        return RideAnalysis(
            distanceMeters = total,
            durationMs = duration,
            averageSpeedKmh = avg,
            maxSpeedKmh = maxSpeed,
            splits = splits,
            gaitTimeMs = gaitTime,
            elevation = ElevationCalculator.ascentDescent(altitudes),
        )
    }

    private companion object {
        const val EARTH_RADIUS_M = 6_371_000.0
        const val MAX_SEGMENT_GAP_SEC = 60.0
        const val MAX_SEGMENT_DIST_M = 250.0
    }
}

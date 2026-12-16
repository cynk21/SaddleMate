package com.example.saddlemate.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class GeneratedLoop(
    val id: String,
    val name: String,
    val targetKm: Double,
    val actualKm: Double,
    val surfaceHint: String,
    val suitableNote: String,
    val points: List<GeoPoint>,
)

/**
 * Generates closed 10 km / 20 km equestrian loop routes around any start point
 * (e.g. current GPS position or a new barn location after Stallwechsel), shaped as
 * trail-like waypoints with straight segments and realistic path junctions (offline fallback
 * when [TrailSnapRouter] has no network). Pure logic, unit-testable.
 */
object RouteGenerator {

    private const val M_PER_DEG_LAT = 111_320.0

    fun generateLoops(
        center: GeoPoint,
        horse: Horse,
        distanceKm: Double,
    ): List<GeneratedLoop> {
        val variants = buildVariants(horse, distanceKm)
        return variants.mapIndexed { idx, variant ->
            val rawPts = buildTrailPolygonPoints(
                center = center,
                targetMeters = distanceKm * 1000.0,
                bearingOffsetRad = variant.bearingOffsetRad,
                waypointPolarProfile = variant.waypointProfile,
            )
            // Compute raw length directly without speed-filtering (since timestamps are synthetic)
            val telemetry = TelemetryEngine()
            val rawMeters = rawPts.zipWithNext().sumOf { (a, b) -> telemetry.distanceMeters(a, b) }
            val scale = if (rawMeters > 0.0) (distanceKm * 1000.0) / rawMeters else 1.0
            val pts = scaleAroundCenter(center, rawPts, scale)
            val actualKm = pts.zipWithNext().sumOf { (a, b) -> telemetry.distanceMeters(a, b) } / 1000.0
            GeneratedLoop(
                id = "gen-${distanceKm.toInt()}-$idx-${(center.lat * 1000).toInt()}",
                name = variant.title,
                targetKm = distanceKm,
                actualKm = actualKm,
                surfaceHint = variant.surfaceHint,
                suitableNote = variant.suitableNote,
                points = pts,
            )
        }
    }

    private data class Variant(
        val title: String,
        val bearingOffsetRad: Double,
        /** Relative (along, across) offsets in normalized loop units forming realistic trail legs. */
        val waypointProfile: List<Pair<Double, Double>>,
        val surfaceHint: String,
        val suitableNote: String,
    )

    private fun buildVariants(horse: Horse, distanceKm: Double): List<Variant> {
        val km = distanceKm.toInt()
        val note = when {
            horse.hasLaminitisHistory -> "Rehe-Profil: Fokus auf weiche Wald- & Wiesenwege"
            horse.isYoung -> "Jungpferd-Profil: ruhige, verkehrsarme Schleife"
            else -> "Ausgewogene Trainingsrunde"
        }
        val surface = if (horse.hasLaminitisHistory) "Waldboden & Sand (weich)" else "Wald- & Feldwege gemischt"
        return listOf(
            Variant(
                title = "Nord-Schleife (${km} km)",
                bearingOffsetRad = 0.0,
                waypointProfile = listOf(
                    0.0 to 0.0,
                    0.22 to 0.08,
                    0.52 to 0.34,
                    0.88 to 0.28,
                    1.05 to 0.02,
                    0.96 to -0.26,
                    0.64 to -0.38,
                    0.30 to -0.22,
                    0.08 to -0.06,
                    0.0 to 0.0,
                ),
                surfaceHint = surface,
                suitableNote = note,
            ),
            Variant(
                title = "Ost-Runde (${km} km)",
                bearingOffsetRad = -PI / 2.0,
                waypointProfile = listOf(
                    0.0 to 0.0,
                    0.18 to -0.14,
                    0.46 to -0.36,
                    0.82 to -0.32,
                    1.08 to -0.08,
                    1.02 to 0.22,
                    0.72 to 0.35,
                    0.38 to 0.28,
                    0.14 to 0.10,
                    0.0 to 0.0,
                ),
                surfaceHint = surface,
                suitableNote = note,
            ),
            Variant(
                title = "Südwest-Tour (${km} km)",
                bearingOffsetRad = PI * 1.25,
                waypointProfile = listOf(
                    0.0 to 0.0,
                    0.26 to 0.12,
                    0.58 to 0.24,
                    0.92 to 0.18,
                    1.10 to -0.05,
                    0.90 to -0.30,
                    0.54 to -0.34,
                    0.24 to -0.18,
                    0.0 to 0.0,
                ),
                surfaceHint = surface,
                suitableNote = note,
            ),
        )
    }

    private fun buildTrailPolygonPoints(
        center: GeoPoint,
        targetMeters: Double,
        bearingOffsetRad: Double,
        waypointPolarProfile: List<Pair<Double, Double>>,
    ): List<GeoPoint> {
        val baseSpanM = targetMeters / 2.8
        val cosLat = cos(Math.toRadians(center.lat)).coerceAtLeast(0.2)
        val cosB = cos(bearingOffsetRad)
        val sinB = sin(bearingOffsetRad)

        val corners = waypointPolarProfile.map { (forward, side) ->
            val fM = forward * baseSpanM
            val sM = side * baseSpanM
            val northM = fM * cosB - sM * sinB
            val eastM = fM * sinB + sM * cosB
            GeoPoint(
                lat = center.lat + northM / M_PER_DEG_LAT,
                lon = center.lon + eastM / (M_PER_DEG_LAT * cosLat),
                timeMillis = 0L,
            )
        }

        // Subdivide straight trail legs so NavigationGuidance and DemoSimulation have dense vertices
        val dense = mutableListOf<GeoPoint>()
        for (i in 0 until corners.size - 1) {
            val a = corners[i]
            val b = corners[i + 1]
            val subSteps = 4
            for (s in 0 until subSteps) {
                val f = s.toDouble() / subSteps
                dense += GeoPoint(
                    lat = a.lat + (b.lat - a.lat) * f,
                    lon = a.lon + (b.lon - a.lon) * f,
                    timeMillis = 0L,
                )
            }
        }
        dense += center.copy(timeMillis = 0L)
        dense[0] = center.copy(timeMillis = 0L)
        return dense
    }

    private fun scaleAroundCenter(center: GeoPoint, pts: List<GeoPoint>, scale: Double): List<GeoPoint> {
        if (abs(scale - 1.0) < 0.01) return pts
        return pts.map { p ->
            GeoPoint(
                lat = center.lat + (p.lat - center.lat) * scale,
                lon = center.lon + (p.lon - center.lon) * scale,
                timeMillis = p.timeMillis,
            )
        }
    }
}

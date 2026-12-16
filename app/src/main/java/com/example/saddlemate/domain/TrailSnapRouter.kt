package com.example.saddlemate.domain

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Snaps generated equestrian loop routes onto real OpenStreetMap foot/forest/field trails
 * using the public OSRM foot routing API (`routing.openstreetmap.de/routed-foot`).
 *
 * When the device is offline or the routing server does not respond within a short timeout,
 * the caller keeps the offline polygon fallback from [RouteGenerator] seamlessly.
 */
object TrailSnapRouter {

    private const val OSRM_FOOT_BASE = "https://routing.openstreetmap.de/routed-foot/route/v1/foot"
    private const val M_PER_DEG_LAT = 111_320.0

    /**
     * Enriches [loops] by routing each loop's cardinal waypoints along real OSM trails/ways.
     * Falls back per-loop to the original [GeneratedLoop] if offline or unreachable.
     */
    suspend fun snapLoopsToTrails(
        center: GeoPoint,
        loops: List<GeneratedLoop>,
    ): List<GeneratedLoop> = withContext(Dispatchers.IO) {
        val bearings = listOf(0.0, PI / 2.0, PI * 1.2)
        coroutineScope {
            loops.mapIndexed { idx, fallback ->
                async {
                    val bearing = bearings.getOrElse(idx) { idx * (2.0 * PI / 3.0) }
                    runCatching {
                        snapSingleLoop(center, fallback, bearing)
                    }.getOrNull() ?: fallback
                }
            }.awaitAll()
        }
    }

    private fun snapSingleLoop(
        center: GeoPoint,
        fallback: GeneratedLoop,
        bearingOffsetRad: Double,
    ): GeneratedLoop? {
        // Real trail networks wind (~1.28x straight-line perimeter), so aim for a slightly tighter
        // anchor ring to hit the requested 10 km / 20 km target on real paths.
        val effectiveMeters = fallback.targetKm * 1000.0 / 1.28
        val r = effectiveMeters / (2.0 * PI)
        val cosLat = cos(Math.toRadians(center.lat)).coerceAtLeast(0.2)
        val cx = r * cos(bearingOffsetRad)
        val cy = r * sin(bearingOffsetRad)

        // 5 anchor points starting & ending at [center] around a loop in [bearingOffsetRad]
        val anchors = mutableListOf<GeoPoint>()
        anchors += center
        val anchorCount = 4
        for (k in 1 until anchorCount) {
            val t = (k.toDouble() / anchorCount) * 2.0 * PI
            val angle = bearingOffsetRad + PI + t
            val eastM = cx + r * cos(angle)
            val northM = cy + r * sin(angle)
            val lat = center.lat + northM / M_PER_DEG_LAT
            val lon = center.lon + eastM / (M_PER_DEG_LAT * cosLat)
            anchors += GeoPoint(lat, lon, 0L)
        }
        anchors += center

        val coordsParam = anchors.joinToString(";") { p ->
            String.format(Locale.US, "%.6f,%.6f", p.lon, p.lat)
        }
        val url = "$OSRM_FOOT_BASE/$coordsParam?overview=full&geometries=geojson&steps=false"
        val body = fetchText(url) ?: return null
        val routedPts = parseGeoJsonCoordinates(body)
        if (routedPts.size < 6) return null

        val telemetry = TelemetryEngine()
        val actualKm = routedPts.zipWithNext().sumOf { (a, b) -> telemetry.distanceMeters(a, b) } / 1000.0
        if (actualKm < fallback.targetKm * 0.45 || actualKm > fallback.targetKm * 2.2) return null

        return fallback.copy(
            actualKm = actualKm,
            surfaceHint = "${fallback.surfaceHint} · echte OSM-Wege",
            points = routedPts,
        )
    }

    private fun fetchText(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4_500
            readTimeout = 5_500
            setRequestProperty("User-Agent", "SaddleMate-Android/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Parses `[lon,lat]` pairs inside `"geometry":{"coordinates":[[lon,lat],...]}` from an OSRM response.
     * Pure regex parsing so unit tests work on the JVM without Android `org.json` stubs.
     */
    internal fun parseGeoJsonCoordinates(json: String): List<GeoPoint> {
        val keyIdx = json.indexOf("\"coordinates\"")
        if (keyIdx < 0) return emptyList()
        val outerOpen = json.indexOf('[', keyIdx)
        if (outerOpen < 0) return emptyList()
        var depth = 0
        var outerClose = -1
        for (i in outerOpen until json.length) {
            when (json[i]) {
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        outerClose = i
                        break
                    }
                }
            }
        }
        if (outerClose <= outerOpen) return emptyList()
        val coordsBlock = json.substring(outerOpen + 1, outerClose)
        val pairRegex = Regex("""\[\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*]""")
        return pairRegex.findAll(coordsBlock).map { m ->
            val lon = m.groupValues[1].toDouble()
            val lat = m.groupValues[2].toDouble()
            GeoPoint(lat = lat, lon = lon, timeMillis = 0L)
        }.toList()
    }
}

package com.example.saddlemate.data.remote

import android.content.Context
import com.example.saddlemate.data.mock.RouteCatalog
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.RegionGeo
import com.example.saddlemate.domain.RegionalTrail
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Dynamically fetches signed equestrian (`route=horse`) and hiking (`route=hiking`) trails
 * around any GPS location via the public OpenStreetMap Overpass API.
 *
 * Also merges any bundled regional trails that fall within the 30 km radius so riders near
 * Spreewald still benefit from rich local fallback data even if Overpass is temporarily busy.
 */
object NearbyTrailLoader {

    private const val OVERPASS_ENDPOINT = "https://overpass-api.de/api/interpreter"
    private const val MAX_TRAILS = 15

    /**
     * Fetches trails within [radiusKm] around [center]. Pure online Overpass query plus any
     * bundled offline routes that happen to be within [radiusKm] (never loads distant regions).
     */
    suspend fun fetchTrailsAround(
        context: Context,
        center: GeoPoint,
        radiusKm: Double = RegionGeo.NEARBY_RADIUS_KM,
    ): List<RegionalTrail> = withContext(Dispatchers.IO) {
        val online = runCatching { queryOverpass(center, radiusKm) }.getOrDefault(emptyList())
        val bundledNearby = RouteCatalog.withinRadiusKm(context, center, maxRadiusKm = radiusKm)
            .map { (info, _) ->
                val pts = runCatching { RouteCatalog.load(context, info) }.getOrDefault(emptyList())
                RegionalTrail(
                    id = "catalog-${info.id}",
                    name = info.name,
                    kind = "hiking",
                    lengthKm = info.lengthKm,
                    surfaceSummary = RouteCatalog.surfaceSummaryGerman(context, info),
                    points = downsample(pts, maxPoints = 90),
                    offlineSaved = false,
                )
            }
            .filter { it.points.size >= 2 }

        // Deduplicate by normalized name, preferring Overpass/online data first, then bundled nearby
        val seenNames = mutableSetOf<String>()
        val merged = mutableListOf<RegionalTrail>()
        for (trail in online + bundledNearby) {
            val key = trail.name.trim().lowercase()
            if (seenNames.add(key)) merged += trail
            if (merged.size >= MAX_TRAILS) break
        }
        merged
    }

    private fun queryOverpass(center: GeoPoint, radiusKm: Double): List<RegionalTrail> {
        val radiusM = (radiusKm * 1000.0).toInt().coerceIn(5_000, 30_000)
        // Compact Overpass query for named horse/hiking route relations with geometry around [center]
        val ql = String.format(
            Locale.US,
            """[out:json][timeout:12];relation["type"="route"]["route"~"^(horse|hiking)$"]["name"](around:%d,%.5f,%.5f);out geom 18;""",
            radiusM,
            center.lat,
            center.lon,
        )
        val body = postOverpass(ql) ?: return emptyList()
        return parseOverpassRelations(body)
    }

    private fun postOverpass(ql: String): String? {
        val payload = "data=" + URLEncoder.encode(ql, "UTF-8")
        val conn = (URL(OVERPASS_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 7_000
            readTimeout = 13_000
            setRequestProperty("User-Agent", "SaddleMate-Android/1.0")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        return try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Parses Overpass JSON `elements` (relations with member `geometry` arrays) into [RegionalTrail]s. */
    internal fun parseOverpassRelations(jsonText: String): List<RegionalTrail> {
        val root = JSONObject(jsonText)
        val elements = root.optJSONArray("elements") ?: return emptyList()
        val result = mutableListOf<RegionalTrail>()

        for (i in 0 until elements.length()) {
            val rel = elements.optJSONObject(i) ?: continue
            val id = rel.optLong("id", 0L)
            val tags = rel.optJSONObject("tags") ?: continue
            val name = tags.optString("name", "").trim()
            if (name.isEmpty()) continue
            val kind = tags.optString("route", "hiking")

            val members = rel.optJSONArray("members") ?: continue
            val pts = mutableListOf<GeoPoint>()
            for (m in 0 until members.length()) {
                val member = members.optJSONObject(m) ?: continue
                val geom = member.optJSONArray("geometry") ?: continue
                for (g in 0 until geom.length()) {
                    val node = geom.optJSONObject(g) ?: continue
                    val lat = node.optDouble("lat", Double.NaN)
                    val lon = node.optDouble("lon", Double.NaN)
                    if (!lat.isNaN() && !lon.isNaN()) {
                        pts += GeoPoint(lat, lon, 0L)
                    }
                }
            }
            if (pts.size < 4) continue
            val compact = downsample(pts, maxPoints = 90)
            val lengthKm = compact.zipWithNext().sumOf { (a, b) ->
                RegionGeo.distanceKm(a.lat, a.lon, b.lat, b.lon)
            }
            if (lengthKm < 0.8 || lengthKm > 80.0) continue

            val kindLabel = if (kind == "horse") "Ausgeschilderter Reitweg (OSM)" else "Wanderweg (OSM)"
            result += RegionalTrail(
                id = "osm-$id",
                name = name,
                kind = kind,
                lengthKm = lengthKm,
                surfaceSummary = kindLabel,
                points = compact,
                offlineSaved = false,
            )
        }
        return result.sortedWith(compareByDescending<RegionalTrail> { it.kind == "horse" }.thenBy { it.lengthKm })
    }

    private fun downsample(pts: List<GeoPoint>, maxPoints: Int): List<GeoPoint> {
        if (pts.size <= maxPoints) return pts
        val step = (pts.size / maxPoints).coerceAtLeast(1)
        return pts.filterIndexed { idx, _ -> idx % step == 0 || idx == pts.lastIndex }
    }
}

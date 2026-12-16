package com.example.saddlemate.store

import android.content.Context
import com.example.saddlemate.data.local.RideEventEntity
import com.example.saddlemate.data.remote.CommunityRouteItem
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.HomeStable
import com.example.saddlemate.domain.RegionGeo
import com.example.saddlemate.domain.RegionalTrail
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persists the rider's Home Stable offline region pack (`home_region_pack.json`) on disk while
 * keeping away/travel regions purely ephemeral in memory unless the rider explicitly chooses
 * "Offline speichern".
 *
 * - Never touches the rider's own saved rides (those live permanently in Room `rides`).
 * - Tracks the cloud content signature (`lastSyncedSignature`) so the app can prompt once at
 *   startup ONLY when other riders actually added/changed routes or pins in the region.
 */
@Singleton
class RegionCacheStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val homePackFile: File
        get() = File(context.filesDir, HOME_PACK_FILE)

    private val extraOfflinePackFile: File
        get() = File(context.filesDir, EXTRA_OFFLINE_FILE)

    /** Ephemeral in-memory data for a temporary away location (cleared automatically when back home). */
    @Volatile
    var ephemeralAwayTrails: List<RegionalTrail> = emptyList()

    @Volatile
    var ephemeralAwayRoutes: List<CommunityRouteItem> = emptyList()

    @Volatile
    var ephemeralAwayPins: List<RideEventEntity> = emptyList()

    @Volatile
    var ephemeralRegionCell: String? = null

    data class OfflineRegionPack(
        val regionCell: String,
        val centerLat: Double,
        val centerLon: Double,
        val updatedAtMillis: Long,
        val cloudSignature: String,
        val trails: List<RegionalTrail>,
        val communityRoutes: List<CommunityRouteItem>,
        val communityPins: List<RideEventEntity>,
    )

    fun loadHomePack(): OfflineRegionPack? = readPack(homePackFile)

    fun saveHomePack(pack: OfflineRegionPack) = writePack(homePackFile, pack)

    fun loadExtraOfflinePack(): OfflineRegionPack? = readPack(extraOfflinePackFile)

    fun saveExtraOfflinePack(pack: OfflineRegionPack) = writePack(extraOfflinePackFile, pack)

    /** Clears temporary away-trip trails/routes/pins when the rider is back at Home Stable. Own rides are untouched. */
    fun clearTemporaryAwayData() {
        ephemeralAwayTrails = emptyList()
        ephemeralAwayRoutes = emptyList()
        ephemeralAwayPins = emptyList()
        ephemeralRegionCell = null
        if (extraOfflinePackFile.exists()) {
            extraOfflinePackFile.delete()
        }
    }

    /** Computes a deterministic signature for cloud pins + routes so we only prompt for an update when something changed. */
    fun computeCloudSignature(
        routes: List<CommunityRouteItem>,
        pins: List<RideEventEntity>,
    ): String {
        val rSig = routes.sortedBy { it.id }.joinToString(",") { "${it.id}:${it.createdAtMillis}:${it.name}" }
        val pSig = pins.sortedBy { it.timeMillis }.joinToString(",") { "${it.timeMillis}:${it.label}" }
        return "${routes.size}|${pins.size}|${(rSig + "#" + pSig).hashCode()}"
    }

    fun hasHomePackFor(home: HomeStable): Boolean {
        val pack = loadHomePack() ?: return false
        return RegionGeo.distanceKm(pack.centerLat, pack.centerLon, home.lat, home.lon) <= RegionGeo.HOME_RADIUS_KM
    }

    private fun writePack(file: File, pack: OfflineRegionPack) {
        runCatching {
            val root = JSONObject().apply {
                put("regionCell", pack.regionCell)
                put("centerLat", pack.centerLat)
                put("centerLon", pack.centerLon)
                put("updatedAtMillis", pack.updatedAtMillis)
                put("cloudSignature", pack.cloudSignature)
                put("trails", JSONArray().apply {
                    pack.trails.forEach { t ->
                        put(JSONObject().apply {
                            put("id", t.id)
                            put("name", t.name)
                            put("kind", t.kind)
                            put("lengthKm", t.lengthKm)
                            put("surfaceSummary", t.surfaceSummary)
                            put("points", encodePoints(t.points))
                        })
                    }
                })
                put("communityRoutes", JSONArray().apply {
                    pack.communityRoutes.forEach { r ->
                        put(JSONObject().apply {
                            put("id", r.id)
                            put("uid", r.uid)
                            put("authorLabel", r.authorLabel)
                            put("name", r.name)
                            put("distanceMeters", r.distanceMeters)
                            put("createdAtMillis", r.createdAtMillis)
                            put("points", encodePoints(r.points))
                        })
                    }
                })
                put("communityPins", JSONArray().apply {
                    pack.communityPins.forEach { p ->
                        put(JSONObject().apply {
                            put("id", p.id)
                            put("lat", p.lat)
                            put("lon", p.lon)
                            put("timeMillis", p.timeMillis)
                            put("type", p.type)
                            put("label", p.label)
                            put("note", p.note)
                        })
                    }
                })
            }
            file.writeText(root.toString())
        }
    }

    private fun readPack(file: File): OfflineRegionPack? {
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText())
            val trails = mutableListOf<RegionalTrail>()
            val tArr = root.optJSONArray("trails")
            if (tArr != null) {
                for (i in 0 until tArr.length()) {
                    val o = tArr.optJSONObject(i) ?: continue
                    val pts = decodePoints(o.optString("points"))
                    if (pts.size < 2) continue
                    trails += RegionalTrail(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        kind = o.optString("kind", "hiking"),
                        lengthKm = o.optDouble("lengthKm", 0.0),
                        surfaceSummary = o.optString("surfaceSummary", ""),
                        points = pts,
                        offlineSaved = true,
                    )
                }
            }
            val routes = mutableListOf<CommunityRouteItem>()
            val rArr = root.optJSONArray("communityRoutes")
            if (rArr != null) {
                for (i in 0 until rArr.length()) {
                    val o = rArr.optJSONObject(i) ?: continue
                    val pts = decodePoints(o.optString("points"))
                    if (pts.size < 2) continue
                    routes += CommunityRouteItem(
                        id = o.optString("id"),
                        uid = o.optString("uid"),
                        authorLabel = o.optString("authorLabel", "Community"),
                        name = o.optString("name", "Route"),
                        distanceMeters = o.optDouble("distanceMeters", 0.0),
                        points = pts,
                        createdAtMillis = o.optLong("createdAtMillis", 0L),
                    )
                }
            }
            val pins = mutableListOf<RideEventEntity>()
            val pArr = root.optJSONArray("communityPins")
            if (pArr != null) {
                for (i in 0 until pArr.length()) {
                    val o = pArr.optJSONObject(i) ?: continue
                    pins += RideEventEntity(
                        id = o.optLong("id", 0L),
                        rideId = "community-pins",
                        lat = o.optDouble("lat", 0.0),
                        lon = o.optDouble("lon", 0.0),
                        timeMillis = o.optLong("timeMillis", 0L),
                        type = o.optString("type", "NOTE"),
                        label = o.optString("label", "Hinweis"),
                        note = o.optString("note", ""),
                        source = "COMMUNITY",
                    )
                }
            }
            OfflineRegionPack(
                regionCell = root.optString("regionCell"),
                centerLat = root.optDouble("centerLat", 0.0),
                centerLon = root.optDouble("centerLon", 0.0),
                updatedAtMillis = root.optLong("updatedAtMillis", 0L),
                cloudSignature = root.optString("cloudSignature", ""),
                trails = trails,
                communityRoutes = routes,
                communityPins = pins,
            )
        }.getOrNull()
    }

    private fun encodePoints(pts: List<GeoPoint>): String =
        pts.joinToString(";") { p -> String.format(java.util.Locale.US, "%.5f,%.5f", p.lat, p.lon) }

    private fun decodePoints(raw: String): List<GeoPoint> =
        raw.split(';').mapNotNull { pair ->
            val parts = pair.split(',')
            if (parts.size != 2) return@mapNotNull null
            val lat = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val lon = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            GeoPoint(lat, lon, 0L)
        }

    private companion object {
        const val HOME_PACK_FILE = "home_region_pack.json"
        const val EXTRA_OFFLINE_FILE = "away_offline_region_pack.json"
    }
}

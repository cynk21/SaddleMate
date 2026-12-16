package com.example.saddlemate.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.saddlemate.data.mock.MockData
import com.example.saddlemate.data.mock.RouteCatalog
import com.example.saddlemate.domain.GeneratedLoop
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.domain.RegionGeo
import com.example.saddlemate.domain.RegionalTrail
import com.example.saddlemate.domain.RouteGenerator
import com.example.saddlemate.domain.RoutePlanner
import com.example.saddlemate.domain.TrailSnapRouter
import com.example.saddlemate.ui.components.RouteTrackThumbnail
import com.example.saddlemate.ui.components.ScreenHeroHeader
import com.example.saddlemate.ui.components.SectionCard
import com.example.saddlemate.ui.components.StatusBadge
import com.example.saddlemate.ui.viewmodels.HorseViewModel
import com.example.saddlemate.ui.viewmodels.MyRidesViewModel
import com.example.saddlemate.ui.viewmodels.RideViewModel

@Composable
fun PlannerScreen(
    viewModel: HorseViewModel = hiltViewModel(),
    sharedRidesViewModel: MyRidesViewModel = hiltViewModel(),
    rideViewModel: RideViewModel = rideViewModelShared(),
    onChooseRide: (String) -> Unit = {},
    onChooseCatalogRoute: (String) -> Unit = {},
    onChooseGeneratedRoute: (GeneratedLoop) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val rideState by rideViewModel.state.collectAsState()
    val context = LocalContext.current
    val horse = state.horses.firstOrNull { it.id == state.activeHorseId }
    var distance by remember { mutableDoubleStateOf(RoutePlanner.distancesKm.first()) }
    var useCurrentLocation by remember { mutableStateOf(true) }
    val sharedRides by sharedRidesViewModel.rides.collectAsState(initial = emptyList())
    val rideTracks by sharedRidesViewModel.rideTracks.collectAsState()
    val liveCommunityRoutes by sharedRidesViewModel.communityRoutes.collectAsState(initial = emptyList())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeroHeader(
            title = "Routenplaner",
            subtitle = if (horse != null) {
                "Für ${horse.name}" +
                    (if (horse.isYoung) " · Jungpferd" else "") +
                    (if (horse.hasLaminitisHistory) " · Rehe-Schonung" else "")
            } else {
                "Wähle dein Pferd im Tab „Pferd“"
            },
            icon = Icons.Filled.Route,
            badge = "${distance.toInt()} km",
        )

        if (horse == null) {
            SectionCard(
                title = "Kein aktives Pferd",
                subtitle = "Bitte zuerst ein aktives Pferd im Tab „Pferd“ wählen.",
            ) {}
            return@Column
        }

        // Home Stable & dynamic regional offline-pack control
        SectionCard(
            title = rideState.homeStable?.name ?: "Heimat-Stall & Umgebung",
            subtitle = rideState.regionalStatusLabel
                ?: "Lege deinen Heimat-Stall fest, damit deine Umgebung offline verfügbar bleibt.",
            icon = Icons.Filled.Home,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { rideViewModel.setHomeStableHere() },
                    enabled = rideState.ownPosition != null && !rideState.regionalLoading,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (rideState.homeStable == null) "Hier als Stall setzen" else "Stall hier aktualisieren")
                }
                OutlinedButton(
                    onClick = { rideViewModel.refreshRegionManually(saveOffline = rideState.isAtHomeRegion) },
                    enabled = !rideState.regionalLoading,
                ) {
                    Text(if (rideState.regionalLoading) "Lädt…" else "Aktualisieren")
                }
            }
        }

        // Distance & Start point controls
        SectionCard(
            title = "Distanz & Startpunkt",
            subtitle = "Rundkurse auf echten Wald- & Feldwegen · dynamische Umgebung im 30-km-Umkreis",
            icon = Icons.Filled.MyLocation,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoutePlanner.distancesKm.forEach { km ->
                    FilterChip(
                        selected = km == distance,
                        onClick = { distance = km },
                        label = { Text("${km.toInt()} km") },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (useCurrentLocation) {
                    Button(onClick = { useCurrentLocation = true }, modifier = Modifier.weight(1f)) {
                        Text("Aktueller Standort")
                    }
                    OutlinedButton(onClick = { useCurrentLocation = false }, modifier = Modifier.weight(1f)) {
                        Text("Heimat-Stall")
                    }
                } else {
                    OutlinedButton(onClick = { useCurrentLocation = true }, modifier = Modifier.weight(1f)) {
                        Text("Aktueller Standort")
                    }
                    Button(onClick = { useCurrentLocation = false }, modifier = Modifier.weight(1f)) {
                        Text("Heimat-Stall")
                    }
                }
            }
        }

        val homePoint = rideState.homeStable?.toGeoPoint() ?: GeoPoint(MockData.CENTER_LAT, MockData.CENTER_LON, 0L)
        val rawCenter = if (useCurrentLocation && rideState.ownPosition != null) {
            rideState.ownPosition!!
        } else {
            homePoint
        }
        val snappedLat = kotlin.math.round(rawCenter.lat * 200.0) / 200.0
        val snappedLon = kotlin.math.round(rawCenter.lon * 200.0) / 200.0
        val startCenter = remember(snappedLat, snappedLon) { GeoPoint(snappedLat, snappedLon, 0L) }
        val baseLoops = remember(startCenter.lat, startCenter.lon, horse.id, horse.hasLaminitisHistory, horse.isYoung, distance) {
            RouteGenerator.generateLoops(startCenter, horse, distance)
        }
        var loops by remember(baseLoops) { mutableStateOf(baseLoops) }
        var routingOnTrails by remember(baseLoops) { mutableStateOf(false) }
        LaunchedEffect(baseLoops) {
            routingOnTrails = true
            loops = TrailSnapRouter.snapLoopsToTrails(startCenter, baseLoops)
            routingOnTrails = false
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Stallwechsel-Rundkurse (${distance.toInt()} km)", style = MaterialTheme.typography.titleMedium)
            StatusBadge(text = if (routingOnTrails) "Lädt Wege…" else "OSM-Wege")
        }

        loops.forEach { loop ->
            SectionCard(modifier = Modifier.clickable { onChooseGeneratedRoute(loop) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(loop.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusBadge(text = "${"%.1f".format(loop.actualKm)} km")
                }
                RouteTrackThumbnail(points = loop.points, height = 96.dp)
                Text(loop.surfaceHint, style = MaterialTheme.typography.bodySmall)
                Text(
                    loop.suitableNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Antippen: auf der Karte ansehen (Navigation startet erst manuell)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Dynamically loaded regional riding & hiking trails (OSM Overpass + local offline cache)
        val regionalTrails = remember(rideState.regionalTrails, startCenter.lat, startCenter.lon, distance) {
            val fromState = rideState.regionalTrails.filter { trail ->
                val p = trail.points.firstOrNull() ?: return@filter false
                RegionGeo.distanceKm(startCenter.lat, startCenter.lon, p.lat, p.lon) <= RegionGeo.NEARBY_RADIUS_KM
            }
            if (fromState.isNotEmpty()) {
                fromState.sortedBy { kotlin.math.abs(it.lengthKm - distance) }.take(8)
            } else {
                // Fallback to bundled trails only if within 30 km (never show distant regions!)
                RouteCatalog.withinRadiusKm(context, startCenter, maxRadiusKm = RegionGeo.NEARBY_RADIUS_KM)
                    .sortedBy { (info, _) -> kotlin.math.abs(info.lengthKm - distance) }
                    .take(5)
                    .map { (info, _) ->
                        RegionalTrail(
                            id = "catalog-${info.id}",
                            name = info.name,
                            kind = "hiking",
                            lengthKm = info.lengthKm,
                            surfaceSummary = RouteCatalog.surfaceSummaryGerman(context, info),
                            points = runCatching { RouteCatalog.load(context, info) }.getOrDefault(emptyList()),
                            offlineSaved = false,
                        )
                    }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Reit- & Wanderwege im 30-km-Umkreis", style = MaterialTheme.typography.titleMedium)
            if (regionalTrails.any { it.offlineSaved }) {
                StatusBadge(text = "Offline")
            }
        }
        if (regionalTrails.isEmpty()) {
            SectionCard(
                title = "Noch keine regionalen Wege geladen",
                subtitle = "Tippe oben auf „Aktualisieren“ oder „Hier als Stall setzen“, um echte Reit- & Wanderwege für diesen Standort zu laden.",
                icon = Icons.Filled.CloudDownload,
            ) {}
        } else {
            regionalTrails.forEach { trail ->
                val awayKm = trail.points.firstOrNull()?.let { p ->
                    RegionGeo.distanceKm(startCenter.lat, startCenter.lon, p.lat, p.lon)
                } ?: 0.0
                SectionCard(
                    modifier = Modifier.clickable {
                        if (trail.id.startsWith("catalog-")) {
                            onChooseCatalogRoute(trail.id.removePrefix("catalog-"))
                        } else {
                            onChooseGeneratedRoute(
                                GeneratedLoop(
                                    id = trail.id,
                                    name = trail.name,
                                    targetKm = trail.lengthKm,
                                    actualKm = trail.lengthKm,
                                    surfaceHint = trail.surfaceSummary,
                                    suitableNote = if (trail.offlineSaved) "Offline gespeichert" else "Dynamisch aus OpenStreetMap geladen",
                                    points = trail.points,
                                ),
                            )
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(trail.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusBadge(text = "${"%.1f".format(trail.lengthKm)} km")
                    }
                    RouteTrackThumbnail(points = trail.points, height = 96.dp)
                    Text(
                        "${trail.surfaceSummary} · ${"%.1f".format(awayKm)} km entfernt",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Antippen: auf der Karte ansehen",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Rider's own saved rides are NEVER deleted when switching regions
        val visibleRides = sharedRides.filter { it.visibility != "private" }
        if (visibleRides.isNotEmpty()) {
            Text("Meine Ritte als Route", style = MaterialTheme.typography.titleMedium)
            visibleRides.forEach { ride ->
                LaunchedEffect(ride.id) { sharedRidesViewModel.ensureTrackLoaded(ride.id) }
                SectionCard(modifier = Modifier.clickable { onChooseRide(ride.id) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            ride.name.ifBlank { "Ritt ${ride.id.take(6)}" },
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        StatusBadge(text = "${"%.1f".format(ride.distanceMeters / 1000.0)} km")
                    }
                    RouteTrackThumbnail(
                        points = rideTracks[ride.id].orEmpty(),
                        height = 92.dp,
                        colorBySpeed = true,
                    )
                    Text(
                        "Antippen: auf der Karte ansehen",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Combine cached regional community routes + live Firestore routes within 30 km
        val nearbyCommunity = remember(rideState.regionalCommunityRoutes, liveCommunityRoutes, startCenter.lat, startCenter.lon) {
            val all = (rideState.regionalCommunityRoutes + liveCommunityRoutes).distinctBy { it.id }
            all.filter { comm ->
                val start = comm.points.firstOrNull() ?: return@filter false
                RegionGeo.distanceKm(startCenter.lat, startCenter.lon, start.lat, start.lon) <= RegionGeo.NEARBY_RADIUS_KM
            }
        }
        if (nearbyCommunity.isNotEmpty()) {
            Text("Community-Routen im 30-km-Umkreis (${nearbyCommunity.size})", style = MaterialTheme.typography.titleMedium)
            nearbyCommunity.forEach { comm ->
                val actualKm = comm.distanceMeters / 1000.0
                SectionCard(
                    modifier = Modifier.clickable {
                        onChooseGeneratedRoute(
                            GeneratedLoop(
                                id = comm.id,
                                name = comm.name,
                                targetKm = actualKm,
                                actualKm = actualKm,
                                surfaceHint = "Von ${comm.authorLabel} geteilt",
                                suitableNote = "Community-Route aus deiner Umgebung",
                                points = comm.points,
                            ),
                        )
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(comm.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusBadge(text = "${"%.1f".format(actualKm)} km")
                    }
                    RouteTrackThumbnail(points = comm.points, height = 92.dp)
                    Text("Geteilt von ${comm.authorLabel}", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            SectionCard(
                title = "Keine Community-Routen im 30-km-Umkreis",
                subtitle = "Öffentliche Ritte anderer Reiter in dieser Region erscheinen hier automatisch nach Bestätigung.",
                icon = Icons.Filled.Explore,
            ) {}
        }
    }
}

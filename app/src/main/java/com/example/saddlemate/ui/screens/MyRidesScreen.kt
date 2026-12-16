package com.example.saddlemate.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.saddlemate.data.local.RideEntity
import com.example.saddlemate.domain.GeoPoint
import com.example.saddlemate.ui.components.MetricPill
import com.example.saddlemate.ui.components.RouteTrackThumbnail
import com.example.saddlemate.ui.components.ScreenHeroHeader
import com.example.saddlemate.ui.components.SectionCard
import com.example.saddlemate.ui.components.StatusBadge
import com.example.saddlemate.ui.icons.HorseIcons
import com.example.saddlemate.ui.viewmodels.MyRidesViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** List of all stored rides with vector route miniature previews, calories & quick actions. */
@Composable
fun MyRidesScreen(
    viewModel: MyRidesViewModel = hiltViewModel(),
    onOpenRide: (String) -> Unit,
    onShowOnMap: (String) -> Unit = {},
) {
    val rides by viewModel.rides.collectAsState(initial = emptyList())
    val rideTracks by viewModel.rideTracks.collectAsState()
    var editing by remember { mutableStateOf<RideEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<RideEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeroHeader(
            title = "Meine Ritte",
            subtitle = "Streckenverlauf, Tempo & verbrannte Kalorien auf einen Blick",
            icon = HorseIcons.HorseShoe,
            badge = "${rides.size} Ritte",
        )

        if (rides.isEmpty()) {
            SectionCard(
                title = "Noch keine Ritte gespeichert",
                subtitle = "Starte deinen ersten Ausritt über die Karte oder das Cockpit.",
            ) {}
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(rides, key = { it.id }) { ride ->
                    LaunchedEffect(ride.id) { viewModel.ensureTrackLoaded(ride.id) }
                    RideRow(
                        ride = ride,
                        track = rideTracks[ride.id].orEmpty(),
                        onClick = { onOpenRide(ride.id) },
                        onShowOnMap = { onShowOnMap(ride.id) },
                        onEdit = { editing = ride },
                        onDelete = { confirmDelete = ride },
                    )
                }
            }
        }
    }

    editing?.let { ride ->
        RideRenameDialog(
            ride = ride,
            onDismiss = { editing = null },
            onSave = { name, note, vis ->
                viewModel.rename(ride.id, name, note)
                viewModel.setVisibility(ride.id, vis)
                editing = null
            },
        )
    }

    confirmDelete?.let { ride ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Ritt löschen?") },
            text = { Text("Der Ritt mit Weg und Ereignissen wird endgültig gelöscht.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.delete(ride.id)
                    confirmDelete = null
                }) { Text("Löschen") }
            },
            dismissButton = { OutlinedButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } },
        )
    }
}

/** Shows the ride's name, or its date when it has none. */
private fun RideEntity.displayName(): String =
    name.ifBlank { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(startedAtMillis)) }

@Composable
private fun RideRow(
    ride: RideEntity,
    track: List<GeoPoint>,
    onClick: () -> Unit,
    onShowOnMap: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateText = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY).format(Date(ride.startedAtMillis))
    SectionCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(ride.displayName(), style = MaterialTheme.typography.titleMedium)
                Text(
                    dateText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge(
                text = if (ride.visibility == "public") "Öffentlich" else "Privat",
                containerColor = if (ride.visibility == "public") {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (ride.visibility == "public") {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        // Miniature route preview thumbnail coloured by riding speed
        RouteTrackThumbnail(
            points = track,
            height = 112.dp,
            colorBySpeed = true,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(
                label = "Strecke",
                value = "${"%.2f".format(ride.distanceMeters / 1000)} km",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Ø Tempo",
                value = "${"%.1f".format(ride.averageSpeedKmh)} km/h",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Kalorien",
                value = if (ride.riderCalories > 0) "${ride.riderCalories} kcal" else "—",
                modifier = Modifier.weight(1f),
            )
        }

        if (ride.note.isNotBlank()) {
            Text(
                ride.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onShowOnMap, modifier = Modifier.weight(1f)) { Text("Karte") }
            OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) { Text("Bearbeiten") }
            OutlinedButton(onClick = onDelete) { Text("Löschen") }
        }
    }
}

@Composable
private fun RideRenameDialog(
    ride: RideEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(ride.name) }
    var note by remember { mutableStateOf(ride.note) }
    var visibility by remember { mutableStateOf(ride.visibility) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ritt bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") })
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Notiz") })
                Text("Sichtbarkeit", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = visibility == "public",
                        onClick = { visibility = "public" },
                        label = { Text("Öffentlich") },
                    )
                    FilterChip(
                        selected = visibility == "private",
                        onClick = { visibility = "private" },
                        label = { Text("Privat") },
                    )
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(name, note, visibility) }) { Text("Speichern") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

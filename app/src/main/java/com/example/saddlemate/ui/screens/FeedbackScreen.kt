package com.example.saddlemate.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.saddlemate.data.local.RideEventEntity
import com.example.saddlemate.domain.MarkIcon
import com.example.saddlemate.ui.components.ScreenHeroHeader
import com.example.saddlemate.ui.components.SectionCard
import com.example.saddlemate.ui.components.StatusBadge
import com.example.saddlemate.ui.map.markIconVector
import com.example.saddlemate.ui.viewmodels.FeedbackViewModel
import com.example.saddlemate.ui.viewmodels.RideViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FeedbackScreen(
    viewModel: FeedbackViewModel = hiltViewModel(),
    rideViewModel: RideViewModel = rideViewModelShared(),
) {
    val state by viewModel.state.collectAsState()
    val rideState by rideViewModel.state.collectAsState()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<RideEventEntity?>(null) }
    var confirmDelete by remember { mutableStateOf<RideEventEntity?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    // Saved pins are announced by voice as well as shown on screen.
    SideEffect {
        viewModel.onSaved = { msg -> rideViewModel.announce(msg) }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted: Boolean ->
        if (granted) viewModel.startRecording()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeroHeader(
            title = "Feedback & Pins",
            subtitle = "Sprach-Pins auf der Strecke und Wünsche für die App",
            icon = Icons.Filled.Feedback,
            badge = if (state.online) "Online" else "Offline",
        )

        // General app feedback & feature wishes (stored directly in local DB + Cloud Firestore).
        var wishDraft by remember { mutableStateOf("") }
        val hasMicForWish by rememberUpdatedState(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
        SectionCard(
            title = "App-Feedback & Wünsche",
            subtitle = "Ideen, Verbesserungen oder Fehler werden automatisch in Firestore gespeichert.",
            icon = Icons.Filled.Feedback,
        ) {
            OutlinedTextField(
                value = wishDraft,
                onValueChange = { wishDraft = it },
                label = { Text("Feedback oder Wunsch eintippen") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.addWish(wishDraft)
                        wishDraft = ""
                    },
                    enabled = wishDraft.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Senden") }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    if (!hasMicForWish) {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        return@detectTapGestures
                                    }
                                    viewModel.startWishRecording()
                                    tryAwaitRelease()
                                    viewModel.stopWishRecording()
                                },
                            )
                        },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            if (state.wishRecording) " Loslassen …" else " Gedrückt halten & sprechen",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            state.wishMessage?.let {
                StatusBadge(
                    text = it,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        // GPS Voice Pin recorder
        SectionCard(
            title = "GPS Sprach-Pin",
            subtitle = if (state.online) {
                "Gedrückt halten zum Sprechen – wird direkt an deiner GPS-Position gespeichert."
            } else {
                "Offline-Modus: Spracherkennung läuft lokal auf dem Gerät und synchronisiert später."
            },
            icon = Icons.Filled.Mic,
        ) {
            val currentFix by rememberUpdatedState(rideState.trail.lastOrNull() ?: rideState.ownPosition)
            val currentHorse by rememberUpdatedState(state.activeHorseId)
            val hasMic by rememberUpdatedState(
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                if (!hasMic) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    return@detectTapGestures
                                }
                                viewModel.startRecording()
                                tryAwaitRelease()
                                viewModel.stopRecording(
                                    fix = currentFix,
                                    horseId = currentHorse,
                                    nowMillis = System.currentTimeMillis(),
                                )
                            },
                        )
                    },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                    Text(
                        if (state.recording) " Loslassen zum Speichern" else " Gedrückt halten zum Sprechen",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }

            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (state.waiting.isNotEmpty()) {
            SectionCard(
                title = "Wartet auf Sprachumwandlung (${state.waiting.size})",
                subtitle = "Wird automatisch nachgeholt.",
            ) {
                val fmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)
                state.waiting.forEach { pin ->
                    Text("Aufgenommen ${fmt.format(Date(pin.timeMillis))} · ${pin.status}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (state.pins.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sprach-Pins (${state.pins.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { confirmDeleteAll = true }) { Text("Alle löschen") }
            }
            val fmt = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY)
            state.pins.forEach { pin ->
                SectionCard {
                    Text(pin.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Gesprochen ${fmt.format(Date(pin.timeMillis))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = pin }) { Text("Bearbeiten") }
                        OutlinedButton(onClick = { confirmDelete = pin }) { Text("Löschen") }
                    }
                }
            }
        }

        if (state.routeMarks.isNotEmpty()) {
            Text(
                "Karten-Markierungen (${state.routeMarks.size})",
                style = MaterialTheme.typography.titleMedium,
            )
            state.routeMarks.forEach { item ->
                val iconInfo = MarkIcon.forKey(item.event.type)
                SectionCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = markIconVector(iconInfo),
                            contentDescription = item.event.label,
                            tint = Color(iconInfo.colorHex.toColorInt()),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.event.label, style = MaterialTheme.typography.bodyLarge)
                            val distText = item.alongMeters?.let { m ->
                                if (m >= 1000.0) "Bei ${"%.1f".format(m / 1000.0)} km auf der Route"
                                else "Bei ${m.toInt()} m auf der Route"
                            } ?: "Karten-Markierung"
                            Text(
                                distText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = item.event }) { Text("Bearbeiten") }
                        OutlinedButton(onClick = { confirmDelete = item.event }) { Text("Löschen") }
                    }
                }
            }
        }

        // Compact automatic cloud status card
        SectionCard(
            title = "Cloud-Synchronisierung",
            subtitle = "Pins und Feedback landen automatisch in Firebase (saddlemate-db).",
            icon = Icons.Filled.CloudDone,
        ) {
            state.syncStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    editing?.let { pin ->
        PinEditDialog(
            pin = pin,
            onDismiss = { editing = null },
            onSave = { text ->
                viewModel.editPin(pin, text)
                editing = null
            },
        )
    }

    confirmDelete?.let { pin ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Pin löschen?") },
            text = { Text("\"${pin.label}\" wird lokal und in der Cloud gelöscht.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deletePin(pin)
                    confirmDelete = null
                }) { Text("Löschen") }
            },
            dismissButton = { OutlinedButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Alle Sprach-Pins löschen?") },
            text = { Text("Alle gespeicherten Sprach-Pins werden lokal und in der Cloud gelöscht.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteAllPins()
                    confirmDeleteAll = false
                }) { Text("Alle löschen") }
            },
            dismissButton = { OutlinedButton(onClick = { confirmDeleteAll = false }) { Text("Abbrechen") } },
        )
    }
}

/** Dialog to change the text of a stored voice pin. */
@Composable
private fun PinEditDialog(pin: RideEventEntity, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(pin.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pin bearbeiten") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Text des Pins") },
            )
        },
        confirmButton = { Button(onClick = { onSave(text) }) { Text("Speichern") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

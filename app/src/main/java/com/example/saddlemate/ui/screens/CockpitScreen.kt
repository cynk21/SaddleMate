package com.example.saddlemate.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.saddlemate.domain.CanterStretch
import com.example.saddlemate.domain.Elevation
import com.example.saddlemate.domain.FallAlarm
import com.example.saddlemate.domain.Gait
import com.example.saddlemate.domain.GaitSymmetryTracker
import com.example.saddlemate.domain.RadarAlert
import com.example.saddlemate.domain.RelativeSide
import com.example.saddlemate.domain.VitalMonitor
import com.example.saddlemate.sensors.VoicePinRecognizer
import com.example.saddlemate.ui.components.MetricPill
import com.example.saddlemate.ui.components.ScreenHeroHeader
import com.example.saddlemate.ui.components.SectionCard
import com.example.saddlemate.ui.components.StatusBadge
import com.example.saddlemate.ui.viewmodels.CockpitState
import com.example.saddlemate.ui.viewmodels.RideViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Composable
fun CockpitScreen(
    viewModel: RideViewModel = rideViewModelShared(),
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var needsPermission by remember { mutableStateOf(false) }
    var askBackground by remember { mutableStateOf(false) }
    var pendingStartPaused by remember { mutableStateOf(false) }
    val backgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _: Boolean ->
        state.horse?.id?.let { viewModel.start(it, startPaused = pendingStartPaused) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted: Map<String, Boolean> ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            askBackground = true
        } else {
            needsPermission = true
        }
    }
    LaunchedEffect(askBackground) {
        if (askBackground) {
            askBackground = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else {
                state.horse?.id?.let { viewModel.start(it, startPaused = pendingStartPaused) }
            }
        }
    }

    val startWithPermission: (Boolean) -> Unit = { startPaused ->
        pendingStartPaused = startPaused
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            state.horse?.id?.let { viewModel.start(it, startPaused = startPaused) }
        } else {
            val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            permissionLauncher.launch(permissions)
        }
    }

    // Hands-free voice cancel during Fall Alarm countdown ("Alles gut" / "Abbrechen" / "Okay")
    val fallVoiceRecognizer = remember { VoicePinRecognizer(context) }
    DisposableEffect(Unit) {
        onDispose { fallVoiceRecognizer.release() }
    }
    val startFallVoiceCheck = {
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            viewModel.setFallVoiceListening(true)
            fallVoiceRecognizer.listenOnce(
                onResult = { spoken ->
                    viewModel.setFallVoiceListening(false)
                    viewModel.handleFallVoiceTranscript(spoken)
                },
                onError = {
                    viewModel.setFallVoiceListening(false)
                },
            )
        }
    }

    LaunchedEffect(state.fallState) {
        if (state.fallState == FallAlarm.State.COUNTING) {
            delay(2_800.milliseconds)
            if (viewModel.state.value.fallState == FallAlarm.State.COUNTING) {
                startFallVoiceCheck()
            }
        }
    }

    CockpitContent(
        state = state,
        needsPermission = needsPermission,
        onStart = { startWithPermission(false) },
        onPreparePaused = { startWithPermission(true) },
        onTogglePause = viewModel::togglePause,
        onStop = viewModel::stop,
        onStartDemo = viewModel::startDemoSimulation,
        onTestFall = { viewModel.triggerFallAlert(fromTestButton = true) },
        onCancelFall = { viewModel.cancelFallAlert(byVoice = false) },
        onListenFallVoice = startFallVoiceCheck,
        onDismissFall = viewModel::dismissFallResult,
        onAskQuestion = viewModel::askRiderQuestion,
        onSaveCanterStretch = viewModel::saveCanterStretchMark,
        onConnectBle = viewModel::connectBleHeartRate,
        onDummyBle = viewModel::startDummyBleHeartRate,
        onDisconnectBle = viewModel::disconnectBleHeartRate,
        onSaveRecoveryPulse = viewModel::recordVetGateRecoveryBpm,
    )
}

@Composable
fun CockpitContent(
    state: CockpitState,
    needsPermission: Boolean = false,
    onStart: () -> Unit,
    onPreparePaused: () -> Unit = {},
    onTogglePause: () -> Unit = {},
    onStop: () -> Unit,
    onStartDemo: () -> Unit = {},
    onTestFall: () -> Unit = {},
    onCancelFall: () -> Unit = {},
    onListenFallVoice: () -> Unit = {},
    onDismissFall: () -> Unit = {},
    onAskQuestion: (String) -> Unit = {},
    onSaveCanterStretch: (CanterStretch) -> Unit = {},
    onConnectBle: () -> Unit = {},
    onDummyBle: () -> Unit = {},
    onDisconnectBle: () -> Unit = {},
    onSaveRecoveryPulse: (Int) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeroHeader(
            title = "Ritt-Cockpit",
            subtitle = state.horse?.let { "Aktives Pferd: ${it.name}" } ?: "Bereit für deinen Ausritt",
            icon = Icons.AutoMirrored.Filled.DirectionsRun,
            badge = when {
                state.running && state.paused -> "Pausiert"
                state.running -> "Aktiv"
                else -> "Bereit"
            },
        )

        state.bannerMessage?.let { msg ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = msg,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        // Primary control bar right at the top for thumb reach in the saddle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.running) {
                Button(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(if (state.paused) "Messung starten" else "Pause")
                }
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(if (state.isSimulating) "Demo beenden" else "Ritt beenden")
                }
            } else {
                Button(
                    onClick = onStart,
                    modifier = Modifier.weight(1.2f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Ritt starten") }
                OutlinedButton(
                    onClick = onPreparePaused,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Vorbereiten") }
                OutlinedButton(
                    onClick = onStartDemo,
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Demo") }
            }
        }

        if (needsPermission) {
            SectionCard(
                title = "Standort benötigt",
                subtitle = "Ohne Standort-Erlaubnis kann der Ritt nicht aufgezeichnet werden.",
                icon = Icons.Filled.Warning,
            ) {}
        }

        SpeedHeroCard(state)
        RouteProgressCard(state)
        RadarCard(state.radar)
        WelfareCard(state)
        HeartRateCard(
            state = state,
            onConnectBle = onConnectBle,
            onDummyBle = onDummyBle,
            onDisconnectBle = onDisconnectBle,
            onSaveRecoveryPulse = onSaveRecoveryPulse,
        )

        // Hands-free Rider Q&A + Fall Protection controls
        SectionCard(
            title = "Sprach-Assistent & Schutzengel",
            subtitle = "Schnelle Sprachauskunft & Sturz-Überwachung",
            icon = Icons.Filled.RecordVoiceOver,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onAskQuestion("Ist das Pferd warmgeritten?") },
                ) { Text("Warm-up?", style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onAskQuestion("Wie weit noch bis zum Ziel?") },
                ) { Text("Wie weit?", style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { onAskQuestion("Wie ist der Takt?") },
                ) { Text("Takt?", style = MaterialTheme.typography.labelSmall) }
            }
            state.lastQaAnswer?.let { ans ->
                Text(ans, style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onTestFall) { Text("Sturz-Schutzengel testen (Dummy)") }
        }

        if (state.detectedCanterStretches.isNotEmpty() && !state.running) {
            SectionCard(
                title = "Neue Galoppstrecke erkannt!",
                subtitle = "Markiere sie direkt auf der Karte.",
            ) {
                state.detectedCanterStretches.forEach { stretch ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${stretch.lengthMeters.toInt()} m Galopp")
                        Button(onClick = { onSaveCanterStretch(stretch) }) {
                            Text("Speichern")
                        }
                    }
                }
            }
        }

        state.lastSummary?.let { summary ->
            SectionCard(
                title = "Letzter Ritt",
                subtitle = "Zusammenfassung",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricPill(
                        label = "Distanz",
                        value = "${"%.2f".format(summary.distanceMeters / 1000)} km",
                        modifier = Modifier.weight(1f),
                    )
                    MetricPill(
                        label = "Ø Tempo",
                        value = "${"%.1f".format(summary.averageSpeedKmh)} km/h",
                        modifier = Modifier.weight(1f),
                    )
                    MetricPill(
                        label = "Kalorien",
                        value = "${state.calories.riderKcal} kcal",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (summary.elevation != Elevation.NONE) {
                    Text(
                        "Höhenmeter: ca. ${"%.0f".format(summary.elevation.ascentM)} m auf · ${"%.0f".format(summary.elevation.descentM)} m ab",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    FallAlertOverlay(
        state = state,
        onCancel = onCancelFall,
        onListenVoice = onListenFallVoice,
        onDismissResult = onDismissFall,
    )
}

@Composable
private fun SpeedHeroCard(state: CockpitState) {
    val secondary = MaterialTheme.colorScheme.secondary
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 3.dp,
    ) {
        Box(
            modifier = Modifier
                .background(Brush.linearGradient(listOf(secondary, primary)))
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "${"%.1f".format(state.currentSpeedKmh)} km/h",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Gangart: ${state.gait.toGerman()}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                    StatusBadge(
                        text = if (state.paused) "Pause" else state.gait.toGerman(),
                        containerColor = Color.White.copy(alpha = 0.2f),
                        contentColor = Color.White,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricPill(
                        label = "Strecke",
                        value = "${"%.2f".format(state.distanceMeters / 1000.0)} km",
                        modifier = Modifier.weight(1f),
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    )
                    MetricPill(
                        label = "Zeit",
                        value = "${state.elapsedSec / 60}:${"%02d".format(state.elapsedSec % 60)}",
                        modifier = Modifier.weight(1f),
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricPill(
                        label = "Reiter kcal",
                        value = "${state.calories.riderKcal} kcal",
                        modifier = Modifier.weight(1f),
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    )
                    MetricPill(
                        label = "Pferd kcal",
                        value = "${state.calories.horseKcal} kcal",
                        modifier = Modifier.weight(1f),
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteProgressCard(state: CockpitState) {
    if (state.routeLengthMeters <= 0.0) return
    val doneKm = state.distanceMeters / 1000
    val totalKm = state.routeLengthMeters / 1000
    SectionCard(
        title = state.shownRouteName ?: "Aktive Route",
        subtitle = "${"%.2f".format(doneKm)} km von ${"%.2f".format(totalKm)} km",
        icon = Icons.Filled.Route,
    ) {
        LinearProgressIndicator(
            progress = { state.routeProgress.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RadarCard(alerts: List<RadarAlert>) {
    SectionCard(
        title = "Gefahrenradar",
        subtitle = if (alerts.isEmpty()) "Freie Bahn – keine Gefahr in Reichweite" else "${alerts.size} Hinweis(e) voraus",
        icon = Icons.Filled.Warning,
    ) {
        alerts.forEach { alert ->
            Text(
                "${alert.hazard.label}: ${alert.distanceMeters.toInt()} m ${alert.side.toGerman()}",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun WelfareCard(state: CockpitState) {
    val score = state.welfare?.score ?: 100
    val warmupProgress = (state.warmupMinutes / state.requiredWarmupMinutes).toFloat().coerceIn(0f, 1f)
    SectionCard(
        title = "Tierwohl-Wächter · $score / 100",
        subtitle = "Warm-up ${state.warmupMinutes.toInt()} / ${state.requiredWarmupMinutes.toInt()} Min. Schritt",
        icon = Icons.Filled.HealthAndSafety,
    ) {
        LinearProgressIndicator(progress = { score / 100f }, modifier = Modifier.fillMaxWidth())
        LinearProgressIndicator(progress = { warmupProgress }, modifier = Modifier.fillMaxWidth())
        if (state.cooldownNeededMinutes > 0.5) {
            Text(
                "Cool-down empfohlen: noch ${state.cooldownNeededMinutes.toInt()} Min. Schritt",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val symText = if (state.trotSymmetryPct < GaitSymmetryTracker.WARN_THRESHOLD_PCT) {
            "Trab-Takt: ${state.trotSymmetryPct.toInt()}% (Hufe / Steine prüfen!)"
        } else {
            "Trab-Takt-Symmetrie: ${state.trotSymmetryPct.toInt()}%"
        }
        Text(symText, style = MaterialTheme.typography.bodySmall)
        state.surfaceWarning?.let { Text("⚠ $it", color = MaterialTheme.colorScheme.tertiary) }
        state.welfare?.warnings?.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun HeartRateCard(
    state: CockpitState,
    onConnectBle: () -> Unit,
    onDummyBle: () -> Unit,
    onDisconnectBle: () -> Unit,
    onSaveRecoveryPulse: (Int) -> Unit,
) {
    val ble = state.bleHr
    val context = LocalContext.current
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) onConnectBle()
    }
    SectionCard(
        title = "Pferde-Puls & Vet-Gate",
        subtitle = if (ble.bpm != null) VitalMonitor.zoneLabel(ble.bpm) else ble.status,
        icon = Icons.Filled.Favorite,
    ) {
        if (state.avgHorseHrBpm > 0) {
            Text(
                "Ritt Ø ${state.avgHorseHrBpm} bpm · Max ${state.maxHorseHrBpm} bpm",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (state.recoveryHr2MinBpm > 0) {
            val ok = VitalMonitor.isVetGatePassed(state.recoveryHr2MinBpm)
            Text(
                "Vet-Gate Erholung (2 Min.): ${state.recoveryHr2MinBpm} bpm → " +
                    if (ok) "BESTANDEN (< ${VitalMonitor.VET_GATE_PASS_BPM} bpm)" else "NOCH ERHÖHT",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ble.connected) {
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val hasScan = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.BLUETOOTH_SCAN,
                            ) == PackageManager.PERMISSION_GRANTED
                            val hasConnect = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.BLUETOOTH_CONNECT,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasScan && hasConnect) {
                                onConnectBle()
                            } else {
                                blePermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.BLUETOOTH_SCAN,
                                        Manifest.permission.BLUETOOTH_CONNECT,
                                    ),
                                )
                            }
                        } else {
                            onConnectBle()
                        }
                    },
                ) { Text("BLE-Gurt") }
                OutlinedButton(onClick = onDummyBle) { Text("Test-Gurt") }
            } else {
                OutlinedButton(onClick = onDisconnectBle) { Text("Trennen") }
                ble.bpm?.let { currentBpm ->
                    OutlinedButton(onClick = { onSaveRecoveryPulse(currentBpm) }) {
                        Text("Als Vet-Gate")
                    }
                }
            }
        }
    }
}

@Composable
private fun FallAlertOverlay(
    state: CockpitState,
    onCancel: () -> Unit,
    onListenVoice: () -> Unit,
    onDismissResult: () -> Unit,
) {
    when (state.fallState) {
        FallAlarm.State.COUNTING -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Sturz erkannt! (${state.fallRemainingSec} s)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Sage „Alles gut“ / „Abbrechen“ oder tippe unten – der Ritt läuft nach Entschärfung normal weiter.",
                        )
                        if (state.fallVoiceListening) {
                            Text("Mikrofon hört zu („Alles gut“)…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onCancel,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    ) { Text("Alles gut (Entschärfen)") }
                },
                dismissButton = {
                    OutlinedButton(onClick = onListenVoice) { Text("Per Sprache entschärfen") }
                },
            )
        }
        FallAlarm.State.SOS_TRIGGERED -> {
            AlertDialog(
                onDismissRequest = onDismissResult,
                title = { Text("Dummy-Notruf ausgelöst") },
                text = { Text(state.fallMessage ?: "Simulierte Standort-SMS gesendet.") },
                confirmButton = { Button(onClick = onDismissResult) { Text("OK") } },
            )
        }
        else -> Unit
    }
}

private fun Gait.toGerman() = when (this) {
    Gait.STANDSTILL -> "Stand"
    Gait.WALK -> "Schritt"
    Gait.TROT -> "Trab"
    Gait.CANTER -> "Galopp (langsam)"
    Gait.GALLOP -> "Galopp"
}

private fun RelativeSide.toGerman() = when (this) {
    RelativeSide.AHEAD -> "geradeaus"
    RelativeSide.LEFT -> "links"
    RelativeSide.RIGHT -> "rechts"
}

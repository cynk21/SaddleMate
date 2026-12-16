package com.example.saddlemate.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContactEmergency
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.domain.RiderProfile
import com.example.saddlemate.domain.RiskLevel
import com.example.saddlemate.domain.VitalMonitor
import com.example.saddlemate.domain.WeatherShield
import com.example.saddlemate.domain.WeatherShieldReport
import com.example.saddlemate.ui.components.MetricPill
import com.example.saddlemate.ui.components.ScreenHeroHeader
import com.example.saddlemate.ui.components.SectionCard
import com.example.saddlemate.ui.components.StatusBadge
import com.example.saddlemate.ui.icons.HorseIcons
import com.example.saddlemate.ui.viewmodels.HorseUiState
import com.example.saddlemate.ui.viewmodels.HorseViewModel
import com.example.saddlemate.ui.viewmodels.RideViewModel
import com.example.saddlemate.ui.viewmodels.WeatherUiState
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

@Composable
fun WelfareScreen(
    viewModel: HorseViewModel = hiltViewModel(),
    rideViewModel: RideViewModel = rideViewModelShared(),
) {
    val state by viewModel.uiState.collectAsState()
    val rideState by rideViewModel.state.collectAsState()
    val ownPos = rideState.ownPosition

    // Automatically refresh live weather once GPS lock arrives
    LaunchedEffect(ownPos?.lat?.let { kotlin.math.round(it * 20.0) }, ownPos?.lon?.let { kotlin.math.round(it * 20.0) }) {
        if (ownPos != null) {
            viewModel.refreshWeather(ownPos.lat, ownPos.lon, "Aktueller Standort")
        }
    }

    WelfareContent(
        state = state,
        onSelect = viewModel::select,
        onSave = viewModel::save,
        onDelete = viewModel::delete,
        onSaveRider = viewModel::saveRiderProfile,
        onSaveEmergency = viewModel::saveEmergencyContact,
        onSignInEmail = viewModel::signInWithEmail,
        onRegisterEmail = viewModel::registerOrLinkEmail,
        onSignOut = viewModel::signOut,
        onSelectVoice = viewModel::selectVoice,
        onRefreshWeather = {
            if (ownPos != null) {
                viewModel.refreshWeather(ownPos.lat, ownPos.lon, "Aktueller Standort")
            } else {
                viewModel.refreshWeather()
            }
        },
        onAdjustWeather = viewModel::adjustWeatherManual,
    )
}

@Composable
fun WelfareContent(
    state: HorseUiState,
    onSelect: (String) -> Unit,
    onSave: (Horse) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onSaveRider: (RiderProfile) -> Unit = {},
    onSaveEmergency: (String, String) -> Unit = { _, _ -> },
    onSignInEmail: (String, String) -> Unit = { _, _ -> },
    onRegisterEmail: (String, String) -> Unit = { _, _ -> },
    onSignOut: () -> Unit = {},
    onSelectVoice: (String) -> Unit = {},
    onRefreshWeather: () -> Unit = {},
    onAdjustWeather: (Double, Double, Boolean) -> Unit = { _, _, _ -> },
) {
    var editing by remember { mutableStateOf<Horse?>(null) }
    var addingHorse by remember { mutableStateOf(false) }
    var editingRider by remember { mutableStateOf(false) }
    var editingEmergency by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<Horse?>(null) }

    val activeHorse = state.horses.firstOrNull { it.id == state.activeHorseId } ?: state.horses.firstOrNull()
    val weatherReport = remember(state.weather.conditions, activeHorse?.hasLaminitisHistory) {
        WeatherShield.evaluate(
            state.weather.conditions,
            hasLaminitisHistory = activeHorse?.hasLaminitisHistory == true,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeroHeader(
            title = "Reiter & Pferde",
            subtitle = "BMI & Kalorien-Profil, Pferde-Steckbriefe, Wetter-Ampel & Konto",
            icon = HorseIcons.HorseHead,
            badge = activeHorse?.name,
        )

        RiderProfileCard(
            profile = state.riderProfile,
            onEdit = { editingRider = true },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Pferde-Steckbriefe", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { addingHorse = true }) { Text("+ Pferd") }
        }
        state.horses.forEach { horse ->
            HorseCard(
                horse = horse,
                selected = horse.id == state.activeHorseId,
                onSelect = { onSelect(horse.id) },
                onEdit = { editing = horse },
                onDelete = { confirmDelete = horse },
            )
        }

        WeatherShieldCard(
            weather = state.weather,
            report = weatherReport,
            onRefresh = onRefreshWeather,
            onTempStep = { delta -> onAdjustWeather(delta, 0.0, false) },
            onNightStep = { delta -> onAdjustWeather(0.0, delta, false) },
            onToggleSunny = { onAdjustWeather(0.0, 0.0, true) },
        )

        ManualPulseCounterCard()

        VoicePickerCard(
            voices = state.availableVoices,
            activeVoiceId = state.activeVoiceId,
            onSelect = onSelectVoice,
        )

        EmergencyContactCard(
            name = state.emergencyContact.first,
            phone = state.emergencyContact.second,
            onEdit = { editingEmergency = true },
        )

        FirebaseAccountCard(
            state = state,
            onSignIn = onSignInEmail,
            onRegister = onRegisterEmail,
            onSignOut = onSignOut,
        )
    }

    if (addingHorse) {
        HorseEditDialog(
            horse = Horse(
                id = "horse-${System.currentTimeMillis()}",
                name = "",
                ageYears = 6,
                hasLaminitisHistory = false,
                kmSinceFarrier = 0.0,
                farrierIntervalKm = 500.0,
            ),
            onDismiss = { addingHorse = false },
            onSave = { newHorse ->
                onSave(newHorse)
                onSelect(newHorse.id)
                addingHorse = false
            },
        )
    }

    editing?.let { horse ->
        HorseEditDialog(
            horse = horse,
            onDismiss = { editing = null },
            onSave = { updated ->
                onSave(updated)
                editing = null
            },
        )
    }

    confirmDelete?.let { horse ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("${horse.name} löschen?") },
            text = { Text("Das Pferd und alle seine Ritte werden endgültig gelöscht.") },
            confirmButton = {
                Button(onClick = {
                    onDelete(horse.id)
                    confirmDelete = null
                }) { Text("Löschen") }
            },
            dismissButton = { OutlinedButton(onClick = { confirmDelete = null }) { Text("Abbrechen") } },
        )
    }

    if (editingRider) {
        RiderEditDialog(
            profile = state.riderProfile,
            onDismiss = { editingRider = false },
            onSave = { updated ->
                onSaveRider(updated)
                editingRider = false
            },
        )
    }

    if (editingEmergency) {
        EmergencyEditDialog(
            initialName = state.emergencyContact.first,
            initialPhone = state.emergencyContact.second,
            onDismiss = { editingEmergency = false },
            onSave = { n, p ->
                onSaveEmergency(n, p)
                editingEmergency = false
            },
        )
    }
}

@Composable
private fun RiderProfileCard(profile: RiderProfile, onEdit: () -> Unit) {
    val sexLabel = if (profile.sex == "M") "Reiter" else "Reiterin"
    SectionCard(
        title = profile.name.ifBlank { "$sexLabel-Profil" },
        subtitle = "BMI & Grundumsatz für genaue Kalorienmessung beim Ritt",
        icon = Icons.Filled.Person,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(
                label = "BMI",
                value = if (profile.bmi > 0) "%.1f".format(profile.bmi) else "—",
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            MetricPill(
                label = "Gewicht",
                value = "${profile.weightKg.toInt()} kg",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Größe",
                value = "${profile.heightCm} cm",
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$sexLabel · ${profile.ageYears} J. · ${profile.bmiCategory} · ~${profile.bmrKcalPerDay.toInt()} kcal/Tag",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedButton(onClick = onEdit) { Text("Profil, BMI & Körperdaten bearbeiten") }
    }
}

@Composable
private fun RiderEditDialog(
    profile: RiderProfile,
    onDismiss: () -> Unit,
    onSave: (RiderProfile) -> Unit,
) {
    var name by remember { mutableStateOf(profile.name) }
    var sex by remember { mutableStateOf(profile.sex) }
    var weight by remember { mutableStateOf(profile.weightKg.toInt().toString()) }
    var height by remember { mutableStateOf(profile.heightCm.toString()) }
    var age by remember { mutableStateOf(profile.ageYears.toString()) }

    val w = weight.toDoubleOrNull()
    val h = height.toIntOrNull()
    val a = age.toIntOrNull()
    val previewProfile = if (w != null && h != null && a != null && w > 0 && h > 0) {
        RiderProfile(name, w, h, a, sex)
    } else null
    val valid = w != null && w in 25.0..250.0 && h != null && h in 100..230 && a != null && a in 5..110

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reiter-Profil & BMI") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = sex == "F",
                        onClick = { sex = "F" },
                        label = { Text("Reiterin") },
                    )
                    FilterChip(
                        selected = sex == "M",
                        onClick = { sex = "M" },
                        label = { Text("Reiter") },
                    )
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("Gewicht (kg)") }, singleLine = true)
                OutlinedTextField(value = height, onValueChange = { height = it }, label = { Text("Größe (cm)") }, singleLine = true)
                OutlinedTextField(value = age, onValueChange = { age = it }, label = { Text("Alter (Jahre)") }, singleLine = true)
                previewProfile?.let { p ->
                    Text(
                        "Berechneter BMI: ${"%.1f".format(p.bmi)} (${p.bmiCategory}) · Grundumsatz ~${p.bmrKcalPerDay.toInt()} kcal/Tag",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = { onSave(RiderProfile(name.trim(), w!!, h!!, a!!, sex)) },
            ) { Text("Speichern") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun FirebaseAccountCard(
    state: HorseUiState,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    onSignOut: () -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val user = state.authUser

    SectionCard(
        title = "Cloud-Konto (Handywechsel-Schutz)",
        subtitle = if (!user.isAnonymous && !user.email.isNullOrBlank()) {
            "Fest angemeldet: ${user.email}"
        } else if (user.isSignedIn) {
            "Gast-Sitzung aktiv · jetzt mit E-Mail dauerhaft sichern"
        } else {
            "Nicht angemeldet"
        },
        icon = Icons.Filled.Cloud,
    ) {
        if (!user.isAnonymous && !user.email.isNullOrBlank()) {
            OutlinedButton(onClick = onSignOut, enabled = !state.authBusy) { Text("Abmelden") }
        } else {
            Button(onClick = { showDialog = true }, enabled = !state.authBusy) {
                Text("Mit E-Mail anmelden / sichern")
            }
        }
        state.authMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Firebase-Konto (E-Mail & Passwort)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Bestehendes Konto anmelden oder aktuelle Gast-Daten dauerhaft verknüpfen:",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("E-Mail-Adresse") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Passwort (mind. 6 Zeichen)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            onSignIn(email, password)
                            showDialog = false
                        },
                    ) { Text("Anmelden") }
                    Button(
                        onClick = {
                            onRegister(email, password)
                            showDialog = false
                        },
                    ) { Text("Neu / Verknüpfen") }
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showDialog = false }) { Text("Abbrechen") }
            },
        )
    }
}

@Composable
private fun VoicePickerCard(
    voices: List<com.example.saddlemate.sensors.VoiceOption>,
    activeVoiceId: String?,
    onSelect: (String) -> Unit,
) {
    if (voices.isEmpty()) return
    SectionCard(
        title = "Sprach-Stimme wählen",
        subtitle = "Antippen zum sofortigen Probehören (HD Online klingt am natürlichsten)",
        icon = Icons.Filled.RecordVoiceOver,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            voices.take(8).forEach { voice ->
                val selected = voice.id == activeVoiceId
                if (selected) {
                    Button(
                        onClick = { onSelect(voice.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("✓ ${voice.displayName}") }
                } else {
                    OutlinedButton(
                        onClick = { onSelect(voice.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(voice.displayName) }
                }
            }
        }
    }
}

@Composable
private fun EmergencyContactCard(name: String, phone: String, onEdit: () -> Unit) {
    SectionCard(
        title = "Sturz-Notfallkontakt (Dummy-SOS)",
        subtitle = if (name.isBlank() && phone.isBlank()) "Noch kein Kontakt hinterlegt" else "$name · $phone",
        icon = Icons.Filled.ContactEmergency,
    ) {
        OutlinedButton(onClick = onEdit) { Text("Notfallkontakt bearbeiten") }
    }
}

@Composable
private fun WeatherShieldCard(
    weather: WeatherUiState,
    report: WeatherShieldReport,
    onRefresh: () -> Unit,
    onTempStep: (Double) -> Unit,
    onNightStep: (Double) -> Unit,
    onToggleSunny: () -> Unit,
) {
    val cond = weather.conditions
    var showSimulator by remember { mutableStateOf(false) }

    val sourceText = when {
        weather.loading -> "Lade Live-Wetter (Open-Meteo / DWD)…"
        cond.isLiveWeather -> "${cond.locationLabel} · ${WeatherShield.wmoLabelGerman(cond.weatherCode)}"
        else -> "${cond.locationLabel} (Simulation)"
    }

    SectionCard(
        title = "Fruktan-Kalender & Hitzestress",
        subtitle = sourceText,
        icon = Icons.Filled.WbSunny,
    ) {
        // Two prominent color-coded traffic light tiles (Heat Stress + Fructan)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RiskTrafficTile(
                title = "Hitzestress",
                risk = report.heatRisk,
                detail = "TSI ${"%.1f".format(report.thermalStressIndex)}",
                modifier = Modifier.weight(1f),
            )
            RiskTrafficTile(
                title = "Fruktan-Risiko",
                risk = report.fructanRisk,
                detail = if (cond.sunny) "Sonne + ${cond.nightMinTempC.toInt()}° Nacht" else "Bedeckt · ${cond.nightMinTempC.toInt()}° Nacht",
                modifier = Modifier.weight(1f),
            )
        }

        // Live meteorological measurements grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(
                label = "Aktuell",
                value = "${"%.1f".format(cond.temperatureC)} °C",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Nacht-Min",
                value = "${"%.1f".format(cond.nightMinTempC)} °C",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Feuchte",
                value = "${cond.humidityPct} %",
                modifier = Modifier.weight(1f),
            )
        }

        if (report.fructanCalendarNote.isNotBlank()) {
            Text(
                "Kalender: ${report.fructanCalendarNote}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (report.grazingTip.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Weide-Tipp: ${report.grazingTip}",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        report.warnings.forEach { w ->
            Text(
                "• $w",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        weather.error?.let { err ->
            Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Clean, evenly spaced action row (Live Refresh + optional Simulator toggle)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onRefresh,
                enabled = !weather.loading,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                androidx.compose.material3.Icon(
                    Icons.Filled.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(if (weather.loading) " Lädt…" else " Live-Wetter")
            }
            OutlinedButton(
                onClick = { showSimulator = !showSimulator },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (showSimulator) "Simulator aus" else "Was-wäre-wenn")
            }
        }

        // Clean 2x2 grid for optional manual simulation (never cramped in one overflowing row)
        if (showSimulator) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onTempStep(-3.0) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Tag -3°C") }
                    OutlinedButton(
                        onClick = { onTempStep(3.0) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Tag +3°C") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onNightStep(-3.0) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Nacht -3°C") }
                    OutlinedButton(
                        onClick = onToggleSunny,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(if (cond.sunny) "Auf Wolken" else "Auf Sonne") }
                }
            }
        }
    }
}

@Composable
private fun RiskTrafficTile(
    title: String,
    risk: RiskLevel,
    detail: String,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, label) = when (risk) {
        RiskLevel.LOW -> Triple(Color(0xFFE8F5E9), Color(0xFF1B5E20), "Niedrig")
        RiskLevel.MEDIUM -> Triple(Color(0xFFFFF8E1), Color(0xFFE65100), "Mittel")
        RiskLevel.HIGH -> Triple(Color(0xFFFFEBEE), Color(0xFFB71C1C), "Hoch")
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bg,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
            Text(label, style = MaterialTheme.typography.titleMedium, color = fg)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun ManualPulseCounterCard() {
    var running by remember { mutableStateOf(false) }
    var secLeft by remember { mutableIntStateOf(VitalMonitor.PULSE_WINDOW_SEC) }
    var taps by remember { mutableIntStateOf(0) }
    var lastBpm by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (secLeft > 0) {
            delay(1.seconds)
            secLeft -= 1
        }
        running = false
        lastBpm = VitalMonitor.bpmFrom15SecTaps(taps)
    }

    SectionCard(
        title = "15-Sekunden-Stall-Pulszähler",
        subtitle = "Ohne Bluetooth-Gurt: Start drücken und bei jedem Herzschlag tippen.",
        icon = Icons.Filled.Favorite,
    ) {
        if (running) {
            Text("Noch $secLeft s · $taps Schläge", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { taps += 1 }, modifier = Modifier.weight(1f)) {
                    Text("+ Schlag tippen ($taps)")
                }
                OutlinedButton(onClick = {
                    running = false
                    lastBpm = VitalMonitor.bpmFrom15SecTaps(taps)
                }) { Text("Fertig") }
            }
        } else {
            lastBpm?.let { bpm ->
                val ok = VitalMonitor.isVetGatePassed(bpm)
                StatusBadge(
                    text = "${VitalMonitor.zoneLabel(bpm)} · " + if (ok) "Vet-Gate OK (< 64)" else "Über 64 bpm",
                )
            }
            Button(
                onClick = {
                    taps = 0
                    secLeft = VitalMonitor.PULSE_WINDOW_SEC
                    running = true
                },
            ) { Text("15-s-Messung starten") }
        }
    }
}

@Composable
private fun EmergencyEditDialog(
    initialName: String,
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sturz-Notfallkontakt") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Telefonnummer") }, singleLine = true)
            }
        },
        confirmButton = { Button(onClick = { onSave(name, phone) }) { Text("Speichern") } },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun HorseCard(
    horse: Horse,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val bitmap = remember(horse.photoPath) {
        if (horse.photoPath.isNotBlank() && File(horse.photoPath).exists()) {
            BitmapFactory.decodeFile(horse.photoPath)?.asImageBitmap()
        } else null
    }
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = horse.name,
                    modifier = Modifier.size(58.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(horse.name, style = MaterialTheme.typography.titleLarge)
                if (horse.breed.isNotBlank()) {
                    Text(
                        horse.breed,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                StatusBadge(text = "Aktiv")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricPill(label = "Alter", value = "${horse.ageYears} J.", modifier = Modifier.weight(1f))
            MetricPill(
                label = "Gewicht",
                value = if (horse.weightKg > 0) "${horse.weightKg.toInt()} kg" else "—",
                modifier = Modifier.weight(1f),
            )
            MetricPill(
                label = "Schmied in",
                value = "${"%.0f".format(horse.farrierDueInKm)} km",
                modifier = Modifier.weight(1f),
            )
        }
        if (horse.hasLaminitisHistory) {
            StatusBadge(
                text = "Rehe-Historie beachten",
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
        if (horse.notes.isNotBlank()) {
            Text(horse.notes, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!selected) {
                Button(onClick = onSelect) { Text("Aktivieren") }
            }
            OutlinedButton(onClick = onEdit) { Text("Bearbeiten") }
            OutlinedButton(onClick = onDelete) { Text("Löschen") }
        }
    }
}

@Composable
private fun HorseEditDialog(horse: Horse, onDismiss: () -> Unit, onSave: (Horse) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(horse.name) }
    var breed by remember { mutableStateOf(horse.breed) }
    var age by remember { mutableStateOf(horse.ageYears.toString()) }
    var weight by remember { mutableStateOf(if (horse.weightKg > 0) horse.weightKg.toInt().toString() else "") }
    var height by remember { mutableStateOf(if (horse.heightCm > 0) horse.heightCm.toString() else "") }
    var interval by remember { mutableStateOf(horse.farrierIntervalKm.toInt().toString()) }
    var laminitis by remember { mutableStateOf(horse.hasLaminitisHistory) }
    var notes by remember { mutableStateOf(horse.notes) }
    var photoPath by remember { mutableStateOf(horse.photoPath) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            copyPhotoToAppStorage(context, uri, horse.id)?.let { photoPath = it }
        }
    }

    val ageValue = age.toIntOrNull()
    val intervalValue = interval.toDoubleOrNull()
    val weightValue = if (weight.isBlank()) 0.0 else weight.toDoubleOrNull()
    val heightValue = if (height.isBlank()) 0 else height.toIntOrNull()
    val valid = name.isNotBlank() && ageValue != null && ageValue in 0..60 &&
        intervalValue != null && intervalValue > 0 &&
        weightValue != null && weightValue >= 0 &&
        heightValue != null && heightValue >= 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Steckbrief: ${horse.name.ifBlank { "Neues Pferd" }}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val preview = remember(photoPath) {
                    if (photoPath.isNotBlank() && File(photoPath).exists()) {
                        BitmapFactory.decodeFile(photoPath)?.asImageBitmap()
                    } else null
                }
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = name,
                        modifier = Modifier.fillMaxWidth().height(140.dp),
                        contentScale = ContentScale.Crop,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    ) { Text(if (photoPath.isBlank()) "Foto wählen" else "Foto ändern") }
                    if (photoPath.isNotBlank()) {
                        OutlinedButton(onClick = { photoPath = "" }) { Text("Foto entfernen") }
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = breed, onValueChange = { breed = it }, label = { Text("Rasse") }, singleLine = true)
                OutlinedTextField(value = age, onValueChange = { age = it }, label = { Text("Alter (Jahre)") }, singleLine = true)
                OutlinedTextField(value = weight, onValueChange = { weight = it }, label = { Text("Gewicht (kg)") }, singleLine = true)
                OutlinedTextField(value = height, onValueChange = { height = it }, label = { Text("Stockmaß (cm)") }, singleLine = true)
                OutlinedTextField(
                    value = interval,
                    onValueChange = { interval = it },
                    label = { Text("Hufschmied-Intervall (km)") },
                    singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = laminitis, onCheckedChange = { laminitis = it })
                    Text("Rehe-Historie")
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Besonderheiten / Notizen") })
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    onSave(
                        horse.copy(
                            name = name.trim(),
                            breed = breed.trim(),
                            ageYears = ageValue!!,
                            weightKg = weightValue!!,
                            heightCm = heightValue!!,
                            farrierIntervalKm = intervalValue!!,
                            hasLaminitisHistory = laminitis,
                            notes = notes.trim(),
                            photoPath = photoPath,
                        ),
                    )
                },
            ) { Text("Speichern") }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Copies a picked gallery photo into internal app files so it stays readable after reboot. */
private fun copyPhotoToAppStorage(context: Context, uri: Uri, horseId: String): String? =
    runCatching {
        val dir = File(context.filesDir, "horse_photos").apply { mkdirs() }
        val target = File(dir, "$horseId-${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        target.absolutePath
    }.getOrNull()

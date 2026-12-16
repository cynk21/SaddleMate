package com.example.saddlemate.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.saddlemate.data.mock.MockData
import com.example.saddlemate.data.remote.AuthUserInfo
import com.example.saddlemate.data.remote.FirebaseSyncClient
import com.example.saddlemate.data.remote.LiveWeatherClient
import com.example.saddlemate.data.repository.RideRepository
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.domain.RiderProfile
import com.example.saddlemate.domain.WeatherConditions
import com.example.saddlemate.sensors.AlertFeedback
import com.example.saddlemate.sensors.VoiceOption
import com.example.saddlemate.store.RideSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WeatherUiState(
    val conditions: WeatherConditions = WeatherConditions(
        temperatureC = 18.0,
        humidityPct = 60,
        nightMinTempC = 4.0,
        sunny = true,
        locationLabel = "Standardwerte",
    ),
    val loading: Boolean = false,
    val error: String? = null,
)

data class HorseUiState(
    val horses: List<Horse> = emptyList(),
    val activeHorseId: String? = null,
    val riderProfile: RiderProfile = RiderProfile(),
    val emergencyContact: Pair<String, String> = Pair("", ""),
    val authUser: AuthUserInfo = AuthUserInfo(),
    val authMessage: String? = null,
    val authBusy: Boolean = false,
    val availableVoices: List<VoiceOption> = emptyList(),
    val activeVoiceId: String? = null,
    val weather: WeatherUiState = WeatherUiState(),
)

@HiltViewModel
class HorseViewModel @Inject constructor(
    private val repository: RideRepository,
    private val settings: RideSettings,
    private val firebaseSync: FirebaseSyncClient,
    private val alertFeedback: AlertFeedback,
    private val weatherClient: LiveWeatherClient,
) : ViewModel() {

    private val authMsg = MutableStateFlow<Pair<String?, Boolean>>(null to false)
    private val weatherState = MutableStateFlow(WeatherUiState())

    init {
        alertFeedback.init()
        refreshWeather()
    }

    private val voiceState = combine(
        alertFeedback.availableVoices,
        alertFeedback.activeVoiceName,
    ) { list, active -> list to active }

    private val extrasState = combine(
        firebaseSync.observeAuthUser(),
        authMsg,
        voiceState,
        weatherState,
    ) { user, msg, voices, weather -> Quadruple(user, msg, voices, weather) }

    val uiState: StateFlow<HorseUiState> = combine(
        repository.observeHorses(),
        settings.activeHorseId,
        settings.riderProfile,
        settings.emergencyContact,
        extrasState,
    ) { horses, active, rider, sos, (user, msg, voices, weather) ->
        HorseUiState(
            horses = horses,
            activeHorseId = active,
            riderProfile = rider,
            emergencyContact = sos,
            authUser = user,
            authMessage = msg.first,
            authBusy = msg.second,
            availableVoices = voices.first,
            activeVoiceId = voices.second,
            weather = weather,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HorseUiState())

    /** Fetches live Open-Meteo weather (temp, humidity, overnight min, solar radiation, rain) for the active location or Home Stable. */
    fun refreshWeather(lat: Double? = null, lon: Double? = null, label: String? = null) {
        val home = settings.homeStable.value
        val targetLat = lat ?: home?.lat ?: MockData.CENTER_LAT
        val targetLon = lon ?: home?.lon ?: MockData.CENTER_LON
        val targetLabel = label ?: when {
            lat != null -> "Aktueller Standort"
            home != null -> home.name
            else -> "Standard-Region"
        }
        viewModelScope.launch {
            weatherState.value = weatherState.value.copy(loading = true, error = null)
            weatherClient.fetchCurrent(targetLat, targetLon, targetLabel)
                .onSuccess { cond ->
                    weatherState.value = WeatherUiState(conditions = cond, loading = false, error = null)
                }
                .onFailure { err ->
                    weatherState.value = weatherState.value.copy(
                        loading = false,
                        error = "Offline / Wetter nicht erreichbar (${err.message ?: "Netzwerk"})",
                    )
                }
        }
    }

    /** Manual simulation tweak when the rider wants to test "what if" scenarios. */
    fun adjustWeatherManual(
        tempDelta: Double = 0.0,
        nightDelta: Double = 0.0,
        toggleSunny: Boolean = false,
    ) {
        val cur = weatherState.value.conditions
        val nextSunny = if (toggleSunny) !cur.sunny else cur.sunny
        weatherState.value = weatherState.value.copy(
            conditions = cur.copy(
                temperatureC = (cur.temperatureC + tempDelta).coerceIn(-10.0, 42.0),
                nightMinTempC = (cur.nightMinTempC + nightDelta).coerceIn(-15.0, 28.0),
                sunny = nextSunny,
                radiationWm2 = if (nextSunny) 480.0 else 110.0,
                isLiveWeather = false,
                locationLabel = "Manuell angepasst",
            ),
        )
    }

    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun selectVoice(voiceId: String) = alertFeedback.selectVoiceAndPreview(voiceId)

    fun select(id: String) = settings.selectHorse(id)

    fun saveRiderProfile(profile: RiderProfile) = settings.saveRiderProfile(profile)

    fun saveEmergencyContact(name: String, phone: String) = settings.saveEmergencyContact(name, phone)

    /** Signs in with an existing Email/Password account. */
    fun signInWithEmail(email: String, password: String) {
        if (email.isBlank() || password.length < 6) {
            authMsg.value = "Bitte gültige E-Mail und Passwort (mind. 6 Zeichen) eingeben." to false
            return
        }
        viewModelScope.launch {
            authMsg.value = "Anmeldung läuft…" to true
            firebaseSync.signInWithEmail(email, password)
                .onSuccess { u ->
                    authMsg.value = "Angemeldet als ${u.email ?: u.uid}" to false
                }
                .onFailure { err ->
                    authMsg.value = "Anmeldung fehlgeschlagen: ${err.message}" to false
                }
        }
    }

    /** Registers or links the current anonymous session to a permanent Email/Password account. */
    fun registerOrLinkEmail(email: String, password: String) {
        if (email.isBlank() || password.length < 6) {
            authMsg.value = "Bitte gültige E-Mail und Passwort (mind. 6 Zeichen) eingeben." to false
            return
        }
        viewModelScope.launch {
            authMsg.value = "Konto wird verknüpft / angelegt…" to true
            firebaseSync.registerOrLinkEmail(email, password)
                .onSuccess { u ->
                    authMsg.value = "Konto gesichert als ${u.email ?: u.uid} (bleibt bei Handywechsel erhalten)" to false
                }
                .onFailure { err ->
                    authMsg.value = "Registrierung fehlgeschlagen: ${err.message}" to false
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            authMsg.value = "Abmeldung…" to true
            firebaseSync.signOutToAnonymous()
                .onSuccess { authMsg.value = "Abgemeldet (Gast-Modus aktiv)." to false }
                .onFailure { authMsg.value = "Abmeldung fehlgeschlagen: ${it.message}" to false }
        }
    }

    /** Saves an edited horse. Name and age must be valid; the caller checks that. */
    fun save(horse: Horse) {
        viewModelScope.launch { repository.saveHorse(horse) }
    }

    /** Deletes a horse with its rides. Resets the active selection if it was this horse. */
    fun delete(horseId: String) {
        viewModelScope.launch {
            repository.deleteHorse(horseId)
            if (settings.activeHorseId.value == horseId) settings.selectHorse(null)
        }
    }
}

package com.example.saddlemate.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.saddlemate.data.remote.AuthUserInfo
import com.example.saddlemate.data.remote.FirebaseSyncClient
import com.example.saddlemate.data.repository.RideRepository
import com.example.saddlemate.domain.Horse
import com.example.saddlemate.domain.RiderProfile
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
)

@HiltViewModel
class HorseViewModel @Inject constructor(
    private val repository: RideRepository,
    private val settings: RideSettings,
    private val firebaseSync: FirebaseSyncClient,
    private val alertFeedback: AlertFeedback,
) : ViewModel() {

    private val authMsg = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    init {
        alertFeedback.init()
    }

    private val voiceState = combine(
        alertFeedback.availableVoices,
        alertFeedback.activeVoiceName,
    ) { list, active -> list to active }

    val uiState: StateFlow<HorseUiState> = combine(
        repository.observeHorses(),
        settings.activeHorseId,
        settings.riderProfile,
        settings.emergencyContact,
        combine(firebaseSync.observeAuthUser(), authMsg, voiceState) { user, msg, voices -> Triple(user, msg, voices) },
    ) { horses, active, rider, sos, (user, msg, voices) ->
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
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HorseUiState())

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

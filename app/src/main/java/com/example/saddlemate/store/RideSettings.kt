package com.example.saddlemate.store

import android.content.Context
import androidx.core.content.edit
import com.example.saddlemate.domain.AudioMode
import com.example.saddlemate.domain.RiderProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ride settings. The active horse, audio mode, and rider profile are remembered across app starts.
 */
@Singleton
class RideSettings @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("ride_settings", Context.MODE_PRIVATE)

    private val _activeHorseId = MutableStateFlow(prefs.getString(KEY_HORSE, null))
    val activeHorseId: StateFlow<String?> = _activeHorseId.asStateFlow()

    private val _audioMode = MutableStateFlow(
        runCatching { AudioMode.valueOf(prefs.getString(KEY_AUDIO, "") ?: "") }
            .getOrDefault(AudioMode.FULL_COPILOT),
    )
    val audioMode: StateFlow<AudioMode> = _audioMode.asStateFlow()

    private val _riderProfile = MutableStateFlow(loadRiderProfile())
    val riderProfile: StateFlow<RiderProfile> = _riderProfile.asStateFlow()

    private val _selectedRouteId = MutableStateFlow(prefs.getString(KEY_ROUTE, null))
    val selectedRouteId: StateFlow<String?> = _selectedRouteId.asStateFlow()

    private val _emergencyContact = MutableStateFlow(
        Pair(
            prefs.getString(KEY_EMERGENCY_NAME, "") ?: "",
            prefs.getString(KEY_EMERGENCY_PHONE, "") ?: "",
        ),
    )
    val emergencyContact: StateFlow<Pair<String, String>> = _emergencyContact.asStateFlow()

    fun selectHorse(id: String?) {
        prefs.edit { putString(KEY_HORSE, id) }
        _activeHorseId.value = id
    }

    fun selectRoute(id: String) {
        prefs.edit { putString(KEY_ROUTE, id) }
        _selectedRouteId.value = id
    }

    fun setAudioMode(mode: AudioMode) {
        prefs.edit { putString(KEY_AUDIO, mode.name) }
        _audioMode.value = mode
    }

    fun saveEmergencyContact(name: String, phone: String) {
        val n = name.trim()
        val p = phone.trim()
        prefs.edit {
            putString(KEY_EMERGENCY_NAME, n)
                .putString(KEY_EMERGENCY_PHONE, p)
        }
        _emergencyContact.value = Pair(n, p)
    }

    fun saveRiderProfile(profile: RiderProfile) {
        prefs.edit {
            putString(KEY_RIDER_NAME, profile.name)
                .putFloat(KEY_RIDER_WEIGHT, profile.weightKg.toFloat())
                .putInt(KEY_RIDER_HEIGHT, profile.heightCm)
                .putInt(KEY_RIDER_AGE, profile.ageYears)
                .putString(KEY_RIDER_SEX, profile.sex)
        }
        _riderProfile.value = profile
    }

    private val _hiddenPinKeys = MutableStateFlow(
        prefs.getStringSet(KEY_HIDDEN_PIN_KEYS, emptySet())?.toSet() ?: emptySet(),
    )
    val hiddenPinKeys: StateFlow<Set<String>> = _hiddenPinKeys.asStateFlow()

    fun hidePinKey(key: String) {
        val next = _hiddenPinKeys.value + key
        prefs.edit { putStringSet(KEY_HIDDEN_PIN_KEYS, next) }
        _hiddenPinKeys.value = next
    }

    fun hidePinKeys(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val next = _hiddenPinKeys.value + keys
        prefs.edit { putStringSet(KEY_HIDDEN_PIN_KEYS, next) }
        _hiddenPinKeys.value = next
    }

    private val _selectedVoiceName = MutableStateFlow(prefs.getString(KEY_VOICE_NAME, null))
    val selectedVoiceName: StateFlow<String?> = _selectedVoiceName.asStateFlow()

    private val _homeStable = MutableStateFlow(loadHomeStable())
    val homeStable: StateFlow<com.example.saddlemate.domain.HomeStable?> = _homeStable.asStateFlow()

    fun setSelectedVoiceName(voiceName: String?) {
        prefs.edit { putString(KEY_VOICE_NAME, voiceName) }
        _selectedVoiceName.value = voiceName
    }

    fun saveHomeStable(stable: com.example.saddlemate.domain.HomeStable) {
        prefs.edit {
            putString(KEY_HOME_NAME, stable.name.trim().ifBlank { "Heimat-Stall" })
                .putString(KEY_HOME_LAT, stable.lat.toString())
                .putString(KEY_HOME_LON, stable.lon.toString())
        }
        _homeStable.value = stable
    }

    private fun loadHomeStable(): com.example.saddlemate.domain.HomeStable? {
        val lat = prefs.getString(KEY_HOME_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = prefs.getString(KEY_HOME_LON, null)?.toDoubleOrNull() ?: return null
        val name = prefs.getString(KEY_HOME_NAME, "Heimat-Stall") ?: "Heimat-Stall"
        return com.example.saddlemate.domain.HomeStable(name = name, lat = lat, lon = lon)
    }

    private fun loadRiderProfile(): RiderProfile = RiderProfile(
        name = prefs.getString(KEY_RIDER_NAME, "") ?: "",
        weightKg = prefs.getFloat(KEY_RIDER_WEIGHT, 70f).toDouble(),
        heightCm = prefs.getInt(KEY_RIDER_HEIGHT, 175),
        ageYears = prefs.getInt(KEY_RIDER_AGE, 35),
        sex = prefs.getString(KEY_RIDER_SEX, "F") ?: "F",
    )

    private companion object {
        const val KEY_HORSE = "active_horse"
        const val KEY_ROUTE = "selected_route"
        const val KEY_AUDIO = "audio_mode"
        const val KEY_RIDER_NAME = "rider_name"
        const val KEY_RIDER_WEIGHT = "rider_weight_kg"
        const val KEY_RIDER_HEIGHT = "rider_height_cm"
        const val KEY_RIDER_AGE = "rider_age_years"
        const val KEY_RIDER_SEX = "rider_sex"
        const val KEY_EMERGENCY_NAME = "emergency_name"
        const val KEY_EMERGENCY_PHONE = "emergency_phone"
        const val KEY_HIDDEN_PIN_KEYS = "hidden_pin_keys"
        const val KEY_VOICE_NAME = "tts_voice_name"
        const val KEY_HOME_NAME = "home_stable_name"
        const val KEY_HOME_LAT = "home_stable_lat"
        const val KEY_HOME_LON = "home_stable_lon"
    }
}

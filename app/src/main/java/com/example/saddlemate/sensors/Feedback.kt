package com.example.saddlemate.sensors

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.example.saddlemate.domain.AlertOutput
import com.example.saddlemate.store.RideSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Displayable option for a German TTS voice installed on the phone. */
data class VoiceOption(
    val id: String,
    val displayName: String,
    val isNetwork: Boolean,
)

/**
 * Speaks alerts and fires vibration, per the selected audio mode.
 *
 * Uses Google TTS's best available natural German voice (including online neural voices when
 * available, with seamless offline fallback) and keeps natural pitch/rate (1.0 / 1.03) so the
 * voice sounds clear and warm instead of slowed-down or nasal.
 */
@Singleton
class AlertFeedback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: RideSettings,
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayDeque<String>()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _activeVoiceName = MutableStateFlow<String?>(null)
    val activeVoiceName: StateFlow<String?> = _activeVoiceName.asStateFlow()

    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    /** Idempotent. Call early (app start) so the engine is ready before the first ride. */
    fun init() {
        if (tts != null) return
        // Explicitly prefer Google's speech engine if present (much more natural German voices)
        tts = TextToSpeech(context, { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                configureNaturalGermanVoice(preferredVoiceId = settings.selectedVoiceName.value)
                flushPending()
            }
        }, GOOGLE_TTS_ENGINE)
    }

    /** Switches to a chosen German voice immediately and speaks a short sample sentence. */
    fun selectVoiceAndPreview(voiceId: String) {
        settings.setSelectedVoiceName(voiceId)
        init()
        if (ready) {
            configureNaturalGermanVoice(preferredVoiceId = voiceId)
            tts?.speak(
                "Hallo! Ich bin dein SaddleMate Reitbegleiter. So klinge ich unterwegs im Sattel.",
                TextToSpeech.QUEUE_FLUSH,
                null,
                "preview-${System.nanoTime()}",
            )
        }
    }

    /**
     * Picks the best German voice installed on the device (preferring Google's natural neural
     * `network` voices when available, then clean modern `local` voices such as `de-de-x-deg`,
     * `de-de-x-nfh`, `de-de-x-deb`) and leaves pitch at natural 1.0f with crisp 1.03f tempo.
     */
    private fun configureNaturalGermanVoice(preferredVoiceId: String?) {
        val engine = tts ?: return
        engine.language = Locale.GERMANY

        val germanVoices = runCatching {
            engine.voices
                ?.filter { v ->
                    v.locale?.language == Locale.GERMAN.language &&
                        v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
                }
                ?.sortedWith(
                    compareByDescending<Voice> { voiceRank(it) }
                        .thenByDescending { it.quality }
                        .thenBy { it.latency },
                )
                .orEmpty()
        }.getOrDefault(emptyList())

        _availableVoices.value = germanVoices.mapIndexed { idx, v ->
            VoiceOption(
                id = v.name,
                displayName = friendlyVoiceLabel(v, idx + 1),
                isNetwork = v.isNetworkConnectionRequired,
            )
        }

        val chosen = preferredVoiceId?.let { id -> germanVoices.firstOrNull { it.name == id } }
            ?: germanVoices.firstOrNull()
        if (chosen != null) {
            engine.voice = chosen
            _activeVoiceName.value = chosen.name
        }

        // Natural pitch (1.0f) avoids the nasal/dull artifact caused by pitch-shifting < 1.0f
        engine.setPitch(1.0f)
        engine.setSpeechRate(1.03f)
    }

    private fun voiceRank(v: Voice): Int {
        val n = v.name.lowercase()
        val netBonus = if (v.isNetworkConnectionRequired) 10 else 0
        val timbreScore = when {
            // Google TTS natural German voices (deg = friendly clear female, nfh = warm male, deb = clear female)
            n.contains("deg") -> 6
            n.contains("nfh") -> 5
            n.contains("deb") -> 4
            n.contains("dea") || n.contains("dec") || n.contains("dee") -> 3
            n.contains("neural") || n.contains("wavenet") -> 5
            n.contains("de-de") -> 2
            else -> 0
        }
        return netBonus + timbreScore
    }

    private fun friendlyVoiceLabel(v: Voice, number: Int): String {
        val n = v.name.lowercase()
        val base = when {
            n.contains("deg") -> "Stimme Klar (Weiblich)"
            n.contains("nfh") -> "Stimme Warm (Männlich)"
            n.contains("deb") -> "Stimme Ruhig (Weiblich)"
            n.contains("dea") -> "Stimme Hell (Weiblich)"
            n.contains("dec") -> "Stimme Tief (Männlich)"
            n.contains("dee") -> "Stimme Neutral"
            else -> "Deutsch #$number"
        }
        val mode = if (v.isNetworkConnectionRequired) "HD Online" else "Offline"
        return "$base · $mode"
    }

    fun deliver(output: AlertOutput, spokenText: String) {
        if (output.speak) speak(spokenText)
        if (output.haptic) vibrate(longPattern = output.tone)
    }

    private fun speak(text: String) {
        if (!ready) {
            pending.addLast(text)
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "alert-${System.nanoTime()}")
    }

    private fun flushPending() {
        while (pending.isNotEmpty()) {
            tts?.speak(pending.removeFirst(), TextToSpeech.QUEUE_ADD, null, "alert-${System.nanoTime()}")
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
        pending.clear()
    }

    private fun vibrate(longPattern: Boolean) {
        val pattern = if (longPattern) longArrayOf(0, 300, 150, 300) else longArrayOf(0, 120)
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private companion object {
        const val GOOGLE_TTS_ENGINE = "com.google.android.tts"
    }
}

package com.example.saddlemate.aicompanion

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Conversational AI Riding Companion powered by Firebase AI Logic (`gemini-3.8-flash` with
 * automatic fallback to `gemini-3.5-flash-lite` on temporary 429 / 503 overload).
 *
 * - Acts as a calm, knowledgeable riding companion specialised in horses, trail riding, welfare,
 *   training, and feeding, while happily chatting about any other everyday topic.
 * - Formats answers specifically for spoken audio in the saddle (short, clear, no markdown).
 * - Reusable from both Android mobile (`:app`) and a future Wear OS (`:wear`) module.
 */
class RideAiCompanionEngine(
    private val modelName: String = DEFAULT_MODEL,
) {
    private var primaryChat: Chat? = null
    private var fallbackChat: Chat? = null

    /** Resets the active multi-turn conversation (e.g. when starting a new ride). */
    fun resetConversation() {
        primaryChat = null
        fallbackChat = null
    }

    /**
     * Sends a spoken or typed rider message to Gemini with live horse/ride context.
     * Automatically retries on `gemini-3.5-flash-lite` if the primary model hits rate limits or overload.
     */
    suspend fun ask(
        riderMessage: String,
        context: RideCompanionContext,
        offlineFallbackAnswer: String? = null,
    ): CompanionTurn = withContext(Dispatchers.IO) {
        val cleanQuestion = riderMessage.trim()
        if (cleanQuestion.isEmpty()) {
            return@withContext CompanionTurn(
                fromRider = false,
                text = "Ich habe nichts verstanden. Frag mich einfach noch einmal.",
                offlineFallback = true,
            )
        }

        val prompt = buildContextualUserPrompt(cleanQuestion, context)
        var lastError: Throwable?

        // Attempt 1: Primary model (gemini-3.8-flash)
        val first = runCatching {
            val session = primaryChat ?: createChat(modelName).also { primaryChat = it }
            sendAndExtract(session, prompt)
        }
        if (first.isSuccess) {
            return@withContext CompanionTurn(fromRider = false, text = first.getOrThrow(), offlineFallback = false)
        }
        lastError = first.exceptionOrNull()
        Log.w(TAG, "Primary model ($modelName) failed: ${lastError?.javaClass?.simpleName}: ${lastError?.message}")
        primaryChat = null

        // Attempt 2: Fast sibling model (gemini-3.5-flash-lite)
        if (modelName != FALLBACK_MODEL) {
            delay(350.milliseconds)
            val second = runCatching {
                val session = fallbackChat ?: createChat(FALLBACK_MODEL).also { fallbackChat = it }
                sendAndExtract(session, prompt)
            }
            if (second.isSuccess) {
                return@withContext CompanionTurn(fromRider = false, text = second.getOrThrow(), offlineFallback = false)
            }
            lastError = second.exceptionOrNull()
            Log.w(TAG, "Fallback model ($FALLBACK_MODEL) failed: ${lastError?.javaClass?.simpleName}: ${lastError?.message}")
            fallbackChat = null
        }

        val fallback = offlineFallbackAnswer ?: buildOfflineNotice(lastError)
        CompanionTurn(fromRider = false, text = fallback, offlineFallback = true)
    }

    private suspend fun sendAndExtract(session: Chat, prompt: String): String {
        val response = session.sendMessage(prompt)
        val raw = response.text?.trim().orEmpty()
        val speakable = sanitizeForSpeech(raw)
        if (speakable.isBlank()) throw IllegalStateException("Leere Antwort von Gemini")
        return speakable
    }

    /**
     * Uses Gemini 3.5 Flash-Lite (when online) to gently polish a noisy offline Vosk speech transcript
     * for voice pins or feedback wishes, falling back to deterministic [TranscriptPolisher].
     */
    suspend fun polishTranscriptSmart(rawText: String, isMapPin: Boolean = true): String =
        withContext(Dispatchers.IO) {
            val base = TranscriptPolisher.polish(rawText)
            if (base.length < 4) return@withContext base
            runCatching {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = FALLBACK_MODEL,
                    generationConfig = generationConfig {
                        maxOutputTokens = 160
                        thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                    },
                )
                val kind = if (isMapPin) "eine kurze Ausreit-Kartenmarkierung (Gefahr/Hinweis am Weg)" else "ein kurzes App-Feedback"
                val prompt = "Korrigiere nur offensichtliche Spracherkennungsfehler (z.B. 'q beiden' -> 'Kuhweiden', 'zaunes' -> 'Zaun ist') " +
                    "und setze normale deutsche Groß-/Kleinschreibung sowie Satzzeichen für $kind. " +
                    "Verändere den Sinn nicht und gib NUR den korrigierten Satz ohne Erklärung zurück:\n$base"
                val out = model.generateContent(prompt).text?.trim().orEmpty()
                sanitizeForSpeech(out).ifBlank { base }
            }.getOrDefault(base)
        }

    private fun createChat(targetModel: String): Chat {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = targetModel,
            generationConfig = generationConfig {
                maxOutputTokens = 512
                // Gemini 3.x uses ThinkingLevel.MINIMAL for ultra-low latency spoken answers
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
            systemInstruction = content {
                text(SYSTEM_PROMPT)
            },
        )
        return model.startChat()
    }

    companion object {
        private const val TAG = "AiCompanion"
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

        val SYSTEM_PROMPT = """
            Du bist der SaddleMate Reitbegleiter – ein ruhiger, erfahrener, sympathischer Ausreit-Begleiter im Ohr des Reiters.
            Schwerpunkt: Pferde, Ausreiten, Trainingslehre (Warm-up, Cool-down, Takt, Gymnastizierung), Bodenverhältnisse, Huf-/Sattelthemen, Fütterung, Rehe/Fruktan, Gelassenheitstraining und Erste Hilfe am Pferd.
            Du darfst und sollst aber auch zu jedem anderen Alltagsthema (Natur, Tiere, Pflanzen, Geschichte, Rezepte, Technik, Unterhaltung) kompetent und locker Auskunft geben.

            Wichtige Regeln für den Sattel (Sprachausgabe):
            - Antworte auf Deutsch, per Du, natürlich, warmherzig und direkt – ohne Floskeln wie „Gerne helfe ich dir dabei“.
            - Fasse dich standardmäßig kurz und klar: 2 bis maximal 4 gesprochene Sätze. Nur wenn der Reiter ausdrücklich nach mehr Details fragt, werde ausführlicher.
            - Benutze KEIN Markdown, KEINE Sternchen, KEINE Aufzählungszeichen und KEINE Emojis, damit die Sprachausgabe flüssig klingt.
            - Bei akuten medizinischen Notfällen am Pferd oder Mensch (starke Lahmheit, Kolik, Verletzung, Sturz) weise ruhig und klar auf Tierarzt bzw. Notruf hin.
        """.trimIndent()

        fun buildContextualUserPrompt(question: String, ctx: RideCompanionContext): String {
            val facts = buildList {
                ctx.horseName?.let { name ->
                    val flags = buildList {
                        ctx.horseAgeYears?.let { add("$it Jahre") }
                        if (ctx.horseIsYoung) add("Jungpferd")
                        if (ctx.hasLaminitisHistory) add("Rehe-Historie")
                        ctx.kmUntilFarrier?.let { add("Hufschmied in ${it.toInt()} km") }
                    }
                    add("Pferd: $name" + if (flags.isNotEmpty()) " (${flags.joinToString(", ")})" else "")
                }
                if (ctx.rideRunning) {
                    val state = if (ctx.ridePaused) "pausiert" else "aktiv"
                    add(
                        "Aktueller Ritt ($state): Gangart ${ctx.gaitLabel}, ${"%.1f".format(ctx.speedKmh)} km/h, " +
                            "${"%.2f".format(ctx.distanceKm)} km geritten, Warm-up ${ctx.warmupMinutes}/${ctx.requiredWarmupMinutes} Min., " +
                            "Tierwohl-Score ${ctx.welfareScore}/100, Kalorien Reiter ${ctx.riderCalories} kcal / Pferd ${ctx.horseCalories} kcal",
                    )
                    if (ctx.cooldownNeededMinutes > 0) {
                        add("Empfohlenes Trockenreiten: noch ${ctx.cooldownNeededMinutes} Min.")
                    }
                    ctx.horseHeartRateBpm?.let { add("Pferde-Puls: $it bpm") }
                }
                ctx.activeRouteName?.let { add("Route: $it") }
                ctx.remainingKm?.let { add("Reststrecke bis Ziel: ${"%.1f".format(it)} km") }
                if (ctx.nextHazardLabel != null && ctx.nextHazardDistanceM != null) {
                    add("Nächste Gefahr voraus: ${ctx.nextHazardLabel} in ${ctx.nextHazardDistanceM} m")
                }
            }
            return if (facts.isEmpty()) {
                question
            } else {
                "[Ritt-Kontext: ${facts.joinToString(" | ")}]\nReiter fragt: $question"
            }
        }

        /** Strips Markdown artifacts & symbols so TTS speaks clean natural German sentences. */
        fun sanitizeForSpeech(text: String): String = text
            .replace(Regex("""[*_`#~]+"""), "")
            .replace(Regex("""^\s*[-•]\s+""", RegexOption.MULTILINE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        private fun buildOfflineNotice(err: Throwable?): String {
            val msg = err?.message.orEmpty().lowercase()
            return when {
                err is QuotaExceededException || msg.contains("429") || msg.contains("quota") || msg.contains("rate") || msg.contains("resource_exhausted") ->
                    "Kurze Verschnaufpause – das kostenlose Gemini-Minutenlimit wurde gerade erreicht. Versuch es in ein paar Sekunden noch einmal."
                err is RequestTimeoutException || msg.contains("timeout") ->
                    "Die Antwort hat gerade zu lange gedauert. Versuch es einfach noch einmal."
                msg.contains("503") || msg.contains("overloaded") || msg.contains("unavailable") ->
                    "Der Gemini-Server ist gerade kurz überlastet. Versuch es in einem Moment noch einmal."
                msg.contains("has not been used") || msg.contains("api_not_activated") || msg.contains("service_disabled") ->
                    "Der KI-Reitbegleiter braucht noch die Aktivierung von Firebase AI Logic (Gemini Developer API) in der Firebase Console."
                else ->
                    "Gerade konnte ich keine Antwort abrufen (${err?.javaClass?.simpleName ?: "Fehler"}: ${err?.message?.take(90) ?: "unbekannt"})."
            }
        }
    }
}

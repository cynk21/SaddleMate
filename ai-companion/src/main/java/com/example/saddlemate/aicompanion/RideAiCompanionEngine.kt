package com.example.saddlemate.aicompanion

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Combined result of one AI Companion turn: spoken answer + optional proposed app action. */
data class CompanionReply(
    val turn: CompanionTurn,
    val proposedAction: CompanionAction? = null,
)

/**
 * Conversational AI Riding Companion powered by Firebase AI Logic (`gemini-3.8-flash` with
 * automatic fallback to `gemini-3.5-flash-lite`), **Grounding with Google Search** for live web
 * research, and **multimodal Vision** for camera/gallery photos (e.g. toxic plant check).
 *
 * - Acts as a calm, knowledgeable riding companion specialised in horses, trail riding, welfare,
 *   training, and feeding, while happily chatting about any other everyday topic.
 * - Detects spoken app-control commands (set pin/warning, hide route, delete last/named ride,
 *   pause/resume ride, start/stop navigation, save feedback) via both Gemini structured action tags
 *   AND deterministic offline parsing — ALWAYS requiring explicit touch confirmation in the UI.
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
     * Sends a spoken or typed rider message (plus optional camera/gallery [photo]) to Gemini
     * with live horse/ride context + Google Search Grounding enabled, returning the spoken reply,
     * web sources (if researched), and any proposed [CompanionAction] awaiting touch confirmation.
     */
    suspend fun askWithActions(
        riderMessage: String,
        context: RideCompanionContext,
        photo: Bitmap? = null,
        offlineFallbackAnswer: String? = null,
    ): CompanionReply = withContext(Dispatchers.IO) {
        val cleanQuestion = riderMessage.trim().ifEmpty {
            if (photo != null) {
                "Was ist auf diesem Foto zu sehen? Falls es eine Pflanze, ein Pilz oder ein Tier am Wegesrand ist: ist das giftig oder gefährlich für mein Pferd?"
            } else {
                ""
            }
        }
        if (cleanQuestion.isEmpty()) {
            return@withContext CompanionReply(
                turn = CompanionTurn(
                    fromRider = false,
                    text = "Ich habe nichts verstanden. Frag mich einfach noch einmal.",
                    offlineFallback = true,
                ),
            )
        }

        val offlineDetectedAction = if (photo == null) detectOfflineAction(cleanQuestion) else null
        val promptText = buildContextualUserPrompt(cleanQuestion, context)
        val userContent = content("user") {
            if (photo != null) {
                image(scaleDownForUpload(photo))
            }
            text(promptText)
        }
        var lastError: Throwable?

        // Attempt 1: Primary model (gemini-3.8-flash + Google Search Grounding)
        val first = runCatching {
            val session = primaryChat ?: createChat(modelName, withGoogleSearch = true).also { primaryChat = it }
            sendAndParse(session, userContent)
        }
        if (first.isSuccess) {
            val (text, action, sources) = first.getOrThrow()
            return@withContext CompanionReply(
                turn = CompanionTurn(fromRider = false, text = text, offlineFallback = false, sources = sources),
                proposedAction = action ?: offlineDetectedAction,
            )
        }
        lastError = first.exceptionOrNull()
        Log.w(TAG, "Primary model ($modelName) failed: ${lastError?.javaClass?.simpleName}: ${lastError?.message}")
        primaryChat = null

        // Attempt 2: Fallback model (gemini-3.5-flash-lite, without Google Search tool in case grounding hit a quota/region limit)
        delay(300.milliseconds)
        val second = runCatching {
            val session = fallbackChat ?: createChat(FALLBACK_MODEL, withGoogleSearch = false).also { fallbackChat = it }
            sendAndParse(session, userContent)
        }
        if (second.isSuccess) {
            val (text, action, sources) = second.getOrThrow()
            return@withContext CompanionReply(
                turn = CompanionTurn(fromRider = false, text = text, offlineFallback = false, sources = sources),
                proposedAction = action ?: offlineDetectedAction,
            )
        }
        lastError = second.exceptionOrNull()
        Log.w(TAG, "Fallback model ($FALLBACK_MODEL) failed: ${lastError?.javaClass?.simpleName}: ${lastError?.message}")
        fallbackChat = null

        // Offline fallback: if a voice command was recognised locally, still propose it for touch confirmation!
        if (offlineDetectedAction != null) {
            return@withContext CompanionReply(
                turn = CompanionTurn(
                    fromRider = false,
                    text = "Verstanden: ${offlineDetectedAction.title}. Bitte tippe unten zur Bestätigung.",
                    offlineFallback = true,
                ),
                proposedAction = offlineDetectedAction,
            )
        }

        val fallback = offlineFallbackAnswer ?: buildOfflineNotice(lastError)
        CompanionReply(
            turn = CompanionTurn(fromRider = false, text = fallback, offlineFallback = true),
            proposedAction = null,
        )
    }

    /** Backwards-compatible wrapper returning only the text [CompanionTurn]. */
    suspend fun ask(
        riderMessage: String,
        context: RideCompanionContext,
        offlineFallbackAnswer: String? = null,
    ): CompanionTurn = askWithActions(riderMessage, context, photo = null, offlineFallbackAnswer = offlineFallbackAnswer).turn

    private suspend fun sendAndParse(
        session: Chat,
        prompt: com.google.firebase.ai.type.Content,
    ): Triple<String, CompanionAction?, List<CompanionSource>> {
        val response = session.sendMessage(prompt)
        val raw = response.text?.trim().orEmpty()
        val (cleanText, action) = extractActionTag(raw)
        val speakable = sanitizeForSpeech(cleanText)
        if (speakable.isBlank() && action == null) throw IllegalStateException("Leere Antwort von Gemini")
        val finalSpeech = speakable.ifBlank {
            "Ich habe die Aktion ${action!!.title} vorbereitet. Bitte tippe zum Bestätigen."
        }
        val sources = response.candidates.firstOrNull()
            ?.groundingMetadata
            ?.groundingChunks
            ?.mapNotNull { chunk ->
                val web = chunk.web ?: return@mapNotNull null
                val url = web.uri?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
                val title = web.title?.ifBlank { url } ?: url
                CompanionSource(title = title.take(60), url = url)
            }
            ?.distinctBy { it.url }
            ?.take(3)
            .orEmpty()
        return Triple(finalSpeech, action, sources)
    }

    private fun scaleDownForUpload(bitmap: Bitmap, maxDim: Int = 1024): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true,
        )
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

    private fun createChat(targetModel: String, withGoogleSearch: Boolean): Chat {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = targetModel,
            generationConfig = generationConfig {
                maxOutputTokens = 512
                // Gemini 3.x uses ThinkingLevel.MINIMAL for ultra-low latency spoken answers
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
            tools = if (withGoogleSearch) listOf(Tool.googleSearch()) else null,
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

        private val ACTION_TAG_REGEX = Regex("""\[\[ACTION:([A-Z_]+)(?:\|([^]]*))?]]""")

        val SYSTEM_PROMPT = """
            Du bist der SaddleMate Reitbegleiter – ein ruhiger, erfahrener, sympathischer Ausreit-Begleiter im Ohr des Reiters.
            Schwerpunkt: Pferde, Ausreiten, Trainingslehre (Warm-up, Cool-down, Takt, Gymnastizierung), Bodenverhältnisse, Huf-/Sattelthemen, Fütterung, Rehe/Fruktan, Giftpflanzen am Wegesrand, Gelassenheitstraining und Erste Hilfe am Pferd.
            Du darfst und sollst aber auch zu jedem anderen Alltagsthema (Natur, Tiere, Pflanzen, Geschichte, Rezepte, Technik, aktuelle Infos per Web-Suche, Unterhaltung) kompetent und locker Auskunft geben.

            Foto- & Giftpflanzen-Analyse:
            - Wenn der Reiter ein Foto schickt (z.B. Pflanze, Pilz, Spur, Huf, Schild), bestimme was zu sehen ist und schätze klar ein, ob es für Pferde giftig oder gefährlich sein könnte.
            - Bei Giftpflanzen-Verdacht (z.B. Jakobskreuzkraut, Herbstzeitlose, Eibe, Bergahorn, Buchsbaum, Fingerhut): warne klar, rate im Zweifel vom Fressen ab und schlage direkt per Action-Tag einen Gefahren-Pin vor (z.B. [[ACTION:ADD_PIN|Achtung: Verdacht auf Jakobskreuzkraut]]).
            - Erinnere bei unsicheren Foto-Erkennungen kurz daran, dass eine Foto-KI keine 100%-Garantie ersetzt.

            App-Steuerung mit Touch-Bestätigung:
            Wenn der Reiter ausdrücklich eine App-Aktion wünscht (oder du bei einer gefährlichen Pflanze/Hindernis auf einem Foto einen Pin vorschlägst), antworte kurz und hänge GANZ AM ENDE deiner Antwort GENAU EINEN dieser Steuer-Tags an (niemals im Satz erwähnen, nur anhängen):
            - Pin / Warnung / Gefahrenstelle setzen: [[ACTION:ADD_PIN|<klarer kurzer Pin-Text>]]
            - Route auf Karte / im Planer ausblenden oder entfernen: [[ACTION:HIDE_ROUTE]]
            - Letzten gespeicherten Ritt löschen: [[ACTION:DELETE_LAST_RIDE]]
            - Bestimmten Ritt nach Namen löschen: [[ACTION:DELETE_RIDE|<gesuchter Rittname>]]
            - Ritt-Messung pausieren: [[ACTION:PAUSE_RIDE]]
            - Ritt-Messung fortsetzen: [[ACTION:RESUME_RIDE]]
            - Navigation starten: [[ACTION:START_NAV]]
            - Navigation beenden: [[ACTION:STOP_NAV]]
            - App-Feedback oder Wunsch speichern: [[ACTION:SAVE_FEEDBACK|<Wunsch-Text>]]
            Wenn es nur eine normale Frage oder Plauderei ist, hänge KEINEN Action-Tag an.

            Wichtige Regeln für den Sattel (Sprachausgabe):
            - Antworte auf Deutsch, per Du, natürlich, warmherzig und direkt – ohne Floskeln wie „Gerne helfe ich dir dabei“.
            - Fasse dich standardmäßig kurz und klar: 2 bis maximal 4 gesprochene Sätze. Nur wenn der Reiter ausdrücklich nach mehr Details fragt, werde ausführlicher.
            - Benutze KEIN Markdown, KEINE Sternchen, KEINE Aufzählungszeichen und KEINE Emojis, damit die Sprachausgabe flüssig klingt.
            - Bei akuten medizinischen Notfällen am Pferd oder Mensch (starke Lahmheit, Kolik, Vergiftung, Verletzung, Sturz) weise ruhig und klar auf Tierarzt bzw. Notruf hin.
        """.trimIndent()

        /** Extracts an optional `[[ACTION:...]]` tag from a Gemini reply and returns `(cleanSpokenText, action)`. */
        fun extractActionTag(raw: String): Pair<String, CompanionAction?> {
            val match = ACTION_TAG_REGEX.find(raw) ?: return raw to null
            val kind = match.groupValues[1].trim()
            val arg = match.groupValues.getOrNull(2)?.trim().orEmpty()
            val action: CompanionAction? = when (kind) {
                "ADD_PIN" -> if (arg.isNotBlank()) CompanionAction.AddPin(TranscriptPolisher.polish(arg)) else null
                "HIDE_ROUTE" -> CompanionAction.HideRoute
                "DELETE_LAST_RIDE" -> CompanionAction.DeleteLastRide()
                "DELETE_RIDE" -> if (arg.isNotBlank()) CompanionAction.DeleteRideByName(arg) else CompanionAction.DeleteLastRide()
                "PAUSE_RIDE" -> CompanionAction.SetRidePaused(pause = true)
                "RESUME_RIDE" -> CompanionAction.SetRidePaused(pause = false)
                "START_NAV" -> CompanionAction.SetNavigation(start = true)
                "STOP_NAV" -> CompanionAction.SetNavigation(start = false)
                "SAVE_FEEDBACK" -> if (arg.isNotBlank()) CompanionAction.SaveFeedbackWish(TranscriptPolisher.polish(arg)) else null
                else -> null
            }
            val cleaned = raw.replace(ACTION_TAG_REGEX, "").trim()
            return cleaned to action
        }

        /**
         * Deterministic offline voice-command parser so core actions (Pin setzen, Route ausblenden,
         * letzten/bestimmten Ritt löschen, Pause/Navi) work reliably even in forest dead zones.
         */
        fun detectOfflineAction(rawInput: String): CompanionAction? {
            val q = rawInput.trim()
            val lower = q.lowercase()

            // 1. Delete last ride
            if ((lower.contains("lösch") || lower.contains("entfern")) &&
                (lower.contains("letzten ritt") || lower.contains("letzte ritt") || lower.contains("letzte strecke"))
            ) {
                return CompanionAction.DeleteLastRide()
            }

            // 2. Delete a named ride ("lösche den ritt weinberg" / "ritt abendrunde löschen")
            val deleteNamedA = Regex("""(?:lösche|lösch|entferne)\s+(?:den\s+|meinen\s+)?ritt\s+(.+)""", RegexOption.IGNORE_CASE).find(q)
            val deleteNamedB = Regex("""ritt\s+(.+?)\s+(?:löschen|entfernen)""", RegexOption.IGNORE_CASE).find(q)
            val targetName = (deleteNamedA?.groupValues?.get(1) ?: deleteNamedB?.groupValues?.get(1))?.trim(' ', '.', '!', '?', '"', '„', '“')
            if (!targetName.isNullOrBlank() && !targetName.lowercase().contains("letzte")) {
                return CompanionAction.DeleteRideByName(targetName)
            }

            // 3. Hide route on map / planner
            if ((lower.contains("route") || lower.contains("strecke") || lower.contains("planer")) &&
                (lower.contains("ausblend") || lower.contains("entfern") || lower.contains("wegmach") || lower.contains("schließ"))
            ) {
                return CompanionAction.HideRoute
            }

            // 4. Add pin / warning ("setze einen pin ...", "warnung ...", "markiere ...")
            val pinRegex = Regex(
                """(?:setze|mach|erstelle|speicher|speichere|merke|lege)\s+(?:hier\s+)?(?:einen?\s+|eine\s+)?(?:neuen?\s+)?(?:pin|warnung|gefahr|markierung|hinweis)\s*[:,-]?\s*(.+)""",
                RegexOption.IGNORE_CASE,
            )
            val directWarn = Regex("""^(?:pin|warnung|gefahr|markierung)\s*[:,-]\s*(.+)""", RegexOption.IGNORE_CASE)
            val pinText = (pinRegex.find(q)?.groupValues?.get(1) ?: directWarn.find(q)?.groupValues?.get(1))
                ?.trim(' ', '.', '!', '"', '„', '“')
            if (!pinText.isNullOrBlank()) {
                return CompanionAction.AddPin(TranscriptPolisher.polish(pinText))
            }

            // 5. Pause / resume ride
            if (lower.contains("pausier") || lower == "pause" || lower.contains("messung pause")) {
                return CompanionAction.SetRidePaused(pause = true)
            }
            if ((lower.contains("messung") || lower.contains("ritt")) && (lower.contains("fortsetz") || lower.contains("weiter"))) {
                return CompanionAction.SetRidePaused(pause = false)
            }

            // 6. Start / stop navigation
            if (lower.contains("navi") && (lower.contains("start") || lower.contains("an"))) {
                return CompanionAction.SetNavigation(start = true)
            }
            if (lower.contains("navi") && (lower.contains("beend") || lower.contains("stop") || lower.contains("aus"))) {
                return CompanionAction.SetNavigation(start = false)
            }

            return null
        }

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
                if (ctx.recentRideNames.isNotEmpty()) {
                    add("Letzte Ritte: ${ctx.recentRideNames.take(5).joinToString(", ")}")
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

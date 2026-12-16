package com.example.saddlemate.aicompanion

/**
 * Snapshot of live riding context injected into the AI Riding Companion so Gemini knows
 * the horse, rider progress, warm-up state, recent rides, and surroundings without tight coupling to `:app`.
 * Designed to be shared across Android Mobile and future Wear OS / watchOS companions.
 */
data class RideCompanionContext(
    val horseName: String? = null,
    val horseAgeYears: Int? = null,
    val horseIsYoung: Boolean = false,
    val hasLaminitisHistory: Boolean = false,
    val kmUntilFarrier: Double? = null,
    val rideRunning: Boolean = false,
    val ridePaused: Boolean = false,
    val gaitLabel: String = "Stand",
    val speedKmh: Double = 0.0,
    val distanceKm: Double = 0.0,
    val remainingKm: Double? = null,
    val warmupMinutes: Int = 0,
    val requiredWarmupMinutes: Int = 10,
    val cooldownNeededMinutes: Int = 0,
    val welfareScore: Int = 100,
    val riderCalories: Int = 0,
    val horseCalories: Int = 0,
    val horseHeartRateBpm: Int? = null,
    val nextHazardLabel: String? = null,
    val nextHazardDistanceM: Int? = null,
    val activeRouteName: String? = null,
    val recentRideNames: List<String> = emptyList(),
)

/**
 * App actions proposed by the AI Riding Companion that ALWAYS require explicit touch confirmation
 * from the rider before executing (safe in the saddle, prevents accidental deletions or route changes).
 */
sealed class CompanionAction {
    abstract val title: String
    abstract val description: String
    abstract val confirmLabel: String
    abstract val isDestructive: Boolean

    /** Sets a new map/voice pin or hazard warning at the rider's current GPS position. */
    data class AddPin(
        val label: String,
        val suggestedCategory: String? = null,
    ) : CompanionAction() {
        override val title: String = "Pin / Warnung setzen"
        override val description: String = "An aktueller Position speichern: „$label“"
        override val confirmLabel: String = "Pin speichern"
        override val isDestructive: Boolean = false
    }

    /** Hides / clears the currently displayed route overlay on the map & planner. */
    data object HideRoute : CompanionAction() {
        override val title: String = "Route ausblenden"
        override val description: String = "Aktuelle Route und Vorschau von der Karte entfernen"
        override val confirmLabel: String = "Ausblenden"
        override val isDestructive: Boolean = false
    }

    /** Deletes the most recently recorded ride. */
    data class DeleteLastRide(
        val previewName: String? = null,
    ) : CompanionAction() {
        override val title: String = "Letzten Ritt löschen"
        override val description: String = if (!previewName.isNullOrBlank()) {
            "Letzten Ritt „$previewName“ endgültig löschen?"
        } else {
            "Zuletzt gespeicherten Ritt endgültig löschen?"
        }
        override val confirmLabel: String = "Endgültig löschen"
        override val isDestructive: Boolean = true
    }

    /** Deletes a specific ride matched by name or query. */
    data class DeleteRideByName(
        val query: String,
        val matchedRideId: String? = null,
        val matchedLabel: String? = null,
    ) : CompanionAction() {
        override val title: String = "Ritt löschen"
        override val description: String = if (!matchedLabel.isNullOrBlank()) {
            "Ritt „$matchedLabel“ endgültig löschen?"
        } else {
            "Ritt passend zu „$query“ endgültig löschen?"
        }
        override val confirmLabel: String = "Endgültig löschen"
        override val isDestructive: Boolean = true
    }

    /** Pauses or resumes live GPS measurement of the active ride. */
    data class SetRidePaused(val pause: Boolean) : CompanionAction() {
        override val title: String = if (pause) "Ritt pausieren" else "Messung fortsetzen"
        override val description: String = if (pause) {
            "GPS-Streckenmessung pausieren (Ritt bleibt aktiv)"
        } else {
            "GPS-Streckenmessung jetzt wieder starten"
        }
        override val confirmLabel: String = if (pause) "Pausieren" else "Weiter messen"
        override val isDestructive: Boolean = false
    }

    /** Starts or stops voice navigation on the currently shown route. */
    data class SetNavigation(val start: Boolean) : CompanionAction() {
        override val title: String = if (start) "Navigation starten" else "Navigation beenden"
        override val description: String = if (start) {
            "Sprach-Navigation entlang der aktuellen Route aktivieren"
        } else {
            "Laufende Sprach-Navigation beenden"
        }
        override val confirmLabel: String = if (start) "Navi starten" else "Navi beenden"
        override val isDestructive: Boolean = false
    }

    /** Saves a general feedback / feature wish note into Firestore backlog. */
    data class SaveFeedbackWish(val text: String) : CompanionAction() {
        override val title: String = "Feedback speichern"
        override val description: String = "Als Wunsch in die Datenbank aufnehmen: „$text“"
        override val confirmLabel: String = "Speichern"
        override val isDestructive: Boolean = false
    }
}

/** Web source returned by Google Search grounding when Gemini researched live online. */
data class CompanionSource(
    val title: String,
    val url: String,
)

/** Single turn in the conversational AI riding companion history. */
data class CompanionTurn(
    val id: Long = System.nanoTime(),
    val fromRider: Boolean,
    val text: String,
    val offlineFallback: Boolean = false,
    val attachedPhoto: android.graphics.Bitmap? = null,
    val sources: List<CompanionSource> = emptyList(),
)

/** Premium / subscription entitlement gate for the AI Companion module. */
interface CompanionEntitlement {
    /** Whether the conversational AI companion is unlocked (e.g. Premium / paid plan or preview). */
    val isUnlocked: Boolean
    val planLabel: String
}

/**
 * Default preview entitlement while testing before Play Billing launch.
 * Later swapped for a Google Play Billing / Firebase entitlement implementation without changing UI/engine.
 */
class PreviewCompanionEntitlement(
    override val isUnlocked: Boolean = true,
    override val planLabel: String = "Premium-Vorschau",
) : CompanionEntitlement

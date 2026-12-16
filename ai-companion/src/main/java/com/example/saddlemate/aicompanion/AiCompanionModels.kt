package com.example.saddlemate.aicompanion

/**
 * Snapshot of live riding context injected into the AI Riding Companion so Gemini knows
 * the horse, rider progress, warm-up state, and surroundings without tight coupling to `:app`.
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
)

/** Single turn in the conversational AI riding companion history. */
data class CompanionTurn(
    val id: Long = System.nanoTime(),
    val fromRider: Boolean,
    val text: String,
    val offlineFallback: Boolean = false,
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

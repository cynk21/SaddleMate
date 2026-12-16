package com.example.saddlemate.domain

/** Rider profile used for BMI & calorie estimation. Stored locally in [RideSettings]. */
data class RiderProfile(
    val name: String = "",
    val weightKg: Double = 70.0,
    val heightCm: Int = 175,
    val ageYears: Int = 35,
    val sex: String = "F", // "F" (Reiterin) or "M" (Reiter)
) {
    /** Body Mass Index (kg / m²), or 0.0 when height/weight are missing. */
    val bmi: Double
        get() {
            if (weightKg <= 0.0 || heightCm <= 0) return 0.0
            val hm = heightCm / 100.0
            return weightKg / (hm * hm)
        }

    /** German BMI category label. */
    val bmiCategory: String
        get() = when {
            bmi <= 0.0 -> "—"
            bmi < 18.5 -> "Untergewicht"
            bmi < 25.0 -> "Normalgewicht"
            bmi < 30.0 -> "Leichtes Übergewicht"
            else -> "Übergewicht"
        }

    /** Basal metabolic rate (Mifflin-St Jeor, kcal/day), used to refine calorie estimation. */
    val bmrKcalPerDay: Double
        get() {
            val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears
            return (if (sex == "M") base + 5.0 else base - 161.0).coerceAtLeast(900.0)
        }
}

/** Estimated calories burned during a ride for rider and horse. */
data class CalorieEstimate(
    val riderKcal: Int,
    val horseKcal: Int,
)

/**
 * Estimates energy spent during a ride from the gait breakdown, rider profile (weight, height/BMI,
 * age, sex), and horse weight. Pure logic, no Android dependencies, unit-testable.
 *
 * Uses standard MET values for horseback riding by gait (walk ~3.8, trot ~5.8, canter/gallop ~7.3,
 * standstill ~1.3), optionally refined by Mifflin-St Jeor BMR when a full [RiderProfile] is passed.
 */
object CalorieCalculator {

    private const val DEFAULT_RIDER_KG = 70.0
    private const val DEFAULT_HORSE_KG = 500.0

    fun estimate(
        gaitTimeMs: Map<Gait, Long>,
        riderWeightKg: Double,
        horseWeightKg: Double,
        riderProfile: RiderProfile? = null,
    ): CalorieEstimate {
        val riderKg = if (riderWeightKg > 0.0) riderWeightKg else DEFAULT_RIDER_KG
        val horseKg = if (horseWeightKg > 0.0) horseWeightKg else DEFAULT_HORSE_KG
        // BMR-to-weight adjustment factor stays near 1.0 (0.85..1.15) so BMI/height/age refine kcal realistically.
        val bmrHourlyFactor = if (riderProfile != null && riderProfile.weightKg > 0.0 && riderProfile.heightCm > 0) {
            ((riderProfile.bmrKcalPerDay / 24.0) / riderKg).coerceIn(0.85, 1.15)
        } else {
            1.0
        }

        var riderKcal = 0.0
        var horseKcal = 0.0
        for ((gait, ms) in gaitTimeMs) {
            if (ms <= 0L) continue
            val hours = ms / 3_600_000.0
            val minutes = ms / 60_000.0
            riderKcal += riderMet(gait) * riderKg * bmrHourlyFactor * hours
            // Per 500 kg horse: walk ~25 kcal/min, trot ~65, canter ~110, gallop ~160, stand ~7
            horseKcal += horseKcalPerMin500(gait) * (horseKg / DEFAULT_HORSE_KG) * minutes
        }
        return CalorieEstimate(
            riderKcal = kotlin.math.round(riderKcal).toInt(),
            horseKcal = kotlin.math.round(horseKcal).toInt(),
        )
    }

    private fun riderMet(gait: Gait): Double = when (gait) {
        Gait.STANDSTILL -> 1.3
        Gait.WALK -> 3.8
        Gait.TROT -> 5.8
        Gait.CANTER -> 7.3
        Gait.GALLOP -> 8.0
    }

    private fun horseKcalPerMin500(gait: Gait): Double = when (gait) {
        Gait.STANDSTILL -> 7.0
        Gait.WALK -> 25.0
        Gait.TROT -> 65.0
        Gait.CANTER -> 110.0
        Gait.GALLOP -> 160.0
    }
}

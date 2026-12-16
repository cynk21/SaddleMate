package com.example.saddlemate.domain

import java.util.Calendar

enum class RiskLevel { LOW, MEDIUM, HIGH }

data class WeatherConditions(
    val temperatureC: Double,
    val humidityPct: Int,
    val nightMinTempC: Double,
    val sunny: Boolean,
    val radiationWm2: Double = if (sunny) 450.0 else 120.0,
    val rainMm24h: Double = 2.0,
    val monthOfYear: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    val hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
    val weatherCode: Int? = null,
    val isLiveWeather: Boolean = false,
    val locationLabel: String = "",
    val updatedAtMillis: Long = 0L,
)

data class WeatherShieldReport(
    val thermalStressIndex: Double,
    val heatRisk: RiskLevel,
    val fructanRisk: RiskLevel,
    val warnings: List<String>,
    val fructanCalendarNote: String = "",
    val grazingTip: String = "",
)

/**
 * Science-based Fructan Calendar & Heat Stress traffic light (Fruktan-Kalender & Hitzestress-Ampel).
 *
 * - Heat stress: Thermal Stress Index (tempC + 0.1 * humidityPct, equine barn guideline).
 * - Fructan model: combines overnight frost/cold (< 5 °C / < 8 °C), solar radiation / sunshine,
 *   drought stress (low rain + warm/sunny), and seasonal fructan calendar peaks (Spring Apr–Jun,
 *   Autumn Sep–Nov, and midday–afternoon accumulation).
 */
object WeatherShield {

    fun evaluate(conditions: WeatherConditions, hasLaminitisHistory: Boolean): WeatherShieldReport {
        val tsi = conditions.temperatureC + conditions.humidityPct * 0.1
        val heatRisk = when {
            conditions.temperatureC >= 30.0 || tsi >= 37.0 -> RiskLevel.HIGH
            conditions.temperatureC >= 24.0 || tsi >= 31.0 -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val isHighFructanSeason = conditions.monthOfYear in listOf(3, 4, 5, 6, 9, 10, 11)
        val strongSun = conditions.sunny || conditions.radiationWm2 >= 350.0
        val droughtStress = conditions.rainMm24h < 0.5 && conditions.temperatureC >= 22.0 && strongSun

        val fructanRisk = when {
            conditions.nightMinTempC < 5.0 && strongSun -> RiskLevel.HIGH
            conditions.nightMinTempC < 2.0 -> RiskLevel.HIGH
            conditions.nightMinTempC < 8.0 && strongSun && isHighFructanSeason -> RiskLevel.HIGH
            conditions.nightMinTempC < 8.0 && strongSun -> RiskLevel.MEDIUM
            droughtStress && isHighFructanSeason -> RiskLevel.MEDIUM
            conditions.temperatureC < 10.0 && strongSun -> RiskLevel.MEDIUM
            else -> RiskLevel.LOW
        }

        val seasonNote = when (conditions.monthOfYear) {
            in 3..6 -> "Frühjahr (Fruktan-Hochsaison: starkes Graswachstum + kühle Nächte)"
            in 7..8 -> "Sommer (Fruktan-Gefahr v. a. bei Trockenheit & starker Sonne)"
            in 9..11 -> "Herbst (2. Fruktan-Peak durch Bodenfrost & Herbstsonne)"
            else -> "Winter (Achtung bei Frost + Sonne auf kurzem Gras)"
        }

        val grazingTip = when (fructanRisk) {
            RiskLevel.HIGH -> if (hasLaminitisHistory) {
                "Rehe-Pferd: Heute kein freier Weidegang (nur Heu / Fressbremse)."
            } else {
                "Weidegang stark verkürzen – bestes Fenster: bedeckt oder spät nachts."
            }
            RiskLevel.MEDIUM -> if (hasLaminitisHistory) {
                "Rehe-Pferd: Weidezeit streng begrenzen (am besten frühmorgens bei Wolken)."
            } else {
                "Anweiden langsam dosieren; nachmittags steigen die Fruktanwerte."
            }
            RiskLevel.LOW -> "Günstige Bedingungen für Weidegang – normale Rationen ok."
        }

        val warnings = mutableListOf<String>()
        if (heatRisk == RiskLevel.HIGH) {
            warnings += "Hitzestress hoch (${conditions.temperatureC.toInt()}°C, ${conditions.humidityPct}%): Tempo reduzieren, Pausen & Wasser."
        } else if (heatRisk == RiskLevel.MEDIUM) {
            warnings += "Wärmebelastung mittel: ausreichend Schrittpausen einplanen."
        }
        if (hasLaminitisHistory && fructanRisk == RiskLevel.HIGH) {
            warnings += "Fruktan-Alarm (kalte Nacht + Sonne): Rehe-Pferd nicht unkontrolliert grasen lassen!"
        } else if (hasLaminitisHistory && fructanRisk == RiskLevel.MEDIUM) {
            warnings += "Fruktan mittel: Weidezeit für Rehe-Pferd begrenzen."
        } else if (fructanRisk == RiskLevel.HIGH) {
            warnings += "Fruktan-Risiko heute hoch (Nacht ${conditions.nightMinTempC.toInt()}°C + Sonne): auch gesunde Pferde maßvoll anweiden."
        }

        return WeatherShieldReport(
            thermalStressIndex = tsi,
            heatRisk = heatRisk,
            fructanRisk = fructanRisk,
            warnings = warnings,
            fructanCalendarNote = seasonNote,
            grazingTip = grazingTip,
        )
    }

    /** German human-readable label for a WMO weather code returned by Open-Meteo. */
    fun wmoLabelGerman(code: Int?): String = when (code) {
        0 -> "Klar / Sonnig"
        1, 2 -> "Leicht bewölkt"
        3 -> "Bewölkt"
        45, 48 -> "Nebel"
        51, 53, 55 -> "Nieselregen"
        61, 63, 65 -> "Regen"
        71, 73, 75, 77 -> "Schnee"
        80, 81, 82 -> "Regenschauer"
        95, 96, 99 -> "Gewitter"
        else -> "Wetterdaten"
    }
}

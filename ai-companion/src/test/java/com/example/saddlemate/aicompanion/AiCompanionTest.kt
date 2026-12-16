package com.example.saddlemate.aicompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCompanionTest {

    @Test
    fun transcriptPolisher_fixesRealVoskTrailMistakesAndCapitalizes() {
        val raw = "achtung hier sind q beiden und der zaunes defekt"
        assertEquals("Achtung: Hier sind Kuhweiden und der Zaun ist defekt", TranscriptPolisher.polish(raw))
    }

    @Test
    fun transcriptPolisher_removesFillersAndDuplicateWords() {
        val raw = "ähm der der schotter weg ist sehr tief"
        assertEquals("Der Schotterweg ist sehr tief", TranscriptPolisher.polish(raw))
    }

    @Test
    fun sanitizeForSpeech_stripsMarkdownAndBulletArtifacts() {
        val raw = "**Tipp:**\n- Erst **10 Minuten** Schritt!\n- Dann *locker* antraben."
        val cleaned = RideAiCompanionEngine.sanitizeForSpeech(raw)
        assertFalse(cleaned.contains("*"))
        assertFalse(cleaned.contains("- "))
        assertTrue(cleaned.contains("Erst 10 Minuten Schritt!"))
    }

    @Test
    fun buildContextualUserPrompt_includesHorseAndRideFacts() {
        val ctx = RideCompanionContext(
            horseName = "Ben",
            horseAgeYears = 12,
            hasLaminitisHistory = true,
            rideRunning = true,
            gaitLabel = "Trab",
            speedKmh = 11.4,
            distanceKm = 3.2,
            warmupMinutes = 11,
            requiredWarmupMinutes = 10,
            riderCalories = 185,
            horseCalories = 1200,
        )
        val prompt = RideAiCompanionEngine.buildContextualUserPrompt("Darf ich jetzt galoppieren?", ctx)
        assertTrue(prompt.contains("Ben"))
        assertTrue(prompt.contains("Rehe-Historie"))
        assertTrue(prompt.contains("Trab"))
        assertTrue(prompt.contains("Darf ich jetzt galoppieren?"))
    }

    @Test
    fun extractActionTag_parsesAddPinAndStripsTagFromSpeech() {
        val raw = "Soll ich die Warnung setzen? Tippe zum Bestätigen. [[ACTION:ADD_PIN|baum liegt quer über dem wald weg]]"
        val (speech, action) = RideAiCompanionEngine.extractActionTag(raw)
        assertFalse(speech.contains("ACTION"))
        assertTrue(speech.contains("Warnung"))
        assertTrue(action is CompanionAction.AddPin)
        assertEquals("Baum liegt quer über dem Waldweg", (action as CompanionAction.AddPin).label)
    }

    @Test
    fun extractActionTag_parsesHideRouteAndDeleteRides() {
        val (_, hide) = RideAiCompanionEngine.extractActionTag("Okay, ausblenden? [[ACTION:HIDE_ROUTE]]")
        assertEquals(CompanionAction.HideRoute, hide)

        val (_, delLast) = RideAiCompanionEngine.extractActionTag("Wirklich löschen? [[ACTION:DELETE_LAST_RIDE]]")
        assertTrue(delLast is CompanionAction.DeleteLastRide)

        val (_, delNamed) = RideAiCompanionEngine.extractActionTag("Löschen? [[ACTION:DELETE_RIDE|Abendrunde]]")
        assertTrue(delNamed is CompanionAction.DeleteRideByName)
        assertEquals("Abendrunde", (delNamed as CompanionAction.DeleteRideByName).query)
    }

    @Test
    fun detectOfflineAction_understandsGermanVoiceCommandsWithoutNetwork() {
        val pin = RideAiCompanionEngine.detectOfflineAction("Setze einen Pin: Hund hinter dem Zaun")
        assertTrue(pin is CompanionAction.AddPin)
        assertEquals("Hund hinter dem Zaun", (pin as CompanionAction.AddPin).label)

        assertEquals(
            CompanionAction.HideRoute,
            RideAiCompanionEngine.detectOfflineAction("Bitte die Route ausblenden"),
        )
        assertTrue(
            RideAiCompanionEngine.detectOfflineAction("Lösche meinen letzten Ritt") is CompanionAction.DeleteLastRide,
        )
        val named = RideAiCompanionEngine.detectOfflineAction("Lösche den Ritt Weinberg")
        assertTrue(named is CompanionAction.DeleteRideByName)
        assertEquals("Weinberg", (named as CompanionAction.DeleteRideByName).query)
    }
}

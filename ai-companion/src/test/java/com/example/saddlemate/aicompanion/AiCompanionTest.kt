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
}

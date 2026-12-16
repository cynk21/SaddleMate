package com.example.saddlemate.aicompanion

/**
 * Deterministic, 100% offline transcript smoother for noisy Vosk German speech recognition
 * (wind noise / saddle recording). Always runs for ALL users (Free & Premium) so pins and
 * spoken messages read cleanly immediately, even in forest dead zones.
 */
object TranscriptPolisher {

    private val commonFixes: List<Pair<Regex, String>> = listOf(
        // Real observed Vosk misrecognitions on equestrian trails
        Regex("""\bq\s+beiden\b""", RegexOption.IGNORE_CASE) to "Kuhweiden",
        Regex("""\bq\s+weide\b""", RegexOption.IGNORE_CASE) to "Kuhweide",
        Regex("""\bku\s+weide\b""", RegexOption.IGNORE_CASE) to "Kuhweide",
        Regex("""\bzaunes\b""", RegexOption.IGNORE_CASE) to "Zaun ist",
        Regex("""\bzaun\s+es\b""", RegexOption.IGNORE_CASE) to "Zaun ist",
        Regex("""\bgalopp\s+strecke\b""", RegexOption.IGNORE_CASE) to "Galoppstrecke",
        Regex("""\bwald\s+weg\b""", RegexOption.IGNORE_CASE) to "Waldweg",
        Regex("""\bfeld\s+weg\b""", RegexOption.IGNORE_CASE) to "Feldweg",
        Regex("""\breit\s+weg\b""", RegexOption.IGNORE_CASE) to "Reitweg",
        Regex("""\bschotter\s+weg\b""", RegexOption.IGNORE_CASE) to "Schotterweg",
        Regex("""\bsand\s+weg\b""", RegexOption.IGNORE_CASE) to "Sandweg",
        Regex("""\bstraßen\s+querung\b""", RegexOption.IGNORE_CASE) to "Straßenquerung",
        Regex("""\bwasser\s+stelle\b""", RegexOption.IGNORE_CASE) to "Wasserstelle",
        Regex("""\breit\s+und\s+fall\b""", RegexOption.IGNORE_CASE) to "Reitunfall",
        Regex("""\bhuf\s+schmied\b""", RegexOption.IGNORE_CASE) to "Hufschmied",
        Regex("""\bwarm\s+geritten\b""", RegexOption.IGNORE_CASE) to "warmgeritten",
        Regex("""\btrocken\s+reiten\b""", RegexOption.IGNORE_CASE) to "trockenreiten",
    )

    private val leadingFillers = Regex("""^(ähm+|äh+|öhm+|hmm+|hm+)\s+""", RegexOption.IGNORE_CASE)
    private val inlineFillers = Regex("""\s+(ähm+|äh+|öhm+)\s+""", RegexOption.IGNORE_CASE)
    private val multiSpaces = Regex("""\s+""")

    /** Polishes a raw Vosk German transcript into clean, readable German text. */
    fun polish(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""

        text = text.replace(leadingFillers, "")
        text = text.replace(inlineFillers, " ")

        for ((pattern, replacement) in commonFixes) {
            text = text.replace(pattern, replacement)
        }

        // Collapse accidental consecutive duplicate words ("der der Zaun" -> "der Zaun")
        text = text.replace(Regex("""\b(\p{L}+)\s+\1\b""", RegexOption.IGNORE_CASE), "$1")
        text = text.replace(multiSpaces, " ").trim()
        if (text.isEmpty()) return ""

        // Capitalise leading warning keyword with colon ("achtung ..." -> "Achtung: ...")
        if (text.lowercase().startsWith("achtung ") && !text.lowercase().startsWith("achtung:")) {
            val rest = text.substring("achtung ".length).trim()
            text = if (rest.isNotEmpty()) {
                "Achtung: " + rest.replaceFirstChar { it.uppercase() }
            } else {
                "Achtung"
            }
        } else {
            text = text.replaceFirstChar { it.uppercase() }
        }

        return text
    }
}

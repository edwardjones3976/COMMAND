package com.command.cloud

/**
 * Pure-Kotlin offline parser that turns local dictation or typed debrief notes
 * into [StructuredMissionNotes] without any network or Firebase dependency.
 */
object OfflineDebriefParser {
    private val SPLIT_DELIMITERS = Regex("""[\r\n.;]+""")
    private val BULLET_PREFIX = Regex("""^\s*([-*\u2022]|\d+[.)])\s*""")
    private val MILESTONE_HINTS = Regex("""\b(by|before|deadline|today|tonight|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}(:\d{2})?\s*(am|pm))\b""", RegexOption.IGNORE_CASE)

    fun parse(rawText: String, recordingDurationMs: Long = 0L): StructuredMissionNotes {
        val cleaned = rawText.trim()
        if (cleaned.isBlank()) {
            val seconds = (recordingDurationMs / 1000L).coerceAtLeast(1L)
            return StructuredMissionNotes(
                rawTranscript = "",
                executiveSummary = "Offline voice debrief recorded (${seconds}s). Add or dictate an action note to seed a mission.",
                actionDirectives = emptyList(),
                targetMilestones = emptyList(),
            )
        }

        val segments = cleaned
            .split(SPLIT_DELIMITERS)
            .map { it.replace(BULLET_PREFIX, "").trim() }
            .filter { it.isNotBlank() }

        val summary = segments.firstOrNull()?.take(180) ?: cleaned.take(180)
        val milestones = segments.filter { MILESTONE_HINTS.containsMatchIn(it) }.distinct().take(4)
        val directives = (segments.filterNot { it in milestones }.ifEmpty { segments }).distinct().take(5)

        return StructuredMissionNotes(
            rawTranscript = cleaned,
            executiveSummary = summary,
            actionDirectives = directives,
            targetMilestones = milestones,
        )
    }
}

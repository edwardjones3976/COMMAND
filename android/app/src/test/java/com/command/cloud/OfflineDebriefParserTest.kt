package com.command.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDebriefParserTest {
    @Test
    fun `parse extracts summary, directives, and time-hinted milestones offline`() {
        val notes = OfflineDebriefParser.parse(
            """
            Ship the quarterly report.
            Email draft to finance by Friday 5pm.
            Review numbers with Alex
            """.trimIndent(),
        )
        assertEquals("Ship the quarterly report", notes.executiveSummary)
        assertEquals(listOf("Email draft to finance by Friday 5pm"), notes.targetMilestones)
        assertEquals(listOf("Ship the quarterly report", "Review numbers with Alex"), notes.actionDirectives)
    }

    @Test
    fun `parse handles blank transcript safely`() {
        val notes = OfflineDebriefParser.parse("   ", recordingDurationMs = 12_000L)
        assertEquals("", notes.rawTranscript)
        assertTrue(notes.executiveSummary.contains("12s"))
        assertTrue(notes.actionDirectives.isEmpty())
    }
}

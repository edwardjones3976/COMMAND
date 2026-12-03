package com.command.cloud

import org.junit.Assert.assertEquals
import org.junit.Test

class DebriefClipTextTest {

    @Test
    fun `every directive is its own bullet, the first one too`() {
        assertEquals("Summary.\n\n- One\n- Two", debriefClipText("Summary.", listOf("One", "Two")))
    }

    @Test
    fun `with no directives only the summary is copied`() {
        assertEquals("Summary.", debriefClipText("Summary.", emptyList()))
    }
}

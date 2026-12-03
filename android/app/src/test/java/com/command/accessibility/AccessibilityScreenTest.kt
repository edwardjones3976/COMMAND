package com.command.accessibility

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import com.command.ui.theme.CommandTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The accessibility page (M13c): it names every accessible alternative the ring screen has, with a heading each, and Back leaves it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class AccessibilityScreenTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `the page names each alternative under its own heading, and Back leaves it`() {
        var back = 0
        compose.setContent { CommandTheme(darkTheme = true) { AccessibilityScreen(onBack = { back++ }) } }

        compose.onNodeWithText("Accessibility").assertIsDisplayed()
        val headings = listOf(
            "Safety silence, always one tap",
            "If you cannot hold a finger down",
            "Typing and the numbers",
            "Scanning a code or touching a tag",
            "Saying a phrase",
            "Seeing what the alarm says",
            "Choosing the way",
        )
        headings.forEachIndexed { index, heading ->
            compose.onNodeWithTag(AccessibilityTags.LIST).performScrollToNode(hasText(heading))
            compose.onNodeWithTag(AccessibilityTags.section(index)).assertIsDisplayed()
            compose.onNodeWithText(heading).assertIsDisplayed()
        }
        // The words on the page are the words on the ring screen.
        compose.onNodeWithTag(AccessibilityTags.LIST).performScrollToNode(hasText("I cannot hold: confirm instead", substring = true))
        compose.onNodeWithTag(AccessibilityTags.LIST).performScrollToNode(hasText("Cannot speak? Type a phrase instead", substring = true))

        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
    }
}

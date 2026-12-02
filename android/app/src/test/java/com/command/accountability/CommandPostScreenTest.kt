package com.command.accountability

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.command.ui.theme.CommandTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h3000dp-xhdpi")
class CommandPostScreenTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `command post displays mission details, chained routine steps, and countdown timer`() {
        val state = CommandPostUiState(
            occurrenceId = "occ_123",
            missionTitle = "Sprint Planning Focus",
            firstAction = "Open backlog sheet",
            currentStepIndex = 1,
            stepSecondsRemaining = 180,
            totalSecondsRemaining = 1500,
            isFocusShieldActive = false,
            coachMessage = "Station initialized. Execute first micro-action.",
        )

        compose.setContent {
            CommandTheme(darkTheme = true) {
                CommandPostScreen(
                    state = state,
                    onToggleFocusShield = {},
                    onOpenEvidence = {},
                    onDismissEvidence = {},
                    onConfirmEvidence = {},
                    onOpenPenance = {},
                    onDismissPenance = {},
                    onCompletePenance = {},
                    onForfeit = {},
                    onCompleteDirectly = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Sprint Planning Focus").assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.TIMER).assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.STEP_CARD_PREFIX + "0").assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.STEP_CARD_PREFIX + "1").assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.STEP_CARD_PREFIX + "2").assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.BTN_SUBMIT_PROOF).assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.BTN_COMPLETE).assertIsDisplayed()
        compose.onNodeWithTag(CommandPostTags.BTN_WAIVER).assertIsDisplayed()
    }

    @Test
    fun `focus shield does not claim pinning before Android confirms`() {
        var toggled = false
        val state = CommandPostUiState(
            occurrenceId = "occ_123",
            missionTitle = "Focus Block",
            isFocusShieldActive = false,
        )

        compose.setContent {
            CommandTheme(darkTheme = true) {
                CommandPostScreen(
                    state = state,
                    onToggleFocusShield = { toggled = it },
                    onOpenEvidence = {},
                    onDismissEvidence = {},
                    onConfirmEvidence = {},
                    onOpenPenance = {},
                    onDismissPenance = {},
                    onCompletePenance = {},
                    onForfeit = {},
                    onCompleteDirectly = {},
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag(CommandPostTags.SHIELD_TOGGLE).assertIsOff()
        compose.onNodeWithTag(CommandPostTags.SHIELD_TOGGLE).performClick()
        org.junit.Assert.assertFalse(toggled)
    }

    @Test
    fun `submitting proof triggers confirmation callback`() {
        var completeDirectlyCalled = false
        var openEvidenceCalled = false
        val state = CommandPostUiState(
            occurrenceId = "occ_123",
            missionTitle = "Focus Block",
        )

        compose.setContent {
            CommandTheme(darkTheme = true) {
                CommandPostScreen(
                    state = state,
                    onToggleFocusShield = {},
                    onOpenEvidence = { openEvidenceCalled = true },
                    onDismissEvidence = {},
                    onConfirmEvidence = {},
                    onOpenPenance = {},
                    onDismissPenance = {},
                    onCompletePenance = {},
                    onForfeit = {},
                    onCompleteDirectly = { completeDirectlyCalled = true },
                    onBack = {},
                )
            }
        }

        compose.onNodeWithTag(CommandPostTags.BTN_SUBMIT_PROOF).performClick()
        assertTrue(openEvidenceCalled)

        compose.onNodeWithTag(CommandPostTags.BTN_COMPLETE).performClick()
        assertTrue(completeDirectlyCalled)
    }
}

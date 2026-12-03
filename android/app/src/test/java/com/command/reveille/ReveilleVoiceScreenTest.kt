package com.command.reveille

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.command.domain.handshake.TryId
import com.command.ui.theme.CommandTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The ring screen's phrase to say, with no view model and no microphone: a fake listener stands in for the recogniser and hears what the test says. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class ReveilleVoiceScreenTest {

    @get:Rule val compose = createComposeRule()

    private class Recorder {
        val listen = ArrayList<TryId>()
        val heard = ArrayList<Pair<TryId, Heard>>()
        val unavailable = ArrayList<TryId>()
        var silenced = 0

        fun actions() = ReveilleActions(
            onHoldCompleted = { _, _, _ -> },
            onHoldReleasedEarly = { _, _, _ -> },
            onAssistiveConfirmed = {},
            onVoiceListen = { listen += it },
            onVoiceHeard = { at, h -> heard += at to h },
            onVoiceUnavailable = { unavailable += it },
            onSilence = { silenced++ },
            onResume = {}, onStarted = {}, onDelay = {}, onSkip = {}, onClose = {},
        )
    }

    private fun voice(tryNo: Int = 1, triesLeft: Int = 3, mistaken: Boolean = false, listening: Boolean = false, heardNothing: Boolean = false) =
        Challenge.Voice(TryId(0, tryNo), PHRASE, triesLeft, mistaken, listening, heardNothing)

    private fun firing(challenge: Challenge) = ReveilleUiState.Firing("occ-1", "Write the report", challenge, prompt = "Up you get.")

    private fun show(state: ReveilleUiState.Firing, r: Recorder, listener: FakeVoiceListener = FakeVoiceListener()) {
        compose.setContent {
            CommandTheme(darkTheme = true) {
                CompositionLocalProvider(LocalVoiceListener provides listener) { ReveilleContent(state, null, emptyList(), r.actions(), {}, {}) }
            }
        }
    }

    @Test
    fun showsThePhraseSpeakAndTheWayOut() {
        val listener = FakeVoiceListener()
        show(firing(voice()), Recorder(), listener)

        compose.onNodeWithTag(ReveilleTags.VOICE_AREA).assertIsDisplayed()
        compose.onNodeWithText("Say this phrase").assertIsDisplayed()
        compose.onNodeWithTag(ReveilleTags.VOICE_PHRASE).assertIsDisplayed()
        compose.onNodeWithText(PHRASE).assertIsDisplayed()
        compose.onNodeWithText("Tap Speak, then say the phrase out loud", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(ReveilleTags.VOICE_SPEAK).assertIsDisplayed().assertIsEnabled().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(ReveilleTags.VOICE_CANNOT_SPEAK).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(ReveilleTags.SILENCE).assertIsDisplayed()
        compose.onNodeWithTag(ReveilleTags.MISTAKEN).assertDoesNotExist()
        compose.runOnIdle { assertEquals("nothing listens until Speak is tapped", 0, listener.started) }
    }

    @Test
    fun speakAsksToListenForTheTryOnScreen() {
        val r = Recorder()
        show(firing(voice(tryNo = 2, triesLeft = 2, mistaken = true)), r)

        compose.onNodeWithTag(ReveilleTags.VOICE_SPEAK).performClick()

        assertEquals(listOf(TryId(0, 2)), r.listen)
        assertTrue(r.heard.isEmpty())
        assertEquals(0, r.silenced)
    }

    @Test
    fun whileListeningTheListenerIsOnAndItsAnswerCarriesTheTry() {
        val r = Recorder()
        val listener = FakeVoiceListener()
        show(firing(voice(listening = true)), r, listener)

        compose.onNodeWithTag(ReveilleTags.VOICE_LISTENING).assertIsDisplayed()
        compose.onNodeWithTag(ReveilleTags.VOICE_SPEAK).assertIsNotEnabled()
        compose.onNodeWithTag(ReveilleTags.SILENCE).assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, listener.open)
            listener.answer(Heard.Nothing)
        }
        assertEquals(listOf(TryId(0, 1) to Heard.Nothing), r.heard)
    }

    @Test
    fun theListenerGoesWhenTheScreenStopsListening() {
        val listener = FakeVoiceListener()
        var challenge by mutableStateOf<Challenge>(voice(listening = true))
        val r = Recorder()
        compose.setContent {
            CommandTheme(darkTheme = true) {
                CompositionLocalProvider(LocalVoiceListener provides listener) {
                    ReveilleContent(firing(challenge), null, emptyList(), r.actions(), {}, {})
                }
            }
        }
        compose.runOnIdle { assertEquals(1, listener.open) }

        challenge = voice(listening = false, heardNothing = true)

        compose.runOnIdle { assertEquals(0, listener.open) }
        compose.onNodeWithTag(ReveilleTags.VOICE_HEARD_NOTHING).assertIsDisplayed()
        compose.onNodeWithText("That did not use a try", substring = true).assertIsDisplayed()
    }

    @Test
    fun aWrongPhraseSaysSoWithTheTriesLeft() {
        show(firing(voice(tryNo = 2, triesLeft = 2, mistaken = true)), Recorder())

        compose.onNodeWithTag(ReveilleTags.MISTAKEN).assertIsDisplayed()
        compose.onNodeWithText("That was not the phrase. 2 tries left.").assertIsDisplayed()
    }

    @Test
    fun cannotSpeakReportsTheTryAndIsNotASilence() {
        val r = Recorder()
        show(firing(voice(listening = true)), r)

        compose.onNodeWithTag(ReveilleTags.VOICE_CANNOT_SPEAK).performClick()

        assertEquals(listOf(TryId(0, 1)), r.unavailable)
        assertEquals(0, r.silenced)
    }

    @Test
    fun safetySilenceIsStillOneTap() {
        val r = Recorder()
        show(firing(voice(listening = true)), r)

        compose.onNodeWithTag(ReveilleTags.SILENCE).performClick()

        assertEquals(1, r.silenced)
    }

    private companion object {
        const val PHRASE = "Up and moving now"
    }
}

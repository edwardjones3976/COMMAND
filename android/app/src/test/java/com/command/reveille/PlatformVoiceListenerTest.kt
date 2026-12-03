package com.command.reveille

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the phone's recogniser's errors mean for the voice handshake (M13c): silence and speech it could not make out are nothing heard (never a
 * try); everything else means it cannot be used now, and the step is asked as typing. And what was heard never shows in a log line.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformVoiceListenerTest {

    @Test
    fun `silence and nothing understood are nothing heard`() {
        assertEquals(Heard.Nothing, PlatformVoiceListener.outcomeOf(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(Heard.Nothing, PlatformVoiceListener.outcomeOf(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
    }

    @Test
    fun `every other error means the recogniser cannot be used now`() {
        val others = listOf(
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_CLIENT,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
            SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
            12345,
        )
        for (error in others) assertEquals("error $error", Heard.Unavailable, PlatformVoiceListener.outcomeOf(error))
    }

    @Test
    fun `what was heard never shows when the answer is printed`() {
        val heard = Heard.Words(listOf("my secret words", "my secret word"))
        assertEquals("Heard.Words(2 guesses)", heard.toString())
        assertFalse("secret" in "$heard")
    }
}

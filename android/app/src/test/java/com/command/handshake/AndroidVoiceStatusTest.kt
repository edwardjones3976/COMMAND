package com.command.handshake

import android.app.Application
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The phone's speech recognition as the voice handshake reads it (M13c): what it asks the recogniser for, which installed languages count, and
 * the phones it never asks at all. The recogniser itself cannot run under Robolectric; what it answers is left to DC2 on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AndroidVoiceStatusTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [32])
    fun `before Android 13 a phone cannot say whether its language is there, so it cannot listen`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, true)
        assertEquals(VoiceAvailability.NONE, runBlocking { AndroidVoiceStatus(app).availability() })
    }

    @Test
    @Config(sdk = [36])
    fun `a phone without a microphone cannot listen`() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_MICROPHONE, false)
        assertEquals(VoiceAvailability.NONE, runBlocking { AndroidVoiceStatus(app).availability() })
    }

    @Test
    @Config(sdk = [36])
    fun `the recogniser is asked for the phone's language, several guesses, on the phone`() {
        val intent = VoiceIntents.recognize(Locale.forLanguageTag("en-GB"))
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
        assertEquals("en-GB", intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        assertEquals(VoiceIntents.MAX_RESULTS, intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0))
        assertFalse(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
    }

    @Test
    fun `the recogniser listens in the phrases' language, keeping the phone's region when the phone speaks it`() {
        // The phrases are English resources: a Spanish phone still shows them in English, so it must listen for English (amendment 45).
        assertEquals("en", VoiceIntents.phraseLocale(app, Locale.forLanguageTag("es-ES")).toLanguageTag())
        assertEquals("en-GB", VoiceIntents.phraseLocale(app, Locale.forLanguageTag("en-GB")).toLanguageTag())
    }

    @Test
    fun `a model for the same language will do, whatever its region, and nothing else will`() {
        assertTrue(languageInstalled(listOf("en-US"), Locale.forLanguageTag("en-GB")))
        assertTrue(languageInstalled(listOf("fr-FR", "en-US"), Locale.US))
        assertTrue(languageInstalled(listOf("de"), Locale.GERMANY))
        assertFalse(languageInstalled(listOf("fr-FR"), Locale.US))
        assertFalse(languageInstalled(emptyList(), Locale.US))
        assertFalse("a tag that does not parse is ignored", languageInstalled(listOf("", "!!"), Locale.US))
        assertFalse("a phone with no language set is never ready", languageInstalled(listOf("en-US"), Locale.ROOT))
    }
}

package com.command.cloud

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** No microphone or network service is used by these negative consent tests. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TranscriptionConsentTest {
    @Test fun `recording cannot upload without explicit approval even if service is configured`() = runBlocking {
        val repository = AudioTranscriptionRepository(ApplicationProvider.getApplicationContext())
        val result = repository.transcribeAudio(byteArrayOf(1, 2, 3))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("consent") == true)
    }
}

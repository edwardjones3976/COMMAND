package com.command.reveille

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.command.handshake.VoiceIntents
import java.util.concurrent.atomic.AtomicBoolean

/** How one listen of the voice handshake ended. What was heard is never kept: it is compared with the phrase and dropped. */
sealed interface Heard {
    /** The recogniser's guesses, best first. They may all be blank, which is the same as [Nothing]. */
    class Words(val guesses: List<String>) : Heard {
        // Never the words themselves: a log line or a crash report must not carry what the person said.
        override fun toString(): String = "Heard.Words(${guesses.size} guesses)"
    }

    /** Nothing was heard (silence, nothing it could make out), or the listen was stopped (the screen went away). Never a try. */
    data object Nothing : Heard

    /** The recogniser cannot be used now (no permission, no model, busy, any other failure): the step is asked as its fallback. */
    data object Unavailable : Heard
}

/**
 * The microphone of the voice handshake, behind a seam (the same shape as [NfcReader]): the ring listens through whatever [LocalVoiceListener]
 * holds, which is the phone's own on-device recogniser ([PlatformVoiceListener]) unless a test provides another.
 */
interface VoiceListener {
    /**
     * Listens once, while composed and the activity is resumed. Draws nothing. Reports exactly one [Heard] to [onDone] on the main thread:
     * the guesses, nothing, or that the recogniser cannot be used. A listen that is still open when the activity pauses or this leaves the
     * composition is stopped and reported as [Heard.Nothing]; one already reported is not reported again.
     */
    @Composable
    fun Listen(onDone: (Heard) -> Unit)
}

/** The listener the ring uses. */
val LocalVoiceListener = staticCompositionLocalOf<VoiceListener> { PlatformVoiceListener }

/**
 * The phone's own recogniser, on the phone only ([SpeechRecognizer.createOnDeviceSpeechRecognizer], Android 13 and later): it never asks a
 * recogniser that may send audio to a server, never starts a model download, and keeps no audio. Below Android 13, or where the phone has
 * no on-device recogniser, it reports [Heard.Unavailable] at once (the capability already keeps such a phone on typing; this is the guard
 * behind it). The guesses are taken from the result bundle and passed on; the bundle is not kept, and nothing of it is logged.
 */
object PlatformVoiceListener : VoiceListener {

    @Composable
    override fun Listen(onDone: (Heard) -> Unit) {
        val done by rememberUpdatedState(onDone)
        val activity = LocalActivity.current ?: LocalContext.current.findActivity()
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            LaunchedEffect(Unit) { done(Heard.Unavailable) }
            return
        }
        LifecycleResumeEffect(activity) {
            val reported = AtomicBoolean(false)
            val main = ContextCompat.getMainExecutor(activity)
            fun report(heard: Heard) {
                if (reported.compareAndSet(false, true)) main.execute { done(heard) }
            }

            val recognizer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) onDeviceRecognizer(activity) else null
            if (recognizer == null) {
                report(Heard.Unavailable)
            } else {
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        val guesses = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.toList().orEmpty()
                        report(Heard.Words(guesses))
                    }

                    override fun onError(error: Int) = report(outcomeOf(error))
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                if (runCatching { recognizer.startListening(VoiceIntents.recognize(VoiceIntents.phraseLocale(activity))) }.isFailure) report(Heard.Unavailable)
            }

            onPauseOrDispose {
                // A listen still open when the screen goes is stopped and is nothing heard: the ring's sound comes back, and no try is used.
                report(Heard.Nothing)
                runCatching { recognizer?.cancel() }
                runCatching { recognizer?.destroy() }
            }
        }
    }

    /** The phone's on-device recogniser, or null when it has none or will not make one. Never one that may use the network. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun onDeviceRecognizer(context: Context): SpeechRecognizer? {
        if (!runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)) return null
        return runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull()
    }

    /**
     * What a recogniser error means for the handshake. Silence, and speech it could not make out, are nothing heard (never a try); every
     * other error means the recogniser cannot be used now (no permission, no model for the language, busy, a failure of its own), and the
     * step is asked as its fallback.
     */
    internal fun outcomeOf(error: Int): Heard = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Heard.Nothing
        else -> Heard.Unavailable
    }

    private fun Context.findActivity(): Activity? {
        var context: Context? = this
        while (context != null) {
            if (context is Activity) return context
            context = (context as? ContextWrapper)?.baseContext
        }
        return null
    }
}

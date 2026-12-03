package com.command.handshake

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.command.R
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume

/** Whether this phone can recognise a spoken phrase by itself now. */
enum class VoiceAvailability {
    /**
     * It cannot: Android before 13 (which cannot say whether a language is on the phone), no microphone, no recogniser that works on the
     * phone itself, or the phone would not say.
     */
    NONE,

    /** It has an on-device recogniser, but not for the phone's language. Nothing is ever downloaded for it: the ring asks for typing. */
    NO_LANGUAGE,

    /** A phrase said now would be recognised on the phone, in its language. */
    READY,
}

/** The phone's speech recognition as the voice handshake needs it, behind a seam so that a test can say what the phone has. */
interface VoiceStatus {
    suspend fun availability(): VoiceAvailability
}

/** What the recogniser is asked for: the language of the phrase, its own recogniser, several guesses, and nothing sent anywhere. */
object VoiceIntents {
    /** How many guesses the recogniser gives: the check accepts any one of them. */
    const val MAX_RESULTS = 5

    /**
     * The language the phrase on screen is in, which is what the recogniser must listen for: the phrases are resources, and a phone in a
     * language they are not translated to still shows them in the app's own (English). A phone whose language is the phrases' keeps its own
     * region (an en-GB model for an en-GB speaker); any other is asked for the phrases' language (amendment 45).
     */
    fun phraseLocale(context: Context, phone: Locale = Locale.getDefault()): Locale {
        val tag = runCatching { context.getString(R.string.handshake_phrase_language) }.getOrNull().orEmpty()
        val phrases = Locale.forLanguageTag(tag).takeIf { it.language.isNotEmpty() } ?: return phone
        return if (phone.language == phrases.language) phone else phrases
    }

    fun recognize(locale: Locale): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
}

/**
 * Whether [installed] (the language tags the on-device recogniser has, as `RecognitionSupport.installedOnDeviceLanguages` gives them) can
 * recognise [locale]: a model for the same language will do (an en-US model hears an en-GB speaker), and a tag that does not parse is ignored.
 */
internal fun languageInstalled(installed: List<String>, locale: Locale): Boolean {
    val wanted = locale.language.takeIf { it.isNotEmpty() } ?: return false
    return installed.any { tag -> runCatching { Locale.forLanguageTag(tag).language }.getOrNull() == wanted }
}

/**
 * The phone as it is. Recognition runs only on the phone ([SpeechRecognizer.createOnDeviceSpeechRecognizer]); a phone that would need the
 * network, or a model it does not have, is [VoiceAvailability.NONE] or [VoiceAvailability.NO_LANGUAGE], and the ring asks for typing. A
 * model download is never started ([SpeechRecognizer.triggerModelDownload] is not called anywhere). Every platform call is guarded: a
 * phone that throws, or does not answer within [CHECK_TIMEOUT_MS], cannot listen (never a crash, never a ring that waits).
 */
class AndroidVoiceStatus @Inject constructor(@ApplicationContext private val context: Context) : VoiceStatus {

    override suspend fun availability(): VoiceAvailability {
        if (!runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE) }.getOrDefault(false)) return VoiceAvailability.NONE
        // A recogniser is made and used on the main thread.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) withContext(Dispatchers.Main) { checkOnMain() } else VoiceAvailability.NONE
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkOnMain(): VoiceAvailability {
        if (!runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)) return VoiceAvailability.NONE
        val recognizer = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(context) }.getOrNull() ?: return VoiceAvailability.NONE
        val phrases = VoiceIntents.phraseLocale(context)
        return try {
            withTimeoutOrNull(CHECK_TIMEOUT_MS) {
                suspendCancellableCoroutine { answer ->
                    val asked = runCatching {
                        recognizer.checkRecognitionSupport(
                            VoiceIntents.recognize(phrases),
                            ContextCompat.getMainExecutor(context),
                            object : RecognitionSupportCallback {
                                override fun onSupportResult(support: RecognitionSupport) {
                                    val ready = languageInstalled(support.installedOnDeviceLanguages, phrases)
                                    if (answer.isActive) answer.resume(if (ready) VoiceAvailability.READY else VoiceAvailability.NO_LANGUAGE)
                                }

                                override fun onError(error: Int) {
                                    if (answer.isActive) answer.resume(VoiceAvailability.NONE)
                                }
                            },
                        )
                    }
                    if (asked.isFailure && answer.isActive) answer.resume(VoiceAvailability.NONE)
                }
            } ?: VoiceAvailability.NONE
        } finally {
            runCatching { recognizer.destroy() }
        }
    }

    private companion object {
        /** A ring reads the phone when it starts: a recogniser that takes longer than this to answer is one the ring does not wait for. */
        const val CHECK_TIMEOUT_MS = 3_000L
    }
}

/**
 * The phone's speech recognition, in a module of its own so that a test can put a fake in its place (`@UninstallModules(VoiceStatusModule::class)`
 * and a `@BindValue`) without having to replace the other handshake bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class VoiceStatusModule {
    @Binds
    abstract fun voiceStatus(impl: AndroidVoiceStatus): VoiceStatus
}

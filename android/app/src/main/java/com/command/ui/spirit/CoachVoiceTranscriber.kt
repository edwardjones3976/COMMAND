package com.command.ui.spirit

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.command.R
import java.util.Locale
import java.util.UUID

/**
 * Controller for on-device Text-To-Speech that synthesizes and transcribes
 * the user's actual commands, missions, and action steps instead of playing canned scripts.
 */
@Stable
class CoachVoiceTranscriber(private val context: Context) {
    var isSpeaking by mutableStateOf(false)
        private set

    var currentTranscript by mutableStateOf<String?>(null)
        private set

    private var tts: TextToSpeech? = null
    private var isInitialized = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val offline = tts?.voices?.firstOrNull { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features && it.locale.language == Locale.US.language }
                if (offline != null) { isInitialized = tts?.setVoice(offline) == TextToSpeech.SUCCESS }
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                isSpeaking = true
            }

            override fun onDone(utteranceId: String?) {
                isSpeaking = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isSpeaking = false
            }
        })
    }

    /**
     * Speaks the user's specific mission or task command.
     */
    fun speakCommand(
        coachId: String,
        missionTitle: String?,
        firstAction: String?,
    ) {
        val title = missionTitle?.trim()
        val step = firstAction?.trim()

        val textToSpeak = formulateDirective(coachId, title, step)
        currentTranscript = textToSpeak

        val selectedVoice = tts?.voice
        if (!isInitialized || selectedVoice == null || selectedVoice.isNetworkConnectionRequired || TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in selectedVoice.features) {
            return
        }

        // Apply voice pitch and rate to match the selected coach persona
        applyPersonaAcoustics(coachId)

        val params = Bundle()
        val utteranceId = UUID.randomUUID().toString()
        isSpeaking = true
        if (tts?.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, params, utteranceId) != TextToSpeech.SUCCESS) isSpeaking = false
    }

    fun stop() {
        tts?.stop()
        isSpeaking = false
    }

    fun dismissTranscript() {
        stop()
        currentTranscript = null
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isSpeaking = false
    }

    private fun applyPersonaAcoustics(coachId: String) {
        val engine = tts ?: return
        when (coachId) {
            "pack_major_stone" -> {
                engine.setPitch(0.82f)
                engine.setSpeechRate(1.28f)
            }
            "pack_coach_ray" -> {
                engine.setPitch(0.88f)
                engine.setSpeechRate(1.05f)
            }
            "pack_coach_maya" -> {
                engine.setPitch(1.12f)
                engine.setSpeechRate(1.15f)
            }
            "pack_eleanor_vance" -> {
                engine.setPitch(0.98f)
                engine.setSpeechRate(1.00f)
            }
            else -> {
                engine.setPitch(0.95f)
                engine.setSpeechRate(1.08f)
            }
        }
    }

    private fun formulateDirective(coachId: String, title: String?, step: String?): String {
        val hasTitle = !title.isNullOrBlank()
        val hasStep = !step.isNullOrBlank()

        return if (hasTitle) {
            val safeTitle = title ?: ""
            val safeStep = if (hasStep) step ?: "" else context.getString(R.string.schedule_momentum_title)
            when (coachId) {
                "pack_major_stone" -> context.getString(R.string.coach_command_drill_fmt, safeTitle, safeStep)
                "pack_coach_ray" -> context.getString(R.string.coach_command_fitness_fmt, safeTitle, safeStep)
                "pack_coach_maya" -> context.getString(R.string.coach_command_life_fmt, safeTitle, safeStep)
                "pack_eleanor_vance" -> context.getString(R.string.coach_command_exec_fmt, safeTitle, safeStep)
                else -> context.getString(R.string.coach_command_default_fmt, safeTitle, safeStep)
            }
        } else {
            when (coachId) {
                "pack_major_stone" -> context.getString(R.string.coach_idle_drill)
                "pack_coach_ray" -> context.getString(R.string.coach_idle_fitness)
                "pack_coach_maya" -> context.getString(R.string.coach_idle_life)
                "pack_eleanor_vance" -> context.getString(R.string.coach_idle_exec)
                else -> context.getString(R.string.coach_idle_default)
            }
        }
    }
}

@Composable
fun rememberCoachVoiceTranscriber(): CoachVoiceTranscriber {
    val context = LocalContext.current
    val transcriber = remember { CoachVoiceTranscriber(context) }
    DisposableEffect(transcriber) {
        onDispose {
            transcriber.release()
        }
    }
    return transcriber
}

/**
 * Live tactical HUD displaying the real-time spoken transcript of the user's task command.
 */
@Composable
fun LiveCommandTranscriptHud(
    transcript: String?,
    isSpeaking: Boolean,
    accentColor: Color,
    onStop: () -> Unit,
    onReplay: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !transcript.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val infiniteTransition = rememberInfiniteTransition()
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 0.95f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF090D14), RoundedCornerShape(10.dp))
                .border(1.dp, accentColor.copy(alpha = if (isSpeaking) 0.8f else 0.35f), RoundedCornerShape(10.dp))
                .padding(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier
                                .size(16.dp)
                                .then(if (isSpeaking) Modifier.scale(pulseScale) else Modifier),
                        )
                        Text(
                            text = stringResource(R.string.coach_transcribe_hud_label),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            ),
                            color = accentColor,
                        )
                    }

                    if (isSpeaking) {
                        Text(
                            text = stringResource(R.string.coach_transcribing_status),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = Color(0xFF00E676),
                        )
                    }
                }

                Text(
                    text = transcript.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 18.sp,
                    ),
                    color = Color(0xFFECEFF1),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isSpeaking) {
                        TextButton(
                            onClick = onStop,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.coach_stop_task_action))
                        }
                    } else {
                        TextButton(
                            onClick = onReplay,
                            colors = ButtonDefaults.textButtonColors(contentColor = accentColor),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.coach_replay_action))
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF90A4AE)),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.coach_dismiss_action))
                    }
                }
            }
        }
    }
}

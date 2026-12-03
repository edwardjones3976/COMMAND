package com.command.cloud

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.command.R
import com.command.ui.CommandIcons
import kotlinx.coroutines.launch

object VoiceDebriefTags {
    const val SCREEN = "voice_debrief_screen"
    const val BACK = "voice_debrief_back"
    const val RECORD_BUTTON = "voice_debrief_record"
    const val STOP_BUTTON = "voice_debrief_stop"
    const val COPY_BUTTON = "voice_debrief_copy"
    const val RESET_BUTTON = "voice_debrief_reset"
    const val NOTES_CARD = "voice_debrief_notes"
}

private const val directiveBullet = "\u25B8 "
private const val milestoneBullet = "\u2605 "

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceDebriefScreen(
    onBack: () -> Unit,
    recorder: VoiceAudioRecorder,
    repository: AudioTranscriptionRepository,
    onCreateMission: (title: String, firstStep: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val transcriptionFailedMessage = stringResource(R.string.studio_transcription_failed)
    val copiedToastMessage = stringResource(R.string.transcribe_copied_toast)
    val scope = rememberCoroutineScope()
    val recordingState by recorder.state.collectAsStateWithLifecycle()
    var transcriptionState by remember { mutableStateOf<TranscriptionState>(TranscriptionState.Idle) }

    var hasPermission by rememberSaveable {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            hasPermission = granted
        },
    )

    var confirmUpload by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var offlineTranscript by rememberSaveable { mutableStateOf("") }
    val dictationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                offlineTranscript = if (offlineTranscript.isBlank()) spoken else "$offlineTranscript\n$spoken"
                transcriptionState = TranscriptionState.Success(OfflineDebriefParser.parse(offlineTranscript))
            }
        }
    }
    val requestExit = {
        if (recordingState !is RecordingState.Idle || transcriptionState !is TranscriptionState.Idle) confirmExit = true else onBack()
    }
    androidx.activity.compose.BackHandler { requestExit() }
    androidx.compose.runtime.DisposableEffect(recorder) { onDispose { recorder.reset() } }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, recorder) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) recorder.stopRecording()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (confirmExit) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { confirmExit = false },
            title = { Text(stringResource(R.string.studio_debrief_exit)) },
            text = { Text(stringResource(R.string.studio_debrief_ephemeral)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { recorder.reset(); onBack() }) { Text(stringResource(R.string.studio_debrief_discard)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmExit = false }) { Text(stringResource(R.string.editor_cancel)) } })
    }
    if (confirmUpload) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { confirmUpload = false },
            title = { Text(stringResource(R.string.studio_upload_title)) },
            text = { Text(stringResource(R.string.studio_upload_description)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                confirmUpload = false
                val completed = recordingState as? RecordingState.Completed
                if (completed != null) scope.launch {
                    transcriptionState = TranscriptionState.Transcribing
                    val result = repository.transcribeAudio(completed.wavBytes, uploadApproved = true)
                    result.fold(onSuccess = { transcriptionState = TranscriptionState.Success(it) },
                        onFailure = { transcriptionState = TranscriptionState.Error(transcriptionFailedMessage) })
                }
            }) { Text(stringResource(R.string.studio_upload_confirm)) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmUpload = false }) { Text(stringResource(R.string.editor_cancel)) } })
    }

    Scaffold(
        modifier = Modifier.testTag(VoiceDebriefTags.SCREEN),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.transcribe_title)) },
                navigationIcon = {
                    IconButton(onClick = { requestExit() }, modifier = Modifier.testTag(VoiceDebriefTags.BACK)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.transcribe_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Tactical Header HUD Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.transcribe_hud_status),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.transcribe_model_badge),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        stringResource(R.string.transcribe_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (!hasPermission) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.transcribe_mic_permission_needed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(
                            onClick = { launcher.launch(android.Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.transcribe_mic_grant_button))
                        }
                    }
                }
            } else {
                // Recording Controls & Visualizer Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (val state = recordingState) {
                            is RecordingState.Idle -> {
                                Button(
                                    onClick = {
                                        transcriptionState = TranscriptionState.Idle
                                        scope.launch { recorder.startRecording() }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .testTag(VoiceDebriefTags.RECORD_BUTTON),
                                ) {
                                    Icon(CommandIcons.Mic, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.transcribe_record_start))
                                }
                            }
                            is RecordingState.Recording -> {
                                val seconds = (state.durationMs / 1000).toInt()
                                val transition = rememberInfiniteTransition()
                                val scale by transition.animateFloat(
                                    initialValue = 0.8f,
                                    targetValue = 1.2f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(600, easing = FastOutSlowInEasing),
                                        repeatMode = RepeatMode.Reverse,
                                    ),
                                )

                                Box(
                                    modifier = Modifier
                                        .size((64 * scale).dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF3D00).copy(alpha = 0.8f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        CommandIcons.Mic,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }

                                Text(
                                    stringResource(R.string.transcribe_recording_active, seconds),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = Color(0xFFFF3D00),
                                )

                                Button(
                                    onClick = { recorder.stopRecording() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3D00)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .testTag(VoiceDebriefTags.STOP_BUTTON),
                                ) {
                                    Icon(CommandIcons.Stop, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.transcribe_record_stop))
                                }
                            }
                            is RecordingState.Completed -> {
                                Text(stringResource(R.string.studio_debrief_ephemeral))
                                if (!repository.isConfigured) {
                                    Text(stringResource(R.string.studio_transcription_unconfigured))
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                                            }
                                            runCatching { dictationLauncher.launch(intent) }.onFailure {
                                                transcriptionState = TranscriptionState.Success(
                                                    OfflineDebriefParser.parse(offlineTranscript, state.durationMs),
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.offline_debrief_dictate))
                                    }
                                    OutlinedTextField(
                                        value = offlineTranscript,
                                        onValueChange = { offlineTranscript = it },
                                        placeholder = { Text(stringResource(R.string.offline_debrief_input_hint)) },
                                        minLines = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Button(
                                        onClick = {
                                            transcriptionState = TranscriptionState.Success(
                                                OfflineDebriefParser.parse(offlineTranscript, state.durationMs),
                                            )
                                        },
                                        enabled = offlineTranscript.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.offline_debrief_build_notes))
                                    }
                                } else {
                                    Button(onClick = { confirmUpload = true }, enabled = transcriptionState !is TranscriptionState.Transcribing) {
                                        Text(stringResource(R.string.studio_upload_title))
                                    }
                                }
                                OutlinedButton(onClick = {
                                    recorder.reset()
                                    offlineTranscript = ""
                                    transcriptionState = TranscriptionState.Idle
                                }) { Text(stringResource(R.string.transcribe_reset_action)) }
                            }
                            is RecordingState.Error -> {
                                Text(
                                    state.message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                OutlinedButton(
                                    onClick = { recorder.reset() },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.transcribe_reset_action))
                                }
                            }
                        }
                    }
                }

                // Transcription Status & Structured Notes Display
                when (val tState = transcriptionState) {
                    is TranscriptionState.Idle -> { /* Waiting for user input */ }
                    is TranscriptionState.Transcribing -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    stringResource(R.string.transcribe_processing),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                    is TranscriptionState.Error -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    tState.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                OutlinedButton(
                                    onClick = {
                                        recorder.reset()
                                        transcriptionState = TranscriptionState.Idle
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.transcribe_reset_action))
                                }
                            }
                        }
                    }
                    is TranscriptionState.Success -> {
                        val notes = tState.notes
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(VoiceDebriefTags.NOTES_CARD),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        stringResource(R.string.transcribe_notes_header),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = ClipData.newPlainText("Command Notes", debriefClipText(notes.executiveSummary, notes.actionDirectives))
                                            clipboard.setPrimaryClip(clip)
                                            // Android 13 and later confirm a copy themselves; a toast as well would say it twice.
                                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                                Toast.makeText(context, copiedToastMessage, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        modifier = Modifier.testTag(VoiceDebriefTags.COPY_BUTTON),
                                    ) {
                                        Icon(CommandIcons.ContentCopy, contentDescription = stringResource(R.string.transcribe_copy_action))
                                    }
                                }

                                // Executive Summary
                                Text(
                                    stringResource(R.string.transcribe_summary_header),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Text(
                                    notes.executiveSummary,
                                    style = MaterialTheme.typography.bodyLarge,
                                )

                                // Action Directives
                                if (notes.actionDirectives.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.transcribe_directives_header),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    notes.actionDirectives.forEach { directive ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            Text(directiveBullet, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                            Text(directive, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                // Target Milestones
                                if (notes.targetMilestones.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.transcribe_milestones_header),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    notes.targetMilestones.forEach { milestone ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            Text(milestoneBullet, color = MaterialTheme.colorScheme.secondary)
                                            Text(milestone, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }

                                // Verbatim Transcript
                                if (notes.rawTranscript.isNotBlank()) {
                                    Text(
                                        stringResource(R.string.transcribe_raw_header),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                    Text(
                                        notes.rawTranscript,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    )
                                }

                                Button(
                                    onClick = {
                                        onCreateMission(notes.executiveSummary, notes.actionDirectives.firstOrNull().orEmpty())
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp),
                                ) {
                                    Text(stringResource(R.string.transcribe_create_mission_action), style = MaterialTheme.typography.labelLarge)
                                }

                                OutlinedButton(
                                    onClick = {
                                        recorder.reset()
                                        transcriptionState = TranscriptionState.Idle
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag(VoiceDebriefTags.RESET_BUTTON),
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.transcribe_reset_action))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What Copy puts on the clipboard: the summary, then every action directive as its own "- " bullet (the first one too). */
internal fun debriefClipText(summary: String, directives: List<String>): String =
    if (directives.isEmpty()) summary else summary + "\n\n" + directives.joinToString("\n") { "- $it" }

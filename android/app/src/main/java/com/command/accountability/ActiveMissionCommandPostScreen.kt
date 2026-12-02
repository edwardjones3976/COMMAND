package com.command.accountability

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.command.R

object CommandPostTags {
    const val SCREEN = "command_post_screen"
    const val TIMER = "command_post_timer"
    const val SHIELD_TOGGLE = "command_post_shield_toggle"
    const val STEP_CARD_PREFIX = "command_post_step_"
    const val BTN_SUBMIT_PROOF = "command_post_btn_submit_proof"
    const val BTN_COMPLETE = "command_post_btn_complete"
    const val BTN_WAIVER = "command_post_btn_waiver"
}

@Composable
fun CommandPostRoute(
    occurrenceId: String,
    onBack: () -> Unit,
    viewModel: ActiveMissionCommandPostViewModel = hiltViewModel(),
) {
    LaunchedEffect(occurrenceId) {
        viewModel.load(occurrenceId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val friction by viewModel.friction.collectAsStateWithLifecycle()
    friction?.let { prompt ->
        com.command.reveille.FrictionDialog(prompt.required, prompt.action,
            com.command.domain.dials.SkipReasonCode.values().toList(), viewModel::confirmFriction, viewModel::dismissFriction)
    }


    LaunchedEffect(state.isCompleted) {
        if (state.isCompleted) {
            onBack()
        }
    }

    BackHandler {
        onBack()
    }

    CommandPostScreen(
        state = state,
        onToggleFocusShield = viewModel::toggleFocusShield,
        onOpenEvidence = viewModel::openEvidenceDialog,
        onDismissEvidence = viewModel::dismissEvidenceDialog,
        onConfirmEvidence = viewModel::submitEvidence,
        onOpenPenance = viewModel::openPenanceDialog,
        onDismissPenance = viewModel::dismissPenanceDialog,
        onCompletePenance = viewModel::handlePenanceCompleted,
        onForfeit = viewModel::handleForfeit,
        onCompleteDirectly = viewModel::completeMission,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandPostScreen(
    state: CommandPostUiState,
    onToggleFocusShield: (Boolean) -> Unit,
    onOpenEvidence: () -> Unit,
    onDismissEvidence: () -> Unit,
    onConfirmEvidence: (VerifiableEvidence) -> Unit,
    onOpenPenance: () -> Unit,
    onDismissPenance: () -> Unit,
    onCompletePenance: () -> Unit,
    onForfeit: () -> Unit,
    onCompleteDirectly: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val pinRequested = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val manager = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
    androidx.lifecycle.compose.LifecycleResumeEffect(activity) {
        if (pinRequested.value) onToggleFocusShield(manager.lockTaskModeState != android.app.ActivityManager.LOCK_TASK_MODE_NONE)
        onPauseOrDispose { }
    }
    androidx.compose.runtime.DisposableEffect(activity) {
        onDispose { if (pinRequested.value) runCatching { activity?.stopLockTask() } }
    }

    if (state.showEvidenceDialog) {
        EvidenceVerificationDialog(
            missionTitle = state.missionTitle,
            onConfirm = onConfirmEvidence,
            onDismiss = onDismissEvidence,
        )
    }

    if (state.showPenanceDialog) {
        PenanceHandshakeDialog(
            missionTitle = state.missionTitle,
            onPenanceCompleted = onCompletePenance,
            onForfeitConfirmed = onForfeit,
            onDismiss = onDismissPenance,
        )
    }

    Scaffold(
        modifier = Modifier.testTag(CommandPostTags.SCREEN),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.command_post_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.command_post_subtitle),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        val steps = listOf(
            stringResource(R.string.command_post_step_station),
            stringResource(R.string.command_post_step_initiation) + ": " + state.firstAction,
            stringResource(R.string.command_post_step_deep_work),
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.actionRejected) {
                item { Text(stringResource(R.string.command_post_action_rejected), color = MaterialTheme.colorScheme.error) }
            }
            // MISSION HEADER CARD
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            state.missionTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.semantics { heading() },
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(
                                stringResource(R.string.command_post_body_double_status),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            stringResource(R.string.studio_local_guidance),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // FOCUS SHIELD SCREEN PINNING CARD
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (state.isFocusShieldActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (state.isFocusShieldActive) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    contentDescription = null,
                                    tint = if (state.isFocusShieldActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    stringResource(if (state.isFocusShieldActive) R.string.command_post_focus_shield_on else R.string.command_post_focus_shield_off),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                            Text(
                                stringResource(R.string.command_post_focus_shield_desc),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Switch(
                            checked = state.isFocusShieldActive,
                            onCheckedChange = { requested ->
                                if (requested) {
                                    pinRequested.value = true
                                    val started = activity != null && runCatching { activity.startLockTask() }.isSuccess
                                    if (!started) {
                                        pinRequested.value = false
                                        onToggleFocusShield(false)
                                    }
                                } else {
                                    if (pinRequested.value) runCatching { activity?.stopLockTask() }
                                    pinRequested.value = false
                                    onToggleFocusShield(false)
                                }
                            },
                            modifier = Modifier.testTag(CommandPostTags.SHIELD_TOGGLE),
                        )
                    }
                }
            }

            // SHRINKING TIME-HORIZON COUNTDOWN
            item {
                val totalMin = state.totalSecondsRemaining / 60
                val totalSec = state.totalSecondsRemaining % 60
                val phaseSeconds = when (state.currentStepIndex) { 0 -> 120f; 1 -> 300f; else -> 1380f }
                val progress = (state.stepSecondsRemaining.toFloat() / phaseSeconds).coerceIn(0f, 1f)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(R.string.command_post_timer_remaining, totalMin, totalSec),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag(CommandPostTags.TIMER),
                        )

                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )

                        Text(
                            stringResource(R.string.command_post_step_label, state.currentStepIndex + 1, 3),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }

            // CHAINED ROUTINE STEPS (ROUTINERY PARITY)
            item {
                Text(
                    stringResource(R.string.command_post_subtitle),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.semantics { heading() },
                )
            }

            steps.forEachIndexed { index, stepTitle ->
                item {
                    val isCurrent = state.currentStepIndex == index
                    val isPast = state.currentStepIndex > index

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(CommandPostTags.STEP_CARD_PREFIX + index),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                isCurrent -> MaterialTheme.colorScheme.secondaryContainer
                                isPast -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                else -> MaterialTheme.colorScheme.surface
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                when {
                                    isPast -> Icons.Filled.CheckCircle
                                    isCurrent -> Icons.Filled.Check
                                    else -> Icons.Filled.Lock
                                },
                                contentDescription = null,
                                tint = when {
                                    isPast -> MaterialTheme.colorScheme.primary
                                    isCurrent -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.outline
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stepTitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    ),
                                )
                                if (isCurrent) {
                                    val stepMin = state.stepSecondsRemaining / 60
                                    val stepSec = state.stepSecondsRemaining % 60
                                    Text(
                                        stringResource(R.string.command_post_timer_remaining, stepMin, stepSec),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // VERIFICATION PROOF STATUS
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (state.evidence != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            if (state.evidence != null) Icons.Filled.CheckCircle else Icons.Filled.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            if (state.evidence != null) {
                                stringResource(R.string.command_post_proof_verified) + " (${state.evidence.summary})"
                            } else {
                                stringResource(R.string.command_post_proof_none)
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            // ACTION CONTROLS
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenEvidence,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(CommandPostTags.BTN_SUBMIT_PROOF),
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text(stringResource(R.string.command_post_btn_submit_proof))
                    }

                    OutlinedButton(
                        onClick = onCompleteDirectly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(CommandPostTags.BTN_COMPLETE),
                    ) {
                        Text(stringResource(R.string.command_post_btn_seal_mission))
                    }

                    TextButton(
                        onClick = onOpenPenance,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(CommandPostTags.BTN_WAIVER),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null)
                        Spacer(Modifier.padding(4.dp))
                        Text(stringResource(R.string.command_post_btn_emergency_exit))
                    }
                }
            }
        }
    }
}

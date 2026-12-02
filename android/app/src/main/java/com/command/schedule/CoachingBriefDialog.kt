package com.command.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.command.R
import com.command.domain.dials.Flexibility
import com.command.domain.dials.HandshakeMode
import com.command.ui.spirit.CoachAvatarBadge
import com.command.ui.spirit.DirectorVisuals
import com.command.ui.spirit.LiveCommandTranscriptHud
import com.command.ui.spirit.rememberCoachVoiceTranscriber

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoachingBriefDialog(
    session: CoachingBriefSession,
    coachOverrideId: String?,
    onUpdateFirmness: (String, Flexibility) -> Unit,
    onUpdateIntensity: (String, AlarmIntensitySetting) -> Unit,
    onUpdateHandshake: (String, HandshakeMode) -> Unit,
    onUpdateFirstAction: (String, String) -> Unit,
    onLockBattlePlan: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeCoach = DirectorVisuals.forFirmness(Flexibility.RIGID, coachOverrideId)
    val transcriber = rememberCoachVoiceTranscriber()
    val introSpokenText = stringResource(R.string.coaching_brief_speech_intro, session.commitments.size)

    // Automatically articulate the tactical opening speech upon entering the briefing
    LaunchedEffect(session.commitments.size) {
        transcriber.speakCommand(
            coachId = activeCoach.id,
            missionTitle = null,
            firstAction = introSpokenText,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF0C1017),
            border = CardDefaults.outlinedCardBorder().copy(
                brush = Brush.verticalGradient(
                    listOf(activeCoach.accentColor, Color(0xFF1E2630), activeCoach.accentColor.copy(alpha = 0.4f)),
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CoachAvatarBadge(packId = activeCoach.id, isPlaying = transcriber.isSpeaking, size = 44.dp)
                        Column {
                            Text(
                                stringResource(R.string.coaching_brief_dialog_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 0.8.sp,
                                ),
                                color = activeCoach.accentColor,
                            )
                            Text(
                                stringResource(R.string.coaching_brief_coach_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = Color(0xFF90A4AE),
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
                    }
                }

                // Overview card with coach vocal brief
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141922)),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.coaching_brief_overview_fmt, session.commitments.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCFD8DC),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (transcriber.isSpeaking) {
                                        transcriber.stop()
                                    } else {
                                        transcriber.speakCommand(
                                            coachId = activeCoach.id,
                                            missionTitle = null,
                                            firstAction = introSpokenText,
                                        )
                                    }
                                },
                                modifier = Modifier.heightIn(min = 40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = activeCoach.accentColor,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(if (transcriber.isSpeaking) R.string.coach_stop_task_action else R.string.coaching_brief_speak_intro_action),
                                    color = activeCoach.accentColor,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }

                        LiveCommandTranscriptHud(
                            transcript = transcriber.currentTranscript,
                            isSpeaking = transcriber.isSpeaking,
                            accentColor = activeCoach.accentColor,
                            onStop = { transcriber.stop() },
                            onReplay = {
                                transcriber.speakCommand(
                                    coachId = activeCoach.id,
                                    missionTitle = null,
                                    firstAction = introSpokenText,
                                )
                            },
                            onDismiss = { transcriber.dismissTranscript() },
                        )
                    }
                }

                // List of commitments
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(session.commitments, key = { it.occurrenceId }) { item ->
                        CommitmentBriefCard(
                            commitment = item,
                            accentColor = activeCoach.accentColor,
                            onUpdateFirmness = { onUpdateFirmness(item.occurrenceId, it) },
                            onUpdateIntensity = { onUpdateIntensity(item.occurrenceId, it) },
                            onUpdateHandshake = { onUpdateHandshake(item.occurrenceId, it) },
                            onUpdateFirstAction = { onUpdateFirstAction(item.occurrenceId, it) },
                        )
                    }
                }

                // Footer action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onLockBattlePlan,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = activeCoach.accentColor),
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.coaching_brief_lock_button),
                            color = Color.Black,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                            ),
                        )
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) {
                        Text(
                            stringResource(R.string.coaching_brief_dismiss_button),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommitmentBriefCard(
    commitment: SyncedCommitment,
    accentColor: Color,
    onUpdateFirmness: (Flexibility) -> Unit,
    onUpdateIntensity: (AlarmIntensitySetting) -> Unit,
    onUpdateHandshake: (HandshakeMode) -> Unit,
    onUpdateFirstAction: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131820)),
        shape = RoundedCornerShape(10.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(accentColor.copy(alpha = 0.5f), Color(0xFF1F2833)),
            ),
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Title & time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    commitment.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.coaching_brief_item_time_fmt, commitment.timeLabel),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = accentColor,
                )
            }

            // Firmness section
            Text(
                stringResource(R.string.coaching_brief_firmness_label),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFFB0BEC5),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val isRigid = commitment.flexibility == Flexibility.RIGID
                FilterChip(
                    selected = isRigid,
                    onClick = { onUpdateFirmness(Flexibility.RIGID) },
                    label = {
                        Text(
                            stringResource(R.string.coaching_brief_rigid_title),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = !isRigid,
                    onClick = { onUpdateFirmness(Flexibility.FLEXIBLE) },
                    label = {
                        Text(
                            stringResource(R.string.coaching_brief_flexible_title),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                stringResource(if (commitment.flexibility == Flexibility.RIGID) R.string.coaching_brief_rigid_desc else R.string.coaching_brief_flexible_desc),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF78909C),
            )

            // Alarm intensity section
            Text(
                stringResource(R.string.coaching_brief_intensity_label),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFFB0BEC5),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = commitment.intensity == AlarmIntensitySetting.MAXIMUM,
                    onClick = { onUpdateIntensity(AlarmIntensitySetting.MAXIMUM) },
                    label = { Text(stringResource(R.string.coaching_brief_intensity_max), style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = commitment.intensity == AlarmIntensitySetting.FIRM,
                    onClick = { onUpdateIntensity(AlarmIntensitySetting.FIRM) },
                    label = { Text(stringResource(R.string.coaching_brief_intensity_firm), style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = commitment.intensity == AlarmIntensitySetting.GENTLE,
                    onClick = { onUpdateIntensity(AlarmIntensitySetting.GENTLE) },
                    label = { Text(stringResource(R.string.coaching_brief_intensity_gentle), style = MaterialTheme.typography.labelSmall) },
                )
            }

            // Handshake challenge section
            Text(
                stringResource(R.string.coaching_brief_handshake_label),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFFB0BEC5),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = commitment.handshakeMode == HandshakeMode.TWO_STEP,
                    onClick = { onUpdateHandshake(HandshakeMode.TWO_STEP) },
                    label = { Text(stringResource(R.string.coaching_brief_handshake_twostep), style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = commitment.handshakeMode == HandshakeMode.HOLD,
                    onClick = { onUpdateHandshake(HandshakeMode.HOLD) },
                    label = { Text(stringResource(R.string.coaching_brief_handshake_hold), style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = commitment.handshakeMode == HandshakeMode.CONFIRM_SEQUENCE,
                    onClick = { onUpdateHandshake(HandshakeMode.CONFIRM_SEQUENCE) },
                    label = { Text(stringResource(R.string.coaching_brief_handshake_sequence), style = MaterialTheme.typography.labelSmall) },
                )
                FilterChip(
                    selected = commitment.handshakeMode == HandshakeMode.TYPING,
                    onClick = { onUpdateHandshake(HandshakeMode.TYPING) },
                    label = { Text(stringResource(R.string.coaching_brief_handshake_typing), style = MaterialTheme.typography.labelSmall) },
                )
            }

            // First action step input
            Text(
                stringResource(R.string.coaching_brief_first_step_label),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color(0xFFB0BEC5),
            )
            OutlinedTextField(
                value = commitment.firstAction,
                onValueChange = onUpdateFirstAction,
                placeholder = {
                    Text(
                        stringResource(R.string.coaching_brief_first_step_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
    }
}

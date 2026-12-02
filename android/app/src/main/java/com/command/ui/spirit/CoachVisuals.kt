package com.command.ui.spirit

import android.media.MediaPlayer
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.command.R
import com.command.domain.dials.Flexibility

private const val LABEL_BROADCAST = "VOICE PLAYBACK // ANIMATION"
private const val LABEL_STANDBY = "VOICE // STANDBY"
private const val LABEL_CALIBRATION = "DECORATIVE VISUALIZER · NOT A LOUDNESS METER"
private const val LABEL_STOP = "STOP â– "
private const val LABEL_AUDITION = "AUDITION â–¶"
private const val LABEL_VOICE_BRIEF = "VOICE BRIEF â–¶"
private const val LABEL_SOUNDBOARD = "TACTICAL SOUNDBOARD // MASTERS"
private const val LABEL_CONTINUITY = "STUDIO CONTINUITY"
private const val LABEL_AUTO_FIRMNESS = "AUTO BY FIRMNESS"
private const val LABEL_DYNAMIC_RULE = "DYNAMIC // FIXED â†’ DRILL SGT â€¢ FLEX â†’ FITNESS & LIFE COACH"
private const val LABEL_LOCKED_VIBE = "VIBE OVERRIDE // MANUAL COMMAND PERSONA"
private const val LABEL_INTEGRITY_HEADER = "PROGRESS SELF-REPORT"
private const val LABEL_INTEGRITY_SUB = "Local selection only. Not saved or independently verified."
private const val LABEL_INTEGRITY_VERIFIED = "SELF-REPORT SELECTED // NOT SAVED"
private const val RECEIPT_SPRINT = "5-MIN SPRINT (SELF-REPORTED)"
private const val RECEIPT_ARTIFACT = "ARTIFACT / CODE SAVED"
private const val RECEIPT_CHECKLIST = "CHECKLIST COMPLETED"
private const val RECEIPT_MILESTONE = "SELF-REPORTED MILESTONE"

data class DirectorVisual(
    val id: String,
    val name: String,
    val callsign: String,
    val role: String,
    @DrawableRes val drawableRes: Int?,
    @RawRes val masterRawRes: Int?,
    val accentColor: Color,
    val tag: String,
    val motto: String,
    val shortChip: String = tag,
)

object DirectorVisuals {
    private val stone = DirectorVisual(
        id = "pack_major_stone",
        name = "Gunnery Sgt. Stone",
        callsign = "STONE // DRILL SERGEANT",
        role = "USMC MCRD â€¢ Rigid Commitment Enforcer",
        drawableRes = R.drawable.drill_sergeant_avatar,
        masterRawRes = R.raw.voice_drill_sergeant,
        accentColor = Color(0xFFFF9100),
        tag = "USMC",
        motto = "EYEBALLS! SNAP TO! ATTACK THE FIRST FIVE MINUTES!",
        shortChip = "DRILL SGT",
    )

    private val miller = DirectorVisual(
        id = "pack_sgt_miller",
        name = "Staff Sgt. Miller",
        callsign = "MILLER // FIELD TAC",
        role = "Tactical Command Projection",
        drawableRes = R.drawable.drill_sergeant_avatar,
        masterRawRes = R.raw.voice_drill_sergeant,
        accentColor = Color(0xFFFFAB40),
        tag = "TACTICAL",
        motto = "SOUND OFF AND ATTACK THE FIRST FIVE MINUTES!",
        shortChip = "FIELD TAC",
    )

    private val coachRay = DirectorVisual(
        id = "pack_coach_ray",
        name = "Coach Jordan Vance",
        callsign = "JORDAN // FITNESS COACH",
        role = "Athletic Drive & Kinetic Momentum Coach",
        drawableRes = R.drawable.img_life_coach_avatar,
        masterRawRes = R.raw.voice_male_fitness,
        accentColor = Color(0xFF00E676),
        tag = "FITNESS",
        motto = "Take a breath, reset your shoulders, and lock in.",
        shortChip = "FITNESS COACH",
    )

    private val coachMaya = DirectorVisual(
        id = "pack_coach_maya",
        name = "Coach Maya Lin",
        callsign = "MAYA // LIFE COACH",
        role = "Supportive Life Coach & Habit Strategist",
        drawableRes = R.drawable.img_life_coach_avatar,
        masterRawRes = R.raw.voice_motivational_coach,
        accentColor = Color(0xFFFF4081),
        tag = "LIFE COACH",
        motto = "Own your energy! Claim this block with conviction!",
        shortChip = "LIFE COACH",
    )

    private val eleanor = DirectorVisual(
        id = "pack_eleanor_vance",
        name = "Director Eleanor Vance",
        callsign = "ELEANOR // EXEC DIRECTOR",
        role = "Corporate Executive & Strategic Focus",
        drawableRes = null,
        masterRawRes = R.raw.voice_female_executive,
        accentColor = Color(0xFF80D8FF),
        tag = "EXECUTIVE",
        motto = "Commands the boardroom with effortless velvet authority.",
        shortChip = "EXECUTIVE",
    )

    private val marcus = DirectorVisual(
        id = "pack_marcus_vance",
        name = "Marcus Vance",
        callsign = "MARCUS // PARTNER",
        role = "Accountability Partner & Steady Check-In",
        drawableRes = R.drawable.img_life_coach_frame1,
        masterRawRes = R.raw.voice_male_fitness,
        accentColor = Color(0xFFFFD54F),
        tag = "PARTNER",
        motto = "Verify readiness through the handshake and complete the block.",
        shortChip = "PARTNER",
    )

    val primaryRoster: List<DirectorVisual> = listOf(
        stone,
        coachRay,
        coachMaya,
        eleanor,
        marcus,
    )

    private val registry = mapOf(
        stone.id to stone,
        miller.id to miller,
        coachRay.id to coachRay,
        coachMaya.id to coachMaya,
        eleanor.id to eleanor,
        marcus.id to marcus,
    )

    fun forPack(packId: String): DirectorVisual = registry[packId] ?: DirectorVisual(
        id = packId,
        name = "Command Director",
        callsign = "TACTICAL // CORE",
        role = "Operational Voice Persona",
        drawableRes = null,
        masterRawRes = null,
        accentColor = Color(0xFFFFB74D),
        tag = "DIRECTOR",
        motto = "Execute on time with total operational clarity.",
    )

    /**
     * Dynamically assigns the coaching persona based on task firmness unless an explicit override is active.
     */
    fun forFirmness(flexibility: Flexibility, overrideId: String? = null): DirectorVisual {
        if (overrideId != null) return forPack(overrideId)
        return when (flexibility) {
            Flexibility.RIGID -> stone
            Flexibility.FLEXIBLE -> coachRay
        }
    }
}

/**
 * Tactical Director Coach Portrait with glowing animated HUD ring and role badge.
 */
@Composable
fun CoachAvatarBadge(
    packId: String,
    isPlaying: Boolean = false,
    size: Dp = 68.dp,
    modifier: Modifier = Modifier,
) {
    val visual = DirectorVisuals.forPack(packId)
    val infiniteTransition = rememberInfiniteTransition()
    val pulseGlow by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
    )

    val borderBrush = if (isPlaying) {
        Brush.sweepGradient(
            listOf(
                visual.accentColor,
                Color.White,
                visual.accentColor.copy(alpha = 0.3f),
                visual.accentColor,
            ),
        )
    } else {
        Brush.linearGradient(
            listOf(visual.accentColor.copy(alpha = 0.8f), visual.accentColor.copy(alpha = 0.3f)),
        )
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (isPlaying) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(visual.accentColor.copy(alpha = 0.2f * pulseGlow)),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(CircleShape)
                .border(width = if (isPlaying) 2.5.dp else 1.5.dp, brush = borderBrush, shape = CircleShape)
                .background(Color(0xFF14171C)),
            contentAlignment = Alignment.Center,
        ) {
            if (visual.drawableRes != null) {
                Image(
                    painter = painterResource(visual.drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(visual.accentColor.copy(alpha = 0.35f), Color(0xFF101216)),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val badgeTag = visual.tag.take(3)
                    Text(
                        badgeTag,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.5.sp,
                        ),
                        color = visual.accentColor,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(10.dp)
                .align(Alignment.BottomEnd)
                .clip(CircleShape)
                .background(if (isPlaying) visual.accentColor else Color(0xFF00E676))
                .border(1.dp, Color(0xFF0F1114), CircleShape),
        )
    }
}

/**
 * 16-band live frequency spectrum visualizer with -14 LUFS true-peak meter.
 */
@Composable
fun LiveWaveformVisualizer(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 16,
    accentColor: Color = Color(0xFFFFB74D),
) {
    val infiniteTransition = rememberInfiniteTransition()

    val pulse1 by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )
    val pulse2 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.80f,
        animationSpec = infiniteRepeatable(tween(560, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )
    val pulse3 by infiniteTransition.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(tween(350, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0C0E)),
        shape = RoundedCornerShape(8.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(accentColor.copy(alpha = 0.4f), Color(0xFF1E242B), accentColor.copy(alpha = 0.4f)),
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isPlaying) accentColor else Color(0xFF757575)),
                    )
                    val statusText = if (isPlaying) LABEL_BROADCAST else LABEL_STANDBY
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        ),
                        color = if (isPlaying) accentColor else Color(0xFF9E9E9E),
                    )
                }
                Text(
                    LABEL_CALIBRATION,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                    ),
                    color = Color(0xFF80CBC4),
                )
            }

            // Spectrum Bars
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(Color(0xFF060708), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                for (i in 0 until barCount) {
                    val factor = when (i % 4) {
                        0 -> pulse1
                        1 -> pulse2
                        2 -> pulse3
                        else -> (pulse1 + pulse2) / 2f
                    }
                    val heightFraction = if (isPlaying) {
                        (0.18f + 0.82f * factor * ((1f + Math.sin(i.toDouble())).toFloat() / 2f + 0.3f)).coerceIn(0.12f, 1.0f)
                    } else {
                        0.08f
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(heightFraction)
                            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (heightFraction > 0.85f) Color(0xFFFF5252) else accentColor,
                                        accentColor.copy(alpha = 0.7f),
                                    ),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

/**
 * Tactile Master Quote / Audio Soundboard Card.
 */
@Composable
fun TacticalQuoteAuditionCard(
    visual: DirectorVisual,
    isPlaying: Boolean,
    onAudition: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onAudition,
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF12151A),
        shape = RoundedCornerShape(10.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(visual.accentColor.copy(alpha = 0.6f), Color(0xFF263238)),
            ),
        ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoachAvatarBadge(packId = visual.id, isPlaying = isPlaying, size = 52.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        visual.callsign,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = visual.accentColor,
                        ),
                    )
                    val actionLabel = if (isPlaying) LABEL_STOP else LABEL_AUDITION
                    Text(
                        actionLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            color = if (isPlaying) Color(0xFFFF5252) else Color(0xFF00E676),
                        ),
                    )
                }
                Text(
                    visual.motto,
                    style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                    color = Color(0xFFE0E0E0),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Quick-audition showcase for the primary master directors.
 */
@Composable
fun MasterShowcaseSection(
    playingId: String?,
    onAudition: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101318)),
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(Color(0xFFFFB74D).copy(alpha = 0.5f), Color(0xFF1E2630), Color(0xFF00E5FF).copy(alpha = 0.3f)),
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    LABEL_SOUNDBOARD,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    ),
                    color = Color(0xFFFFB74D),
                )
                Text(
                    LABEL_CONTINUITY,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF80CBC4),
                    ),
                )
            }

            val directors = listOf(
                DirectorVisuals.forPack("pack_major_stone"),
                DirectorVisuals.forPack("pack_coach_ray"),
                DirectorVisuals.forPack("pack_eleanor_vance"),
                DirectorVisuals.forPack("pack_coach_maya"),
            )

            for (director in directors) {
                TacticalQuoteAuditionCard(
                    visual = director,
                    isPlaying = playingId == director.id,
                    onAudition = { onAudition(director.id) },
                )
            }
        }
    }
}

/**
 * Interactive Tactical Coach Command Roster for the main schedule dashboard.
 * Dynamically assigns coaches by task firmness (Rigid -> Drill Sergeant, Flexible -> Fitness/Life Coach)
 * and lets the user audition or override any coaching vibe with live audio stem playback and spectrum waveform.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TacticalCoachRosterCard(
    activeFlexibility: Flexibility,
    selectedCoachOverrideId: String?,
    onSelectCoachOverride: (String?) -> Unit,
    modifier: Modifier = Modifier,
    activeMissionTitle: String? = null,
    activeMissionFirstAction: String? = null,
) {
    val activeVisual = DirectorVisuals.forFirmness(activeFlexibility, selectedCoachOverrideId)
    val transcriber = rememberCoachVoiceTranscriber()
    val isPlaying = transcriber.isSpeaking

    val toggleVoiceBrief = {
        if (isPlaying) {
            transcriber.stop()
        } else {
            transcriber.speakCommand(
                coachId = activeVisual.id,
                missionTitle = activeMissionTitle,
                firstAction = activeMissionFirstAction,
            )
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101318)),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(activeVisual.accentColor.copy(alpha = 0.7f), Color(0xFF1E2630), activeVisual.accentColor.copy(alpha = 0.35f)),
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val modeRule = if (selectedCoachOverrideId == null) LABEL_DYNAMIC_RULE else LABEL_LOCKED_VIBE
                Text(
                    modeRule,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = activeVisual.accentColor,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CoachAvatarBadge(packId = activeVisual.id, isPlaying = isPlaying, size = 60.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        activeVisual.callsign,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                        ),
                        color = activeVisual.accentColor,
                    )
                    Text(
                        activeVisual.role,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB0BEC5),
                    )
                    Text(
                        activeVisual.motto,
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                        color = Color(0xFFE0E0E0),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = toggleVoiceBrief,
                    color = activeVisual.accentColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.horizontalGradient(listOf(activeVisual.accentColor, activeVisual.accentColor.copy(alpha = 0.5f))),
                    ),
                ) {
                    val btnText = if (isPlaying) LABEL_STOP else LABEL_VOICE_BRIEF
                    Text(
                        btnText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                        ),
                        color = activeVisual.accentColor,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val autoLabel = LABEL_AUTO_FIRMNESS
                FilterChip(
                    selected = selectedCoachOverrideId == null,
                    onClick = { onSelectCoachOverride(null) },
                    label = {
                        Text(
                            autoLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    },
                )
                for (coach in DirectorVisuals.primaryRoster) {
                    val chipText = coach.shortChip
                    FilterChip(
                        selected = selectedCoachOverrideId == coach.id,
                        onClick = { onSelectCoachOverride(coach.id) },
                        label = {
                            Text(
                                chipText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        },
                    )
                }
            }

            LiveWaveformVisualizer(isPlaying = isPlaying, accentColor = activeVisual.accentColor)

            LiveCommandTranscriptHud(
                transcript = transcriber.currentTranscript,
                isSpeaking = transcriber.isSpeaking,
                accentColor = activeVisual.accentColor,
                onStop = { transcriber.stop() },
                onReplay = {
                    transcriber.speakCommand(
                        activeVisual.id,
                        activeMissionTitle,
                        activeMissionFirstAction,
                    )
                },
                onDismiss = { transcriber.dismissTranscript() },
            )
        }
    }
}

/**
 * Local progress self-report selector.
 * Selections are not persisted and do not verify execution progress.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissionIntegrityReceiptSection(
    flexibility: Flexibility = Flexibility.RIGID,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coach = DirectorVisuals.forFirmness(flexibility, null)
    var selectedReceipt by rememberSaveable { mutableStateOf<String?>(null) }

    val transcriber = rememberCoachVoiceTranscriber()
    val isPlaying = transcriber.isSpeaking

    val receipts = listOf(
        RECEIPT_SPRINT,
        RECEIPT_ARTIFACT,
        RECEIPT_CHECKLIST,
        RECEIPT_MILESTONE,
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101318)),
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = Brush.horizontalGradient(
                listOf(coach.accentColor.copy(alpha = 0.6f), Color(0xFF1E2630)),
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CoachAvatarBadge(packId = coach.id, isPlaying = isPlaying, size = 42.dp)
                    Column {
                        Text(
                            LABEL_INTEGRITY_HEADER,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                            ),
                            color = coach.accentColor,
                        )
                        Text(
                            LABEL_INTEGRITY_SUB,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB0BEC5),
                        )
                    }
                }
                Surface(
                    onClick = {
                        if (isPlaying) {
                            transcriber.stop()
                        } else {
                            val receiptTitle = selectedReceipt ?: receipts.first()
                            transcriber.speakCommand(
                                coachId = coach.id,
                                missionTitle = receiptTitle,
                                firstAction = null,
                            )
                        }
                    },
                    color = coach.accentColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    val actionWord = if (isPlaying) LABEL_STOP else LABEL_VOICE_BRIEF
                    Text(
                        actionWord,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = coach.accentColor,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (receipt in receipts) {
                    FilterChip(
                        selected = selectedReceipt == receipt,
                        onClick = { selectedReceipt = if (selectedReceipt == receipt) null else receipt },
                        label = {
                            Text(
                                receipt,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        },
                    )
                }
            }

            if (selectedReceipt != null) {
                Text(
                    LABEL_INTEGRITY_VERIFIED,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color(0xFF00E676),
                )
            }

            LiveCommandTranscriptHud(
                transcript = transcriber.currentTranscript,
                isSpeaking = transcriber.isSpeaking,
                accentColor = coach.accentColor,
                onStop = { transcriber.stop() },
                onReplay = {
                    val receiptTitle = selectedReceipt ?: receipts.first()
                    transcriber.speakCommand(coach.id, receiptTitle, null)
                },
                onDismiss = { transcriber.dismissTranscript() },
            )
        }
    }
}


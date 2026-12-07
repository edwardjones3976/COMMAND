package com.command.schedule

import com.command.ui.CommandIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.command.data.db.ScheduleRow
import com.command.followup.isFollowUp
import com.command.domain.dials.Flexibility
import com.command.domain.dials.HandshakeMode
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.MissReason
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.occurrence.SkipReason
import com.command.ui.pauseTitle
import com.command.ui.spirit.CoachAvatarBadge
import com.command.ui.spirit.DirectorVisuals
import com.command.ui.spirit.TacticalCoachRosterCard
import com.command.ui.whenLabel
import com.command.R
import java.time.LocalDate
import java.time.ZoneId

object ScheduleTags {
    const val ADD = "schedule_add"
    const val EMPTY = "schedule_empty"
    const val ATTENTION_BANNER = "schedule_banner_attention"
    const val ATTENTION_ACTION = "schedule_banner_attention_action"
    const val PAUSED_BANNER = "schedule_banner_paused"
    const val PAUSED_ACTION = "schedule_banner_paused_action"
    const val LINK_RELIABILITY = "schedule_link_reliability"
    const val LINK_CONSENTS = "schedule_link_consents"
    const val LINK_HISTORY = "schedule_link_history"
    const val LINK_SETTINGS = "schedule_link_settings"
    const val LINK_CALENDARS = "schedule_link_calendars"
    const val LINK_PROFILES = "schedule_link_profiles"
    const val LINK_HANDSHAKES = "schedule_link_handshakes"
    const val LINK_RULES = "schedule_link_rules"
    const val LINK_REST_WINDOWS = "schedule_link_rest_windows"
    const val LINK_DATA = "schedule_link_data"
    const val MENU_BUTTON = "schedule_menu_button"
    const val MENU_DROPDOWN = "schedule_menu_dropdown"
    const val ENGAGE_FOCUS = "schedule_engage_focus"
    const val SYNC_NOW = "schedule_sync_now"
    const val WARNING_BANNER = "schedule_warning_banner"
    const val WARNING_TRANSITION_BUTTON = "schedule_warning_transition_button"
    const val WARNING_DISMISS_BUTTON = "schedule_warning_dismiss_button"
    const val WARNING_COMPLETE_BUTTON = "schedule_warning_complete_button"
    fun row(occurrenceId: String) = "schedule_row_$occurrenceId"
    fun conflict(occurrenceId: String) = "schedule_conflict_$occurrenceId"
    fun refused(occurrenceId: String) = "schedule_refused_$occurrenceId"
}

@Composable
fun ScheduleRoute(
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenOccurrence: (String) -> Unit,
    onOpenReliability: () -> Unit,
    onOpenConsents: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMissions: () -> Unit = onAdd,
    onOpenCalendars: () -> Unit = onAdd,
    onOpenProfiles: () -> Unit = onOpenSettings,
    onOpenHandshakes: () -> Unit = onOpenSettings,
    onOpenRules: () -> Unit = onOpenSettings,
    onOpenRestWindows: () -> Unit = onOpenSettings,
    onOpenData: () -> Unit = onOpenSettings,
    onOpenTranscribe: () -> Unit = onOpenSettings,
    onOpenCommandPost: (String) -> Unit = onOpenOccurrence,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val syncBriefing by viewModel.syncBriefing.collectAsStateWithLifecycle()
    val coachingBriefSession by viewModel.coachingBriefSession.collectAsStateWithLifecycle()

    // The person can change what alarms depend on in Android's own screens, so look again whenever this one comes back.
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    ScheduleScreen(
        state = state,
        onAdd = onAdd,
        onOpen = onOpen,
        onOpenOccurrence = onOpenOccurrence,
        onOpenReliability = onOpenReliability,
        onOpenConsents = onOpenConsents,
        onOpenHistory = onOpenHistory,
        onOpenSettings = onOpenSettings,
        onOpenMissions = onOpenMissions,
        onOpenCalendars = onOpenCalendars,
        onOpenProfiles = onOpenProfiles,
        onOpenHandshakes = onOpenHandshakes,
        onOpenRules = onOpenRules,
        onOpenRestWindows = onOpenRestWindows,
        onOpenData = onOpenData,
        onOpenTranscribe = onOpenTranscribe,
        onOpenCommandPost = onOpenCommandPost,
        onEndPause = viewModel::endPause,
        onPauseFor = viewModel::pauseFor,
        onSyncCalendar = viewModel::syncCalendar,
        onEngageFocus = viewModel::engageImmediateFocus,
        syncBriefing = syncBriefing,
        onDismissSyncBriefing = viewModel::dismissSyncBriefing,
        onTestAlarm = viewModel::testAlarm,
        coachingBriefSession = coachingBriefSession,
        onUpdateFirmness = viewModel::updateCommitmentFirmness,
        onUpdateIntensity = viewModel::updateCommitmentIntensity,
        onUpdateHandshake = viewModel::updateCommitmentHandshake,
        onUpdateFirstAction = viewModel::updateCommitmentFirstAction,
        onLockBattlePlan = viewModel::lockBattlePlan,
        onDismissCoachingBrief = viewModel::dismissCoachingBrief,
        onStartTransition = viewModel::startTransition,
        onDismissWarning = viewModel::dismissPreAlarmWarning,
    )
}

/** Stateless, so it can be shown in tests without a view model. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    state: ScheduleUiState,
    onAdd: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenReliability: () -> Unit,
    onOpenConsents: () -> Unit,
    onOpenOccurrence: (String) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenMissions: () -> Unit = onAdd,
    onOpenCalendars: () -> Unit = onAdd,
    onOpenProfiles: () -> Unit = {},
    onOpenHandshakes: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onOpenRestWindows: () -> Unit = {},
    onOpenData: () -> Unit = {},
    onOpenTranscribe: () -> Unit = {},
    onOpenCommandPost: (String) -> Unit = {},
    onEndPause: () -> Unit = {},
    onPauseFor: (Int) -> Unit = {},
    onSyncCalendar: () -> Unit = onOpenCalendars,
    onEngageFocus: (String, Int) -> Unit = { _, _ -> },
    syncBriefing: SyncBriefing? = null,
    onDismissSyncBriefing: () -> Unit = {},
    onTestAlarm: () -> Unit = {},
    coachingBriefSession: CoachingBriefSession? = null,
    onUpdateFirmness: (String, Flexibility) -> Unit = { _, _ -> },
    onUpdateIntensity: (String, AlarmIntensitySetting) -> Unit = { _, _ -> },
    onUpdateHandshake: (String, HandshakeMode) -> Unit = { _, _ -> },
    onUpdateFirstAction: (String, String) -> Unit = { _, _ -> },
    onLockBattlePlan: () -> Unit = {},
    onDismissCoachingBrief: () -> Unit = {},
    onStartTransition: (String) -> Unit = {},
    onDismissWarning: (String) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = (state as? ScheduleUiState.Ready)?.today ?: LocalDate.now(zone),
) {
    var selectedCoachOverrideId by rememberSaveable { mutableStateOf<String?>(null) }
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    var showReturningStatusDialog by rememberSaveable { mutableStateOf(true) }
    var showMomentumRunway by rememberSaveable { mutableStateOf((state as? ScheduleUiState.Ready)?.recent?.any { it.state.isFollowUp() } == true) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val oemHelper = androidx.compose.runtime.remember { com.command.reliability.OemAutostart(context) }
    val oemLink = androidx.compose.runtime.remember { oemHelper.find() }
    var oemDismissed by rememberSaveable { mutableStateOf(false) }
    var syncSummaryDismissed by rememberSaveable { mutableStateOf(false) }
    val momentumTranscriber = com.command.ui.spirit.rememberCoachVoiceTranscriber()

    // POST-SYNC COACHING BRIEF PROCESS
    if (coachingBriefSession != null) {
        CoachingBriefDialog(
            session = coachingBriefSession,
            coachOverrideId = selectedCoachOverrideId,
            onUpdateFirmness = onUpdateFirmness,
            onUpdateIntensity = onUpdateIntensity,
            onUpdateHandshake = onUpdateHandshake,
            onUpdateFirstAction = onUpdateFirstAction,
            onLockBattlePlan = onLockBattlePlan,
            onDismiss = onDismissCoachingBrief,
        )
    } else if (syncBriefing != null) {
        val activeCoach = DirectorVisuals.forFirmness(Flexibility.RIGID, selectedCoachOverrideId)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissSyncBriefing,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CoachAvatarBadge(packId = activeCoach.id, isPlaying = false, size = 32.dp)
                    Text(
                        stringResource(R.string.sync_briefing_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.sync_briefing_desc, syncBriefing.armedCount),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.sync_briefing_next, syncBriefing.nextObjectiveTitle),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissSyncBriefing()
                        onTestAlarm()
                    },
                ) {
                    Text(stringResource(R.string.sync_briefing_test_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismissSyncBriefing) {
                    Text(stringResource(R.string.sync_briefing_confirm_action))
                }
            },
        )
    }

    if (showReturningStatusDialog) {
        val activeCoach = DirectorVisuals.forFirmness(Flexibility.RIGID, selectedCoachOverrideId)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReturningStatusDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CoachAvatarBadge(packId = activeCoach.id, isPlaying = false, size = 32.dp)
                    Text(
                        stringResource(R.string.returning_status_check_title),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = activeCoach.accentColor,
                    )
                }
            },
            text = {
                Text(
                    stringResource(R.string.returning_status_check_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = { showReturningStatusDialog = false },
                ) {
                    Text(stringResource(R.string.returning_status_keep))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showReturningStatusDialog = false
                        onOpenProfiles()
                    },
                ) {
                    Text(stringResource(R.string.returning_status_switch))
                }
            },
        )
    }

    Scaffold(
        floatingActionButton = {
            val missionsLabel = stringResource(R.string.schedule_add)
            ExtendedFloatingActionButton(
                onClick = onOpenMissions,
                // Material3 clears the semantics of the text slot, so a screen reader would find this button unnamed (DC1, amendment 38).
                modifier = Modifier.testTag(ScheduleTags.ADD).semantics { contentDescription = missionsLabel },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(missionsLabel, style = MaterialTheme.typography.labelLarge) },
            )
        },
    ) { padding ->
        when (state) {
            ScheduleUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is ScheduleUiState.Ready -> {
                val activeFlexibility = state.upcoming.firstOrNull()?.flexibility ?: Flexibility.RIGID
                val nextTitle = state.upcoming.firstOrNull()?.title.orEmpty()

                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.preAlarmWarning?.let { warning ->
                        item(key = "tminus_warning_banner") {
                            TMinusWarningBanner(
                                warning = warning,
                                onStartTransition = onStartTransition,
                                onDismiss = onDismissWarning,
                            )
                        }
                    }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box {
                                        androidx.compose.material3.IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.testTag(ScheduleTags.MENU_BUTTON),
                                        ) {
                                            Icon(
                                                Icons.Filled.Menu,
                                                contentDescription = stringResource(R.string.schedule_menu),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }

                                        androidx.compose.material3.DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                            modifier = Modifier.testTag(ScheduleTags.MENU_DROPDOWN),
                                        ) {
                                            // TACTICAL CONTROLS
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.schedule_menu_quick_actions),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {},
                                                enabled = false,
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_menu_transcribe)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenTranscribe()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_sync_now)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onSyncCalendar()
                                                },
                                            )
                                            if (state.pausedUntilUtcMs != null) {
                                                androidx.compose.material3.DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.schedule_menu_resume)) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onEndPause()
                                                    },
                                                )
                                            } else {
                                                androidx.compose.material3.DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.schedule_menu_pause_1h)) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onPauseFor(1)
                                                    },
                                                )
                                                androidx.compose.material3.DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.schedule_menu_pause_4h)) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onPauseFor(4)
                                                    },
                                                )
                                                androidx.compose.material3.DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.schedule_menu_pause_12h)) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onPauseFor(12)
                                                    },
                                                )
                                            }

                                            androidx.compose.material3.HorizontalDivider()

                                            // CALENDAR & SCHEDULE
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.schedule_menu_cat_calendar),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {},
                                                enabled = false,
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_calendars)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenCalendars()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_rest_windows)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenRestWindows()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_rules)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenRules()
                                                },
                                            )

                                            androidx.compose.material3.HorizontalDivider()

                                            // COACHING & HANDSHAKES
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.schedule_menu_cat_coaching),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {},
                                                enabled = false,
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_profiles)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenProfiles()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_handshakes)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenHandshakes()
                                                },
                                            )

                                            androidx.compose.material3.HorizontalDivider()

                                            // EXECUTION & DIAGNOSTICS
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.schedule_menu_cat_diagnostics),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {},
                                                enabled = false,
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_history)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenHistory()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_reliability)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenReliability()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_consents)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenConsents()
                                                },
                                            )

                                            androidx.compose.material3.HorizontalDivider()

                                            // SYSTEM & DATA
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(R.string.schedule_menu_cat_system),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {},
                                                enabled = false,
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_data)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenData()
                                                },
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(R.string.schedule_link_settings)) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onOpenSettings()
                                                },
                                            )
                                        }
                                    }

                                    Text(
                                        stringResource(R.string.schedule_hud_badge),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("schedule_integrity_badge"),
                                    ) {
                                        Text(
                                            stringResource(R.string.accountability_integrity_badge, state.integrityScore),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.schedule_hud_tactical),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                    androidx.compose.material3.IconButton(
                                        onClick = onOpenSettings,
                                        modifier = Modifier.testTag(ScheduleTags.LINK_SETTINGS),
                                    ) {
                                        Icon(
                                            Icons.Filled.Settings,
                                            contentDescription = stringResource(R.string.schedule_link_settings),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Text(
                                stringResource(R.string.schedule_title),
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.semantics { heading() },
                            )
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(onClick = onOpenHistory, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.LINK_HISTORY)) { Text(stringResource(R.string.schedule_link_history)) }
                                TextButton(onClick = onOpenReliability, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.LINK_RELIABILITY)) { Text(stringResource(R.string.schedule_link_reliability)) }
                                TextButton(onClick = onOpenConsents, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.LINK_CONSENTS)) { Text(stringResource(R.string.schedule_link_consents)) }
                            }
                        }
                    }
                    item {
                        val activeMission = state.upcoming.firstOrNull() ?: state.recent.firstOrNull()
                        TacticalCoachRosterCard(
                            activeFlexibility = activeFlexibility,
                            selectedCoachOverrideId = selectedCoachOverrideId,
                            onSelectCoachOverride = { selectedCoachOverrideId = it },
                            activeMissionTitle = activeMission?.title,
                            activeMissionFirstAction = null,
                        )
                        if (activeMission != null) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { onOpenCommandPost(activeMission.occurrenceId) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("schedule_enter_command_post"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                ),
                            ) {
                                Icon(CommandIcons.Security, contentDescription = null)
                                Spacer(Modifier.padding(4.dp))
                                Text(
                                    stringResource(R.string.schedule_enter_command_post),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                    }

                    // T-MINUS 5 MINUTE SMART PRE-ALARM WARNING
                    val nowMs = System.currentTimeMillis()
                    val nextUpcoming = state.upcoming.firstOrNull()
                    val timeUntilNextMs = if (nextUpcoming != null) nextUpcoming.scheduledAtUtc - nowMs else Long.MAX_VALUE
                    if (nextUpcoming != null && timeUntilNextMs in 1L..(5 * 60 * 1000L)) {
                        val minutesLeft = ((timeUntilNextMs + 59_999L) / 60_000L).coerceAtLeast(1).toInt()
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        stringResource(R.string.schedule_warning_tminus_title, minutesLeft),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Text(
                                        stringResource(R.string.schedule_warning_tminus_body, nextUpcoming.title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }

                    // POST-HANDSHAKE MOMENTUM RUNWAY (FIRST 5 MINUTES)
                    if (showMomentumRunway && state.recent.isNotEmpty()) {
                        val targetOccurrence = state.recent.first()
                        item {
                            val activeCoach = DirectorVisuals.forFirmness(targetOccurrence.flexibility, selectedCoachOverrideId)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        stringResource(R.string.schedule_momentum_title),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        stringResource(R.string.schedule_momentum_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        stringResource(R.string.schedule_momentum_target, targetOccurrence.title),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = { showMomentumRunway = false },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.schedule_momentum_complete_action))
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                if (momentumTranscriber.isSpeaking) {
                                                    momentumTranscriber.stop()
                                                } else {
                                                    momentumTranscriber.speakCommand(
                                                        coachId = activeCoach.id,
                                                        missionTitle = targetOccurrence.title,
                                                        firstAction = null,
                                                    )
                                                }
                                            },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Icon(
                                                imageVector = CommandIcons.VolumeUp,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(if (momentumTranscriber.isSpeaking) R.string.coach_stop_task_action else R.string.schedule_momentum_speak_action))
                                        }
                                        OutlinedButton(
                                            onClick = { showMomentumRunway = false },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.schedule_momentum_dismiss_action))
                                        }
                                    }

                                    com.command.ui.spirit.LiveCommandTranscriptHud(
                                        transcript = momentumTranscriber.currentTranscript,
                                        isSpeaking = momentumTranscriber.isSpeaking,
                                        accentColor = activeCoach.accentColor,
                                        onStop = { momentumTranscriber.stop() },
                                        onReplay = {
                                            momentumTranscriber.speakCommand(
                                                coachId = activeCoach.id,
                                                missionTitle = targetOccurrence.title,
                                                firstAction = null,
                                            )
                                        },
                                        onDismiss = { momentumTranscriber.dismissTranscript() },
                                    )
                                }
                            }
                        }
                    }

                    // OEM AUTOSTART BANNER
                    if (oemLink != null && !oemDismissed) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        stringResource(R.string.oem_autostart_banner_title),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                    Text(
                                        stringResource(R.string.oem_autostart_banner_body, oemLink.maker),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = {
                                                try {
                                                    context.startActivity(oemLink.intent)
                                                } catch (_: Exception) {}
                                            },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.oem_autostart_banner_action))
                                        }
                                        OutlinedButton(
                                            onClick = { oemDismissed = true },
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.editor_cancel))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // TACTICAL RECONCILED SUMMARY CARD
                    if (!syncSummaryDismissed && state.upcoming.isNotEmpty()) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            stringResource(R.string.sync_card_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        androidx.compose.material3.IconButton(
                                            onClick = { syncSummaryDismissed = true },
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.sync_card_dismiss))
                                        }
                                    }
                                    Text(
                                        stringResource(R.string.sync_card_title, state.upcoming.size),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = onTestAlarm,
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.sync_card_test_action))
                                        }
                                        OutlinedButton(
                                            onClick = onOpenCalendars,
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        ) {
                                            Text(stringResource(R.string.sync_card_review_action))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.pausedUntilUtcMs != null) {
                        item { PausedBanner(pauseTitle(state.pausedUntilUtcMs, zone, today), onAction = onEndPause) }
                    }
                    if (state.problems > 0) {
                        item { AttentionBanner(problems = state.problems, onAction = onOpenReliability) }
                    }
                    if (state.upcoming.isEmpty() && state.recent.isEmpty()) {
                        item { Empty() }
                    }
                    if (state.upcoming.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.schedule_section_upcoming)) }
                        items(state.upcoming, key = { it.occurrenceId }) {
                            RowCard(
                                row = it,
                                zone = zone,
                                today = today,
                                pausedUntilUtcMs = state.pausedUntilUtcMs,
                                selectedCoachOverrideId = selectedCoachOverrideId,
                                onOpen = onOpen,
                                onOpenOccurrence = onOpenOccurrence,
                                onOpenReliability = onOpenReliability,
                                conflicted = it.occurrenceId in state.conflicted,
                            )
                        }
                    }
                    if (state.recent.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.schedule_section_recent)) }
                        items(state.recent, key = { it.occurrenceId }) {
                            RowCard(
                                row = it,
                                zone = zone,
                                today = today,
                                pausedUntilUtcMs = state.pausedUntilUtcMs,
                                selectedCoachOverrideId = selectedCoachOverrideId,
                                onOpen = onOpen,
                                onOpenOccurrence = onOpenOccurrence,
                                onOpenReliability = onOpenReliability,
                            )
                        }
                    }
                    // Room under the last row for the new-mission button.
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
}

@Composable
private fun Empty() {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag(ScheduleTags.EMPTY), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.schedule_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.schedule_empty_body), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PausedBanner(title: String, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(ScheduleTags.PAUSED_BANNER),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.pause_body), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.PAUSED_ACTION)) {
                Text(stringResource(R.string.pause_resume), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun AttentionBanner(problems: Int, onAction: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(ScheduleTags.ATTENTION_BANNER),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(pluralStringResource(R.plurals.reliability_summary_problems_title, problems, problems), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.schedule_banner_attention_body), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.ATTENTION_ACTION)) {
                Text(stringResource(R.string.schedule_banner_attention_action), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun RowCard(
    row: ScheduleRow,
    zone: ZoneId,
    today: LocalDate,
    pausedUntilUtcMs: Long?,
    selectedCoachOverrideId: String?,
    onOpen: (String) -> Unit,
    onOpenOccurrence: (String) -> Unit,
    onOpenReliability: () -> Unit,
    conflicted: Boolean = false,
) {
    val whenText = whenLabel(row.scheduledAtUtc, zone, today)
    val state = stateLabel(row, pausedUntilUtcMs)
    val refused = isRefused(row, pausedUntilUtcMs)
    val described = stringResource(R.string.schedule_row_description, row.title, whenText, state)
    val warning = stringResource(R.string.schedule_conflict)
    val description = if (conflicted) "$described, $warning" else described
    val coach = DirectorVisuals.forFirmness(row.flexibility, selectedCoachOverrideId)

    Card(
        // An occurrence that is waiting for an answer opens its questions; everything else opens the mission.
        onClick = { if (row.state.isFollowUp()) onOpenOccurrence(row.occurrenceId) else onOpen(row.missionId) },
        modifier = Modifier.fillMaxWidth().testTag(ScheduleTags.row(row.occurrenceId)).semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    CoachAvatarBadge(packId = coach.id, isPlaying = false, size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(row.title, style = MaterialTheme.typography.titleLarge)
                        Text(
                            coach.callsign,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = coach.accentColor,
                        )
                    }
                }
                Text(
                    stringResource(if (row.flexibility == Flexibility.RIGID) R.string.schedule_badge_fixed else R.string.schedule_badge_flexible),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(whenText, style = MaterialTheme.typography.bodyLarge)
                    Text(state, style = MaterialTheme.typography.bodyLarge, color = if (refused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary)
                }
            }
            if (refused) {
                TextButton(onClick = onOpenReliability, modifier = Modifier.heightIn(min = 48.dp).testTag(ScheduleTags.refused(row.occurrenceId))) {
                    Text(stringResource(R.string.schedule_link_reliability), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (conflicted) {
                Text(
                    stringResource(R.string.schedule_conflict),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(ScheduleTags.conflict(row.occurrenceId)),
                )
            }
        }
    }
}

/** Whether this row is still to come and will not ring because the platform refused its alarm. Inside a pause it is the pause that holds it back. */
private fun isRefused(row: ScheduleRow, pausedUntilUtcMs: Long?): Boolean =
    (row.state == OccurrenceState.SCHEDULED || row.state == OccurrenceState.ARMED) && row.armMode == ArmMode.REFUSED && !isHeld(row, pausedUntilUtcMs)

/** Inside a pause nothing is armed, whatever the row says: it will not ring. */
private fun isHeld(row: ScheduleRow, pausedUntilUtcMs: Long?): Boolean = pausedUntilUtcMs != null && row.scheduledAtUtc < pausedUntilUtcMs

/** What happened to an occurrence, in the plain words the history will use. Silenced and missed are never called started. */
@Composable
private fun stateLabel(row: ScheduleRow, pausedUntilUtcMs: Long?): String = stringResource(
    when (row.state) {
        OccurrenceState.SCHEDULED, OccurrenceState.ARMED ->
            when {
                isHeld(row, pausedUntilUtcMs) -> R.string.schedule_state_held
                isRefused(row, pausedUntilUtcMs) -> R.string.schedule_state_refused
                // Only the soonest alarms are set (MissionRepository.FIRE_ALARM_BUDGET): one further off waits its turn, which is not a fault.
                row.state == OccurrenceState.SCHEDULED -> R.string.schedule_state_waiting
                row.armMode == ArmMode.INEXACT -> R.string.schedule_state_set_inexact
                else -> R.string.schedule_state_set
            }
        OccurrenceState.FIRING -> R.string.schedule_state_ringing
        OccurrenceState.ACKNOWLEDGED, OccurrenceState.GUIDED_START -> R.string.schedule_state_acknowledged
        OccurrenceState.STARTED_SELF_REPORTED, OccurrenceState.WORKING_SELF_REPORTED -> R.string.schedule_state_started
        OccurrenceState.COMPLETED_SELF_REPORTED -> R.string.schedule_state_done
        OccurrenceState.MISSED ->
            when (row.missReason) {
                MissReason.DOWNTIME -> R.string.schedule_state_missed_off
                MissReason.PAUSED -> R.string.schedule_state_paused
                else -> R.string.schedule_state_missed
            }
        OccurrenceState.SAFETY_SILENCED -> R.string.schedule_state_silenced
        OccurrenceState.SKIPPED ->
            if (row.skipReason == SkipReason.CALENDAR_CANCELLED || row.skipReason == SkipReason.CALENDAR_REMOVED) {
                R.string.schedule_state_cancelled
            } else {
                R.string.schedule_state_skipped
            }
        OccurrenceState.DELAYED -> R.string.schedule_state_delayed
        OccurrenceState.BLOCKED -> R.string.schedule_state_blocked
        OccurrenceState.UNCONFIRMED -> R.string.schedule_state_unconfirmed
        OccurrenceState.RECOVERY_OFFERED -> R.string.schedule_state_reset
    },
)

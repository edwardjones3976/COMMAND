package com.command.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.command.data.ConflictStrategy
import com.command.R
import com.command.data.db.ScheduleRow
import com.command.domain.dials.Flexibility
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

object MissionsTags {
    const val SCREEN = "missions_screen"
    const val TAB_24H = "missions_tab_24h"
    const val TAB_7D = "missions_tab_7d"
    const val FAB_NEW_MISSION = "missions_fab_new_mission"
    const val MINI_MENU = "missions_mini_menu"
    const val MINI_ADD = "missions_mini_add"
    const val MINI_DELETE = "missions_mini_delete"
    const val CONFLICT_BADGE = "missions_conflict_badge"
    const val EDIT_DIALOG = "missions_edit_dialog"
    const val CONFLICT_DIALOG = "missions_conflict_dialog"
    fun activityBlock(occurrenceId: String) = "missions_block_$occurrenceId"
}

@Composable
fun MissionsRoute(
    onBack: () -> Unit,
    onOpenEditor: (String?) -> Unit,
    onAddNewMission: () -> Unit,
    viewModel: ScheduleViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conflict by viewModel.conflict.collectAsStateWithLifecycle()
    val conflictProblem by viewModel.conflictProblem.collectAsStateWithLifecycle()
    conflict?.let { ConflictResolutionDialog(it.first, it.second, viewModel::dismissConflict, viewModel::resolveConflict) }
    if (conflictProblem) AlertDialog(onDismissRequest = viewModel::dismissConflict,
        text = { Text(stringResource(R.string.studio_conflict_problem)) },
        confirmButton = { TextButton(onClick = viewModel::dismissConflict) { Text(stringResource(R.string.editor_cancel)) } })

    val briefing by viewModel.coachingBriefSession.collectAsStateWithLifecycle()
    briefing?.let { CoachingBriefDialog(it, null, viewModel::updateCommitmentFirmness,
        viewModel::updateCommitmentIntensity, viewModel::updateCommitmentHandshake,
        viewModel::updateCommitmentFirstAction, viewModel::lockBattlePlan, viewModel::dismissCoachingBrief) }


    MissionsScreen(
        state = state,
        onBack = onBack,
        onAddNewMission = onAddNewMission,
        onOpenEditor = onOpenEditor,
        onSyncCalendar = viewModel::syncCalendar,
        onDeleteActivity = viewModel::deleteActivity,
        onOpenConflict = viewModel::openConflict,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionsScreen(
    state: ScheduleUiState,
    onBack: () -> Unit,
    onAddNewMission: () -> Unit,
    onOpenEditor: (String?) -> Unit,
    onSyncCalendar: () -> Unit,
    onDeleteActivity: (String) -> Unit,
    onOpenConflict: (String) -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 7 })
    val coroutineScope = rememberCoroutineScope()
    var miniMenuExpanded by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    // Dialog states
    var deletingRow by remember { mutableStateOf<ScheduleRow?>(null) }

    val readyState = state as? ScheduleUiState.Ready
    val today = readyState?.today ?: LocalDate.now(zone)
    val nowMs = System.currentTimeMillis()

    Scaffold(
        modifier = Modifier.testTag(MissionsTags.SCREEN),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.missions_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.editor_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSyncCalendar) {
                        Icon(
                            Icons.Filled.Sync,
                            contentDescription = stringResource(R.string.schedule_sync_now),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { miniMenuExpanded = true },
                    modifier = Modifier.testTag(MissionsTags.FAB_NEW_MISSION),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    text = {
                        Text(
                            stringResource(R.string.missions_mini_new_mission),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )

                DropdownMenu(
                    expanded = miniMenuExpanded,
                    onDismissRequest = { miniMenuExpanded = false },
                    modifier = Modifier.testTag(MissionsTags.MINI_MENU),
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.missions_mini_add_task)) },
                        onClick = {
                            miniMenuExpanded = false
                            onAddNewMission()
                        },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        modifier = Modifier.testTag(MissionsTags.MINI_ADD),
                    )

                }
            }
        },
    ) { padding ->
        if (readyState == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                // Primary Tab Row: 24h vs 7d
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.testTag(MissionsTags.TAB_24H),
                        text = {
                            Text(
                                stringResource(R.string.missions_tab_24h),
                                fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.testTag(MissionsTags.TAB_7D),
                        text = {
                            Text(
                                stringResource(R.string.missions_tab_7d),
                                fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                    )
                }

                if (selectedTab == 0) {
                    // 24-Hour View
                    val upcoming24h = readyState.upcoming.filter {
                        it.scheduledAtUtc in nowMs..(nowMs + 24 * 3_600_000L)
                    }

                    if (upcoming24h.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.missions_empty_24h),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(upcoming24h, key = { it.occurrenceId }) { item ->
                                val isConflicted = item.occurrenceId in readyState.conflicted
                                ActivityBlock(
                                    row = item,
                                    isConflicted = isConflicted,
                                    zone = zone,
                                    onClick = { onOpenEditor(item.missionId) },
                                    onConflictClick = { onOpenConflict(item.occurrenceId) },
                                    onDeleteClick = { deletingRow = item },
                                )
                            }
                        }
                    }
                } else {
                    val days = (0..6).map { today.plusDays(it.toLong()) }

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Horizontal 7-Day Selector Bar
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(days) { index, day ->
                                val count = readyState.upcoming.count {
                                    val occDate = Instant.ofEpochMilli(it.scheduledAtUtc).atZone(zone).toLocalDate()
                                    occDate == day
                                }
                                val dayName = if (index == 0) {
                                    stringResource(R.string.schedule_when_today, "").split(",").firstOrNull()?.trim() ?: ""
                                } else {
                                    day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                                }
                                val labelText = "$dayName ${day.dayOfMonth} ($count)"

                                FilterChip(
                                    selected = pagerState.currentPage == index,
                                    onClick = {
                                        coroutineScope.launch {
                                            pagerState.animateScrollToPage(index)
                                        }
                                    },
                                    label = {
                                        Text(
                                            labelText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (pagerState.currentPage == index) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                )
                            }
                        }

                        // Swipeable 7-Day View
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { pageIndex ->
                            val currentDay = days[pageIndex]
                            val dayStartUtc = currentDay.atStartOfDay(zone).toInstant().toEpochMilli()
                            val dayEndUtc = currentDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

                            val dayActivities = readyState.upcoming.filter {
                                it.scheduledAtUtc in dayStartUtc until dayEndUtc
                            }

                            if (dayActivities.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        stringResource(R.string.missions_empty_day),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(dayActivities, key = { it.occurrenceId }) { item ->
                                        val isConflicted = item.occurrenceId in readyState.conflicted
                                        ActivityBlock(
                                            row = item,
                                            isConflicted = isConflicted,
                                            zone = zone,
                                            onClick = { onOpenEditor(item.missionId) },
                                            onConflictClick = { onOpenConflict(item.occurrenceId) },
                                            onDeleteClick = { deletingRow = item },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Delete Confirmation Dialog
    deletingRow?.let { row ->
        AlertDialog(
            onDismissRequest = { deletingRow = null },
            title = { Text(stringResource(R.string.missions_delete_dialog_title)) },
            text = { Text(stringResource(R.string.studio_delete_named, row.title)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteActivity(row.missionId)
                        deletingRow = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.missions_delete_confirm_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingRow = null }) {
                    Text(stringResource(R.string.editor_cancel))
                }
            },
        )
    }
}

@Composable
private fun ActivityBlock(
    row: ScheduleRow,
    isConflicted: Boolean,
    zone: ZoneId,
    onClick: () -> Unit,
    onConflictClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val localTime = Instant.ofEpochMilli(row.scheduledAtUtc).atZone(zone).toLocalTime()
    val timeFormatted = String.format(Locale.US, "%02d:%02d", localTime.hour, localTime.minute)

    // Concise description strictly clamped to max 24 chars as required
    val conciseDesc = row.title.take(24)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(MissionsTags.activityBlock(row.occurrenceId))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
        border = if (isConflicted) BorderStroke(1.5.dp, MaterialTheme.colorScheme.error) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Time Range
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Filled.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        timeFormatted,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                // Calendar Synced Badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(
                        Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        stringResource(R.string.missions_sync_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            // Title & Concise Description (no more than 24 characters)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    conciseDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            // Bottom Badges & Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Firmness indicator
                    val firmnessText = if (row.flexibility == Flexibility.RIGID) {
                        stringResource(R.string.schedule_badge_fixed)
                    } else {
                        stringResource(R.string.schedule_badge_flexible)
                    }
                    Text(
                        firmnessText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )

                    // Conflict Badge (Interactive)
                    if (isConflicted) {
                        Row(
                            modifier = Modifier
                                .testTag(MissionsTags.CONFLICT_BADGE)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .clickable(onClick = onConflictClick)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Text(
                                stringResource(R.string.missions_conflict_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                // Edit & Delete actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.missions_edit_dialog_title),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDeleteClick, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.editor_delete),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun ConflictResolutionDialog(
    rowA: ScheduleRow,
    rowB: ScheduleRow,
    onDismiss: () -> Unit,
    onResolve: (ConflictStrategy) -> Unit,
) {
    var selectedStrategy by rememberSaveable { mutableStateOf(ConflictStrategy.COINCIDE) }

    val strategies = listOf(
        ConflictStrategy.COINCIDE to Pair(
            stringResource(R.string.missions_conflict_coincide_title),
            stringResource(R.string.missions_conflict_coincide_desc),
        ),
        ConflictStrategy.BLEND to Pair(
            stringResource(R.string.missions_conflict_blend_title),
            stringResource(R.string.missions_conflict_blend_desc),
        ),
        ConflictStrategy.BREAK to Pair(
            stringResource(R.string.missions_conflict_break_title),
            stringResource(R.string.missions_conflict_break_desc),
        ),
        ConflictStrategy.MOVE to Pair(
            stringResource(R.string.missions_conflict_move_title),
            stringResource(R.string.missions_conflict_move_desc),
        ),
        ConflictStrategy.MERGE to Pair(
            stringResource(R.string.missions_conflict_merge_title),
            stringResource(R.string.missions_conflict_merge_desc),
        ),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(MissionsTags.CONFLICT_DIALOG),
        title = {
            Text(
                stringResource(R.string.missions_conflict_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text(
                        stringResource(R.string.missions_conflict_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                        ),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                rowA.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (rowB.occurrenceId != rowA.occurrenceId) {
                                Text(
                                    rowB.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                item { Text(stringResource(R.string.studio_conflict_scope, rowA.title, rowB.title)) }
                items(strategies) { (strategy, texts) ->
                    val (stratTitle, stratDesc) = texts
                    OutlinedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedStrategy = strategy },
                        border = if (selectedStrategy == strategy) {
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        },
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = if (selectedStrategy == strategy) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedStrategy == strategy,
                                onClick = { selectedStrategy = strategy },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stratTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    stratDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onResolve(selectedStrategy) }) {
                Text(stringResource(R.string.missions_edit_save_action))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.missions_conflict_dismiss_action))
            }
        },
    )
}

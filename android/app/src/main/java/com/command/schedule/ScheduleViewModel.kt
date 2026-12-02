package com.command.schedule

import androidx.lifecycle.ViewModel
import com.command.alarm.ReliabilityMonitor
import com.command.data.CalendarSync
import com.command.data.MissionRepository
import com.command.data.TestRingSpec
import com.command.data.db.ScheduleRow
import com.command.domain.time.Clock
import com.command.domain.reliability.Reliability
import com.command.ui.guardedScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import com.command.domain.dials.HandshakeMode
import com.command.domain.dials.Flexibility

data class SyncBriefing(
    val armedCount: Int,
    val nextObjectiveTitle: String,
)

enum class AlarmIntensitySetting { MAXIMUM, FIRM, GENTLE }

data class SyncedCommitment(
    val occurrenceId: String,
    val missionId: String,
    val title: String,
    val timeLabel: String,
    val flexibility: Flexibility = Flexibility.RIGID,
    val intensity: AlarmIntensitySetting = AlarmIntensitySetting.MAXIMUM,
    val handshakeMode: HandshakeMode = HandshakeMode.TWO_STEP,
    val firstAction: String = "",
    val intensityChanged: Boolean = false,
    val handshakeChanged: Boolean = false,
)

data class CoachingBriefSession(
    val commitments: List<SyncedCommitment>,
    val activeIndex: Int = 0,
)

data class PreAlarmWarning(
    val occurrenceId: String,
    val missionId: String,
    val title: String,
    val remainingMs: Long,
    val scheduledAtUtc: Long,
    val isTransitionActive: Boolean = false,
)

sealed interface ScheduleUiState {
    data object Loading : ScheduleUiState

    /**
     * [upcoming] runs soonest first; [recent] is what already happened, newest first. [problems] is how many things can stop an
     * alarm from ringing right now (none when all is well); the reliability page names each one.
     */
    data class Ready(
        val upcoming: List<ScheduleRow>,
        val recent: List<ScheduleRow>,
        val problems: Int,
        /** When the pause in force ends, or null when COMMAND is not paused. */
        val pausedUntilUtcMs: Long? = null,
        /** The clock's day, which the labels ("Today", "Tomorrow") are counted from; part of the state so that they follow it across midnight. */
        val today: LocalDate = LocalDate.now(),
        /** The occurrences that overlap another one still to come. */
        val conflicted: Set<String> = emptySet(),
        val preAlarmWarning: PreAlarmWarning? = null,
        val integrityScore: Int = 100,
        val integrityRank: String = "HONOR GUARD",
    ) : ScheduleUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val missions: MissionRepository,
    private val monitor: ReliabilityMonitor,
    private val clock: Clock,
    private val sync: CalendarSync? = null,
    private val integrityManager: com.command.accountability.TacticalIntegrityManager? = null,
) : ViewModel() {

    private val problems = MutableStateFlow(0)
    private val dismissedWarningId = MutableStateFlow<String?>(null)
    private val activeTransitionId = MutableStateFlow<String?>(null)

    /** The list is read again every minute, so the window of recent history keeps moving while the screen stays open. */
    private val everyMinute = flow {
        while (true) {
            emit(Unit)
            delay(REFRESH_MS)
        }
    }

    private val ticker = flow {
        while (true) {
            emit(Unit)
            delay(10_000L)
        }
    }

    private val warningState = combine(dismissedWarningId, activeTransitionId, ticker) { dismissed, transition, _ ->
        dismissed to transition
    }

    private val integrityFlow = integrityManager?.integrity ?: kotlinx.coroutines.flow.flowOf(com.command.accountability.TacticalIntegrityState())

    // The list is read again every minute, which is also when a pause that has run out stops being shown.
    val state: StateFlow<ScheduleUiState> = combine(
        everyMinute.flatMapLatest { missions.observeSchedule() },
        problems,
        missions.observePause(),
        missions.observeConflicted(),
        combine(warningState, integrityFlow) { w, i -> Pair(w, i) },
    ) { schedule, problemCount, pause, conflicted, (warn, integrity) ->
        val (dismissedId, transitionId) = warn
        val now = clock.nowMs()
        val nextArmed = schedule.upcoming.firstOrNull {
            it.scheduledAtUtc > now && it.state == com.command.domain.occurrence.OccurrenceState.ARMED &&
                it.armMode != com.command.domain.occurrence.ArmMode.REFUSED && (pause == null || it.scheduledAtUtc >= pause.untilUtcMs)
        }
        val warning = if (nextArmed != null && nextArmed.occurrenceId != dismissedId) {
            val delta = nextArmed.scheduledAtUtc - now
            if (delta in 1..300_000L) {
                PreAlarmWarning(
                    occurrenceId = nextArmed.occurrenceId,
                    missionId = nextArmed.missionId,
                    title = nextArmed.title,
                    remainingMs = delta,
                    scheduledAtUtc = nextArmed.scheduledAtUtc,
                    isTransitionActive = (transitionId == nextArmed.occurrenceId),
                )
            } else null
        } else null

        ScheduleUiState.Ready(
            schedule.upcoming, schedule.recent, problemCount, pause?.untilUtcMs?.takeIf { it > now },
            Instant.ofEpochMilli(now).atZone(clock.zone()).toLocalDate(), conflicted,
            preAlarmWarning = warning,
            integrityScore = integrity.score,
            integrityRank = when (integrity.rank) {
                com.command.accountability.TacticalRank.HONOR_GUARD -> "HONOR GUARD"
                com.command.accountability.TacticalRank.DISCIPLINED -> "DISCIPLINED"
                com.command.accountability.TacticalRank.PROBATION -> "ON PROBATION"
                com.command.accountability.TacticalRank.COMPROMISED -> "COMPROMISED"
            },
        )
    }.stateIn(guardedScope, SharingStarted.WhileSubscribed(5_000), ScheduleUiState.Loading)


    fun startTransition(occurrenceId: String) {
        activeTransitionId.value = occurrenceId
    }

    fun dismissPreAlarmWarning(occurrenceId: String) {
        dismissedWarningId.value = occurrenceId
    }

    /**
     * Android lets the person change any of what alarms depend on outside the app, so the screen asks again when it returns. What
     * it finds is also written down, so a permission taken away in settings is on the record the moment the app is looked at.
     */
    fun onResume() {
        guardedScope.launch { problems.value = Reliability.assess(monitor.refresh()).problems.size }
    }

    /** Ends the pause now. */
    fun endPause() {
        guardedScope.launch { missions.resume() }
    }

    /** Pauses alarms for the given number of hours. */
    fun pauseFor(hours: Int) {
        guardedScope.launch { missions.pause(hours * 3_600_000L) }
    }

    private val _syncBriefing = MutableStateFlow<SyncBriefing?>(null)
    val syncBriefing: StateFlow<SyncBriefing?> = _syncBriefing

    private val _coachingBriefSession = MutableStateFlow<CoachingBriefSession?>(null)
    val coachingBriefSession: StateFlow<CoachingBriefSession?> = _coachingBriefSession.asStateFlow()

    /** Triggers Google Calendar synchronization and emits tactical briefing on completion. */
    fun syncCalendar() {
        val defaultMission = "Immediate Objective"
        guardedScope.launch {
            sync?.let { s ->
                s.refreshSources()
                s.run()
            }
            val upcomingList = missions.observeSchedule().first().upcoming
            val commitments = upcomingList.distinctBy { it.missionId }.mapNotNull { row ->
                val mission = missions.get(row.missionId) ?: return@mapNotNull null
                if (mission.source != com.command.domain.model.MissionSource.MANUAL) return@mapNotNull null
                val localTime = Instant.ofEpochMilli(row.scheduledAtUtc).atZone(clock.zone()).toLocalTime()
                val profile = missions.effectiveProfile(mission.id)
                val chain = profile?.handshakeChainJson?.let { com.command.data.ChainJson.decode(it) }
                SyncedCommitment(row.occurrenceId, row.missionId, row.title, localTime.toString(),
                    row.flexibility, intensity = when (profile?.alertIntensity) { 1, 2 -> AlarmIntensitySetting.GENTLE; 3, 4 -> AlarmIntensitySetting.FIRM; else -> AlarmIntensitySetting.MAXIMUM },
                    handshakeMode = chain?.steps?.firstOrNull()?.mode ?: HandshakeMode.TWO_STEP, firstAction = mission.firstAction)
            }
            val nextTitle = commitments.firstOrNull()?.title ?: defaultMission
            _coachingBriefSession.value = CoachingBriefSession(commitments)
            _syncBriefing.value = SyncBriefing(
                armedCount = commitments.size,
                nextObjectiveTitle = nextTitle,
            )
        }
    }

    fun updateCommitmentFirmness(occurrenceId: String, flexibility: Flexibility) {
        val current = _coachingBriefSession.value ?: return
        val updated = current.commitments.map {
            if (it.occurrenceId == occurrenceId) it.copy(flexibility = flexibility) else it
        }
        _coachingBriefSession.value = current.copy(commitments = updated)
    }

    fun updateCommitmentIntensity(occurrenceId: String, intensity: AlarmIntensitySetting) {
        val current = _coachingBriefSession.value ?: return
        val updated = current.commitments.map {
            if (it.occurrenceId == occurrenceId) it.copy(intensity = intensity, intensityChanged = true) else it
        }
        _coachingBriefSession.value = current.copy(commitments = updated)
    }

    fun updateCommitmentHandshake(occurrenceId: String, handshakeMode: HandshakeMode) {
        val current = _coachingBriefSession.value ?: return
        val updated = current.commitments.map {
            if (it.occurrenceId == occurrenceId) it.copy(handshakeMode = handshakeMode, handshakeChanged = true) else it
        }
        _coachingBriefSession.value = current.copy(commitments = updated)
    }

    fun updateCommitmentFirstAction(occurrenceId: String, firstAction: String) {
        val current = _coachingBriefSession.value ?: return
        val updated = current.commitments.map {
            if (it.occurrenceId == occurrenceId) it.copy(firstAction = firstAction) else it
        }
        _coachingBriefSession.value = current.copy(commitments = updated)
    }

    fun lockBattlePlan() {
        val session = _coachingBriefSession.value ?: return
        guardedScope.launch {
            for (c in session.commitments) {
                val step = c.firstAction.trim()
                missions.updateTacticalParameters(c.missionId, c.flexibility, step,
                    if (c.intensityChanged) when (c.intensity) { AlarmIntensitySetting.MAXIMUM -> 5; AlarmIntensitySetting.FIRM -> 3; AlarmIntensitySetting.GENTLE -> 1 } else null,
                    c.handshakeMode.takeIf { c.handshakeChanged })
            }
            _coachingBriefSession.value = null
            _syncBriefing.value = null
        }
    }

    fun dismissCoachingBrief() {
        _coachingBriefSession.value = null
        _syncBriefing.value = null
    }

    fun dismissSyncBriefing() {
        _syncBriefing.value = null
    }

    /** Triggers an immediate test alarm to verify device readiness. */
    fun testAlarm() {
        val testTitle = "Combat Alarm Test"
        val testAction = "Verify alarm audio volume, vibration, and handshake challenge."
        guardedScope.launch {
            missions.testRing(
                TestRingSpec(
                    testTitle,
                    testAction,
                    starterMinutes = 5,
                ),
            )
        }
    }

    /** Triggers immediate aggressive task focus combat sprint. */
    fun engageImmediateFocus(taskTitle: String, durationMinutes: Int = 5) {
        val defaultTitle = "Immediate Focus Task"
        val actionText = "Engage objective immediately. First 5 minutes non-negotiable."
        guardedScope.launch {
            missions.testRing(
                TestRingSpec(
                    taskTitle.ifBlank { defaultTitle },
                    actionText,
                    starterMinutes = durationMinutes.coerceIn(1, 60),
                ),
            )
        }
    }

    private val _conflict = MutableStateFlow<Pair<ScheduleRow, ScheduleRow>?>(null)
    val conflict: StateFlow<Pair<ScheduleRow, ScheduleRow>?> = _conflict.asStateFlow()
    private val _conflictProblem = MutableStateFlow(false)
    val conflictProblem: StateFlow<Boolean> = _conflictProblem.asStateFlow()
    fun dismissConflict() { _conflict.value = null; _conflictProblem.value = false }
    fun openConflict(id: String) {
        guardedScope.launch {
            val partner = missions.conflictPartner(id) ?: return@launch
            val rows = missions.observeSchedule().first().upcoming
            val a = rows.firstOrNull { it.occurrenceId == id } ?: return@launch
            val b = rows.firstOrNull { it.occurrenceId == partner } ?: return@launch
            _conflict.value = a to b
        }
    }
    fun resolveConflict(strategy: com.command.data.ConflictStrategy) {
        val pair = _conflict.value ?: return
        guardedScope.launch {
            val changed = missions.resolveConflict(strategy, pair.first.occurrenceId, pair.second.occurrenceId)
            _conflict.value = null
            _conflictProblem.value = !changed
        }
    }

    /** Deletes the specified activity / mission and cancels remaining scheduled alarms. */
    fun deleteActivity(missionId: String) {
        guardedScope.launch {
            missions.delete(missionId)
        }
    }

    private companion object {
        const val REFRESH_MS = 60_000L
    }
}

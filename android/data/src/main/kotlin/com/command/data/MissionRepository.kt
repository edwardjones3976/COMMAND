package com.command.data

import androidx.room.withTransaction
import com.command.data.db.CommandDb
import com.command.data.db.ConflictRow
import com.command.data.db.HistoryFactRow
import com.command.data.db.MissionRow
import com.command.data.db.OccurrenceRow
import com.command.data.db.ScheduleRow
import com.command.domain.alarm.AlarmKind
import com.command.domain.alarm.AlarmRequest
import com.command.domain.alarm.AlarmScheduler
import com.command.domain.alarm.PauseEffects
import com.command.domain.calendar.ConflictDetector
import com.command.domain.calendar.TimeInterval
import com.command.domain.dials.Flexibility
import com.command.domain.model.EventSource
import com.command.domain.model.MissionSource
import com.command.domain.model.StartKind
import com.command.domain.model.ZoneMode
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.EventPayload
import com.command.domain.occurrence.EventType
import com.command.domain.occurrence.MissReason
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.schedule.Frequency
import com.command.domain.schedule.OccurrenceGenerator
import com.command.domain.schedule.RRule
import com.command.domain.schedule.RRuleParse
import com.command.domain.schedule.RRuleParser
import com.command.domain.schedule.StartRule
import com.command.domain.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** When a mission starts, as the person editing it thinks of it: a date and a time on the phone's clock. */
sealed interface ScheduleDraft {
    data class Once(val at: LocalDateTime) : ScheduleDraft

    /** Starts on [firstDate] at [time] and repeats by [rule] (the supported subset: daily, or weekly on chosen days). */
    data class Repeating(val firstDate: LocalDate, val time: LocalTime, val rule: RRule) : ScheduleDraft
}

data class MissionDraft(
    val id: String? = null,
    val title: String,
    val firstAction: String,
    val flexibility: Flexibility,
    val schedule: ScheduleDraft,
    val category: String = DEFAULT_CATEGORY,
    val starterMinutes: Int = 5,
    val profileId: String? = null,
) {
    companion object {
        const val DEFAULT_CATEGORY = "General"
    }
}

/** The parts of a mission that shape a ring, for a test alarm: what it says and how firm it is. */
data class TestRingSpec(
    val title: String = "",
    val firstAction: String = "",
    val flexibility: Flexibility = Flexibility.FLEXIBLE,
    val starterMinutes: Int = 5,
    val profileId: String? = null,
    /** The category typed so far, so that a test rings with the profile the saved mission would. */
    val category: String = MissionDraft.DEFAULT_CATEGORY,
)

/** What the schedule shows: what is still to come, soonest first, and what happened recently, newest first. */
data class ScheduleSnapshot(val upcoming: List<ScheduleRow>, val recent: List<ScheduleRow>)

/**
 * [READ_ONLY]: the mission is a copy of a calendar event, which only the calendar can change. [CATEGORY_RESERVED]: the category is the word that
 * marks the hidden mission behind a test alarm, whose alarms stay in the history after it is gone and which a pause lets through.
 */
enum class DraftProblem { TITLE_EMPTY, FIRST_ACTION_EMPTY, IN_THE_PAST, NO_DAYS_SELECTED, READ_ONLY, CATEGORY_RESERVED }

sealed interface SaveResult {
    /**
     * The mission is stored; [scheduled] occurrences exist for its coming week (a far-off one-off counts as one). They are armed soonest first
     * across every mission, so with a great many missions the later ones wait for a place (see [MissionRepository.FIRE_ALARM_BUDGET]).
     */
    data class Saved(val missionId: String, val scheduled: Int) : SaveResult
    data class Invalid(val problems: Set<DraftProblem>) : SaveResult
}

/**
 * Creating, editing and deleting missions, and keeping the next week of their occurrences created and the soonest of them armed.
 *
 * Occurrences that have not fired are a plan derived from the mission: an edit keeps the ones whose time did not change,
 * discards the rest and creates what is missing, so changing a title never disturbs an alarm that is already armed.
 * Everything that has rung stays as history. Every state change still goes through [OccurrenceRepository]. A background
 * [reconcile] is what makes the stored plan and the platform's alarms match the missions again after anything has
 * disturbed them.
 *
 * Android takes only so many alarms from one app (about 500), and refuses the rest. So the week of occurrences is always created, but only
 * the soonest [FIRE_ALARM_BUDGET] of all of them, whichever missions they belong to, are armed; the others wait, scheduled and unarmed, and
 * are armed as the ones before them ring. An alarm due tomorrow morning can then never be refused while one six days away holds its place.
 */
@Singleton
class MissionRepository @Inject constructor(
    private val db: CommandDb,
    private val occurrences: OccurrenceRepository,
    private val scheduler: AlarmScheduler,
    private val clock: Clock,
    private val pauseEffects: PauseEffects,
) {
    private val generator = OccurrenceGenerator()
    private val profiles = ProfileResolver(db)
    private val writes = Mutex()

    // --- reads --------------------------------------------------------------------------------------------------

    /**
     * Each list has its own bound, so a long upcoming list can never push the rest off the screen. Both lists come from one read and each row goes into
     * one of them by its state, so an occurrence is never in both: the screen keys its rows by occurrence, and a key it has seen makes it throw.
     */
    fun observeSchedule(): Flow<ScheduleSnapshot> =
        db.occurrences().observeSchedule(UPCOMING_LIMIT, clock.nowMs() - RECENT_MS, RECENT_LIMIT).map { rows ->
            val (upcoming, recent) = rows.partition { it.state in UPCOMING_STATES }
            ScheduleSnapshot(upcoming.sortedBy { it.scheduledAtUtc }, recent.sortedByDescending { it.scheduledAtUtc })
        }

    /**
     * What may have come due in the last [days] local days, today included, newest first, of missions that still exist: what History is made
     * of. What is still to come is left out until it is due. The query is bounded by instants and generous at the start: two zones are at
     * most 26 hours apart, so an occurrence of a mission pinned to a zone ahead of the phone's can be on a day inside the window while its
     * instant is that much before the phone's midnight. Which of these rows belong to which days is decided afterwards, by
     * `HistoryCalculator.isWithin`, for the list and the counts alike.
     *
     * Every row of the window comes back, however many there are, because the counts are made from them: at 500 alarms a day a month is
     * over 15,000 rows, and a cap would drop the oldest days from the counts without a word. The rows are lean for that reason; a screen
     * that lists some of them reads their names with [titlesOf].
     */
    fun observeHistory(days: Int): Flow<List<HistoryFactRow>> {
        require(days >= 1)
        val zone = clock.zone()
        val today = java.time.Instant.ofEpochMilli(clock.nowMs()).atZone(zone).toLocalDate()
        val from = today.minusDays((days - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli() - ZONE_SLACK_MS
        return db.occurrences().observeHistoryFacts(from, clock.nowMs() + 1)
    }

    /**
     * The names of [missionIds], by id. A deleted mission keeps its row and so its name; an id with no row at all is left out. Read in
     * chunks, because SQLite on older phones takes at most 999 bound values in one statement.
     */
    suspend fun titlesOf(missionIds: Collection<String>): Map<String, String> {
        val result = HashMap<String, String>()
        for (chunk in missionIds.distinct().chunked(TITLE_CHUNK)) {
            for (row in db.missions().titles(chunk)) result[row.id] = row.title
        }
        return result
    }

    suspend fun get(id: String): MissionRow? = db.missions().get(id)?.takeIf { it.deletedAt == null }

    /** Whether the person has a mission of their own that is switched on; the hidden mission behind a test alarm is not one. */
    suspend fun hasMissions(): Boolean = db.missions().enabled().any { it.category != TEST_CATEGORY && it.source == MissionSource.MANUAL }

    /** The editor's view of a stored mission, or null if its rule can no longer be read. */
    fun draftOf(mission: MissionRow): MissionDraft? {
        val schedule: ScheduleDraft = when (mission.startKind) {
            StartKind.ONE_OFF -> {
                val at = mission.startAtUtc ?: return null
                ScheduleDraft.Once(java.time.Instant.ofEpochMilli(at).atZone(zoneOf(mission)).toLocalDateTime())
            }
            StartKind.RRULE -> {
                val start = startOf(mission) ?: return null
                val rule = ruleOf(mission) ?: return null
                ScheduleDraft.Repeating(start.toLocalDate(), start.toLocalTime(), rule)
            }
        }
        return MissionDraft(
            mission.id, mission.title, mission.firstAction, mission.flexibility, schedule, mission.category,
            mission.starterMinutes, mission.profileId,
        )
    }

    /**
     * The ids of the occurrences that overlap another one still to come. A delay or an answer changes what is coming without any mission
     * being saved, so the overlaps are worked out again whenever what is coming changes, for as long as somebody is watching.
     */
    fun observeConflicted(): Flow<Set<String>> = channelFlow {
        // Never on the collector's dispatcher, which is the main thread on the schedule screen: this holds [writes] across database calls, and
        // a lock held by the main thread's queue is never let go if anything on that thread is waiting for the same lock.
        launch(Dispatchers.Default) {
            // A mission under way counts too (#19), so one that is reported done or blocked takes its overlaps with it.
            db.occurrences().observeFrom(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED) + UNDER_WAY_STATES, clock.nowMs() - UNDER_WAY_LOOKBACK_MS, Int.MAX_VALUE)
                .map { rows -> rows.map { Triple(it.id, it.scheduledAtUtc, it.state in UNDER_WAY_STATES) } }
                .distinctUntilChanged()
                .collect { writes.withLock { refreshConflicts(clock.nowMs()) } }
        }
        db.calendarDao().observeConflicts().collect { rows -> send(rows.flatMap { listOf(it.occA, it.occB) }.toSet()) }
    }

    /** How many of this mission's coming occurrences overlap another one. */
    suspend fun conflictsOf(missionId: String): Int = db.occurrences().conflictedCount(missionId)

    /** When this mission's alarms still to come will ring, on the phone's clock. A calendar series is one mission with one start and many occurrences, so only these say all of its days. */
    suspend fun comingAlarmsOf(missionId: String): List<LocalDateTime> {
        val now = clock.nowMs()
        val zone = clock.zone()
        return db.occurrences().forMissionInStates(missionId, UNFIRED_STATES, fromUtc = now)
            .map { java.time.Instant.ofEpochMilli(it.scheduledAtUtc).atZone(zone).toLocalDateTime() }
    }

    // --- writes -------------------------------------------------------------------------------------------------

    suspend fun save(draft: MissionDraft): SaveResult = writes.withLock {
        val problems = validate(draft)
        if (problems.isNotEmpty()) return@withLock SaveResult.Invalid(problems)

        val zone = clock.zone()
        val now = clock.nowMs()
        val existing = draft.id?.let { db.missions().get(it) }?.takeIf { it.deletedAt == null }
        if (existing != null && existing.source != MissionSource.MANUAL) return@withLock SaveResult.Invalid(setOf(DraftProblem.READ_ONLY))
        val row = rowOf(draft, existing, zone)
        val wanted = instantsOf(row, zone, now)
        // What to leave alone: occurrences at times the new rule still gives, including one that is only just overdue (an
        // alarm the system has not delivered yet must not be lost by renaming its mission).
        // What a pause is holding back is history in waiting: the ten-minute look-back must not let a rename delete it.
        val held = PauseStore.active(db, now)?.let { p ->
            db.occurrences().forMissionInStates(row.id, listOf(OccurrenceState.SCHEDULED), fromUtc = p.sinceUtcMs)
                .filter { it.scheduledAtUtc < now }
                .map { it.scheduledAtUtc }
        }.orEmpty()
        val keep = instantsOf(row, zone, now, lookBackMs = GRACE_MS).toSet() + held
        val removed = db.withTransaction {
            if (existing == null) db.missions().insert(row) else db.missions().update(row)
            if (existing == null) {
                emptyList()
            } else {
                occurrences.removeUnfiredRows(unfiredIds(row.id, keep, now, futureOnly = false, includeDelayed = false), EventSource.USER)
            }
        }
        occurrences.cancelAlarms(removed)
        createAll(row, zone, wanted)
        // Arms what of the new plan is among the soonest, and takes down whatever later alarm it pushed out of the window.
        armWithinBudget(now, PauseStore.active(db, now), row.id)
        refreshConflicts(now)
        SaveResult.Saved(row.id, wanted.size)
    }

    /** Hides the mission and discards its coming occurrences. What already rang stays in history. */
    suspend fun delete(missionId: String) = writes.withLock {
        val now = clock.nowMs()
        // Hiding the mission and removing everything that has not rung commit together, so no alarm can outlive its mission.
        val removed = db.withTransaction {
            db.missions().softDelete(missionId, now)
            occurrences.removeUnfiredRows(unfiredIds(missionId, emptySet(), now, futureOnly = false, includeDelayed = true), EventSource.USER)
        }
        occurrences.cancelAlarms(removed)
        // The places its alarms held go to what was waiting for one.
        armWithinBudget(now, PauseStore.active(db, now), null)
        refreshConflicts(now)
    }

    suspend fun effectiveProfile(missionId: String) = db.missions().get(missionId)?.let { profiles.resolve(it) }

    /** The occurrence [id] overlaps, preferring one still to come: a mission already under way can be named but not merged or moved. */
    suspend fun conflictPartner(id: String): String? {
        val partners = db.calendarDao().conflicts().filter { it.occA == id || it.occB == id }.map { if (it.occA == id) it.occB else it.occA }
        return partners.firstOrNull { db.occurrences().get(it)?.state in listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED) } ?: partners.firstOrNull()
    }

    /** Explicit series-scope merge; state and mission edits commit before any alarm cancellation. */
    suspend fun resolveConflict(strategy: ConflictStrategy, primaryId: String, secondaryId: String): Boolean = writes.withLock {
        if (primaryId == secondaryId) return@withLock false
        val now = clock.nowMs()
        var removed: List<com.command.data.db.OccurrenceRow> = emptyList()
        var moved: String? = null
        val changed = occurrences.inTransaction(EventSource.USER) { tx ->
            val a = db.occurrences().get(primaryId) ?: return@inTransaction false
            val b = db.occurrences().get(secondaryId) ?: return@inTransaction false
            val ma = db.missions().get(a.missionId) ?: return@inTransaction false
            val mb = db.missions().get(b.missionId) ?: return@inTransaction false
            if (ma.id == mb.id || ma.deletedAt != null || mb.deletedAt != null || ma.source != MissionSource.MANUAL || mb.source != MissionSource.MANUAL) return@inTransaction false
            if (a.state !in listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED) || b.state !in listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED)) return@inTransaction false
            if (db.calendarDao().conflicts().none { (it.occA == primaryId && it.occB == secondaryId) || (it.occA == secondaryId && it.occB == primaryId) }) return@inTransaction false
            when (strategy) {
                ConflictStrategy.COINCIDE -> db.settings().put(com.command.data.db.SettingRow(acceptedOverlapKey(a, b), "true"))
                ConflictStrategy.BLEND, ConflictStrategy.MERGE -> {
                    val title = if (strategy == ConflictStrategy.BLEND) "${ma.title} & ${mb.title}" else "${ma.title}/${mb.title}"
                    val action = if (strategy == ConflictStrategy.BLEND) "${ma.firstAction}; ${mb.firstAction}" else ma.firstAction
                    db.missions().update(ma.copy(title = title, firstAction = action, syncRev = ma.syncRev + 1, syncDirty = true))
                    db.missions().softDelete(mb.id, now)
                    removed = occurrences.removeUnfiredRows(unfiredIds(mb.id, emptySet(), now, futureOnly = false, includeDelayed = true), EventSource.USER)
                }
                ConflictStrategy.BREAK, ConflictStrategy.MOVE -> {
                    // Per-occurrence exceptions for a recurring mission need a schema-supported editor, never a silently reverted move.
                    if (mb.startKind != StartKind.ONE_OFF) return@inTransaction false
                    val duration = ma.durationMin * 60_000L
                    if (duration <= 0) return@inTransaction false
                    if (strategy == ConflictStrategy.BREAK && (ma.startKind != StartKind.ONE_OFF || ma.durationMin < 2)) return@inTransaction false
                    val at = a.scheduledAtUtc + if (strategy == ConflictStrategy.BREAK) (ma.durationMin / 2) * 60_000L else duration
                    if (at <= now || !tx.reschedule(b.id, at, b.zoneId)) return@inTransaction false
                    if (strategy == ConflictStrategy.BREAK) {
                        db.missions().update(ma.copy(durationMin = ma.durationMin / 2, syncRev = ma.syncRev + 1, syncDirty = true))
                    }
                    db.missions().update(mb.copy(startAtUtc = at,
                        durationMin = if (strategy == ConflictStrategy.BREAK) ma.durationMin - ma.durationMin / 2 else mb.durationMin,
                        syncRev = mb.syncRev + 1, syncDirty = true))
                    moved = b.id
                }
            }
            true
        }
        if (changed) {
            occurrences.cancelAlarms(removed)
            moved?.let { occurrences.rearm(it) }
            // A merge frees places and a move can carry an alarm out of the window or into it: the soonest are armed again.
            armWithinBudget(now, PauseStore.active(db, now), null)
            refreshConflicts(now)
        }
        changed
    }

    /** Coaching may change manual mission wording, never a calendar-owned event or empty action. */
    suspend fun updateTacticalParameters(missionId: String, flexibility: Flexibility, firstAction: String,
        intensity: Int? = null, handshake: com.command.domain.dials.HandshakeMode? = null) = writes.withLock {
        db.withTransaction {
            val mission = db.missions().get(missionId) ?: return@withTransaction
            if (mission.deletedAt != null || mission.source != MissionSource.MANUAL || firstAction.isBlank()) return@withTransaction
            var profileId = mission.profileId
            if (intensity != null || handshake != null) {
                val original = profiles.resolve(mission) ?: return@withTransaction
                val id = "studio_mission_${mission.id}"
                val chain = handshake?.takeIf { it.built }?.let { mode ->
                    ChainJson.encode(com.command.domain.dials.ChainSpec(com.command.domain.dials.ChainOp.SEQUENCE,
                        listOf(com.command.domain.dials.StepSpec(mode, 3, 30, if (mode == com.command.domain.dials.HandshakeMode.HOLD) 5 else 0))))
                } ?: original.handshakeChainJson
                db.profiles().upsert(original.copy(id = id, name = mission.title, origin = com.command.domain.dials.PresetOrigin.CUSTOM,
                    alertIntensity = intensity?.coerceIn(1, 5) ?: original.alertIntensity, handshakeChainJson = chain, isBuiltin = false))
                profileId = id
            }
            db.missions().update(mission.copy(flexibility = flexibility, firstAction = firstAction.trim(), profileId = profileId,
                syncRev = mission.syncRev + 1, syncDirty = true))
        }
    }

    /**
     * A real alarm a few seconds from now, through the whole path (alarm, service, lock screen, handshake), so a person
     * can hear and see what a ring will be like with this mission's title, first action and firmness. It belongs to one
     * hidden mission that never shows on the schedule. Returns the occurrence it armed.
     */
    suspend fun testRing(spec: TestRingSpec = TestRingSpec()): String = writes.withLock {
        val now = clock.nowMs()
        val at = now + TEST_DELAY_MS
        // The hidden mission carries what the test says, so only one test ring may be outstanding: a second replaces the first.
        val outstanding = unfiredIds(TEST_MISSION_ID, emptySet(), now, futureOnly = false, includeDelayed = true)
        if (outstanding.isNotEmpty()) occurrences.discardUnfired(outstanding, EventSource.USER)
        val profileId = profiles.resolveTyped(spec.title, categoryOf(spec.category), spec.profileId)
        val row = MissionRow(
            id = TEST_MISSION_ID,
            title = spec.title.trim().ifEmpty { DEFAULT_TEST_TITLE },
            firstAction = spec.firstAction.trim().ifEmpty { DEFAULT_TEST_ACTION },
            category = TEST_CATEGORY, priority = 2, flexibility = spec.flexibility,
            rigidWeekdays = null, source = MissionSource.MANUAL, startKind = StartKind.ONE_OFF, startAtUtc = at, dtstartLocal = null,
            rrule = null, zoneMode = ZoneMode.DEVICE, zoneId = null, durationMin = 5,
            starterMinutes = spec.starterMinutes.coerceIn(1, MAX_STARTER_MINUTES),
            profileId = profileId, lockPolicy = null, launcherPackage = null, firstActionVariantsJson = "[]",
            enabled = false, deletedAt = now, syncRev = 0, syncDirty = false,
        )
        db.withTransaction { if (db.missions().get(TEST_MISSION_ID) == null) db.missions().insert(row) else db.missions().update(row) }
        val occurrence = occurrences.createOccurrence(TEST_MISSION_ID, at, clock.zone().id).occurrence
        occurrences.logEvent(EventType.TEST_RING, occurrence, EventSource.USER, EventPayload.EMPTY)
        // Armed at once, outside the budget: it is seconds away, and the headroom under the platform's limit is kept for it.
        occurrences.apply(occurrence.id, OccurrenceCommand.Arm(armModeNow()), EventSource.USER)
        occurrence.id
    }

    /**
     * Makes the stored plan and the platform's alarms match the missions again. Run when the app opens, after a reboot, an
     * update, a clock or zone change or a change of the exact-alarm permission, and every few hours as a backstop:
     *  - each enabled manual mission gets exactly its next week of occurrences (an occurrence at a time the rule no longer
     *    gives, because the zone or the clock changed, is discarded; a missing one is created);
     *  - of everything still to come, of every mission, the soonest [FIRE_ALARM_BUDGET] are armed and the rest wait unarmed: an armed one
     *    that something sooner has pushed out is taken down, and one that waited and has come near enough is armed. A ring queues a run, so
     *    the window moves on by one with each alarm that rings;
     *  - every armed occurrence in the window is asked after, because a reboot or a force-stop silently drops platform alarms: one that
     *    is gone is logged as lost and put back;
     *  - an alarm that came due more than ten minutes ago while the phone was off is recorded as missed (and says so)
     *    instead of ringing hours late; one that is only just due, armed or not, rings now.
     * Idempotent and cheap. Runs that the person did not start leave a line in the audit log even when they found nothing.
     */
    suspend fun reconcile(trigger: ReconcileTrigger): ReconcileReport = writes.withLock { reconcileLocked(trigger) }

    private suspend fun reconcileLocked(trigger: ReconcileTrigger): ReconcileReport {
        val now = clock.nowMs()
        val zone = clock.zone()
        // A pause that has run out is closed first, so that what it held back is settled before anything is armed again.
        var pause = PauseStore.read(db)
        var swallowed = 0
        if (pause != null && pause.isOver(now)) {
            swallowed = endPause(pause, now, PauseEnd.EXPIRED)
            pause = null
        }
        // A reboot clears the notice in the shade while the pause goes on: it is posted again with the run after the reboot.
        if (pause != null && (trigger == ReconcileTrigger.BOOT || trigger == ReconcileTrigger.PACKAGE_REPLACED)) pauseEffects.started(pause.untilUtcMs)
        // Created only: which of them are armed is decided below, soonest first across every mission, not mission by mission.
        val createdIds = HashSet<String>()
        var discarded = 0
        var repaired = 0
        var paused = 0
        for (mission in db.missions().enabled().filter { it.source == MissionSource.MANUAL }) {
            val z = zoneOf(mission, zone)
            val wanted = instantsOf(mission, z, now)
            discarded += discardFuture(mission.id, keep = wanted.toSet(), now, EventSource.SYSTEM)
            createdIds += createAll(mission, z, wanted)
        }
        var rearmed = 0
        var lost = 0
        var missed = 0
        var precisionChanged = 0
        var refused = 0
        var deferred = 0
        var rolled = 0
        val live = ArrayList<OccurrenceRow>()
        for (occ in db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED))) {
            if (isHeld(occ, pause)) {
                // The pause holds it back: nothing arms it and nothing misses it; the end of the pause settles it.
                if (occ.state == OccurrenceState.ARMED && occurrences.apply(occ.id, OccurrenceCommand.Disarm, EventSource.SYSTEM) is ApplyResult.Applied) paused++
                continue
            }
            // Only what is already past is ever missed: one that waits unarmed for a place in the window is never missed while it is still to come.
            if (occ.scheduledAtUtc < now - GRACE_MS) {
                val result = occurrences.apply(occ.id, OccurrenceCommand.Miss(MissReason.DOWNTIME, lateMs = now - occ.scheduledAtUtc), EventSource.SYSTEM)
                if (result is ApplyResult.Applied) missed++
            } else {
                live += occ
            }
        }
        val budget = budgetOf(live, now)
        // What has lost its place to something sooner goes first, so that the places it frees are there for what is armed next.
        for (occ in budget.beyond) {
            if (occ.state == OccurrenceState.ARMED && occurrences.apply(occ.id, OccurrenceCommand.Defer, EventSource.SYSTEM) is ApplyResult.Applied) deferred++
        }
        for (occ in budget.within) {
            if (occ.state == OccurrenceState.ARMED) {
                // One the platform refused was never there to lose.
                if (occ.armMode != ArmMode.REFUSED && !scheduler.isArmed(AlarmRequest(occ.id, occ.requestCode, AlarmKind.FIRE, occ.scheduledAtUtc))) {
                    lost++
                    occurrences.logEvent(EventType.ALARM_LOST, occ, EventSource.SYSTEM, EventPayload.of("trigger" to trigger))
                }
                // Always put it back, found or not: arming the same alarm again replaces it, so this can only help.
                val mode = occurrences.rearm(occ.id)
                if (mode == ArmMode.REFUSED) {
                    refused++
                } else if (mode != null) {
                    rearmed++
                    if (mode != occ.armMode) precisionChanged++
                }
            } else {
                // Created in this run; or waiting for a place and now near enough; or stored and never armed because the app stopped in between,
                // which is a repair. Only just due, it rings at once. While some still wait, one never armed cannot be told from one that waited,
                // and it is counted as rolled in.
                val mode = armStored(occ.id, EventSource.SYSTEM)
                when {
                    mode == ArmMode.REFUSED -> refused++
                    mode == null || occ.id in createdIds -> Unit
                    budget.beyond.isNotEmpty() -> rolled++
                    else -> repaired++
                }
            }
        }
        for (occ in occurrences.followingUp()) {
            if (occurrences.rearmCheckIn(occ.id) == ArmMode.REFUSED) refused++
        }
        refreshConflicts(now)
        val created = createdIds.size
        val waiting = budget.beyond.size
        val report = ReconcileReport(
            created, discarded, rearmed, lost, missed, precisionChanged, repaired, paused, swallowed, refused, deferred, rolled, waiting,
        )
        if (trigger.alwaysLogged || report.changedAnything) {
            occurrences.logEvent(
                EventType.BOOT_RECONCILE, null, EventSource.SYSTEM,
                EventPayload.of(
                    "trigger" to trigger, "created" to created, "discarded" to discarded,
                    "rearmed" to rearmed, "lost" to lost, "missed" to missed, "precision_changed" to precisionChanged, "repaired" to repaired,
                    "paused" to paused, "swallowed" to swallowed, "refused" to refused,
                    "deferred" to deferred, "rolled" to rolled, "waiting" to waiting,
                ),
            )
        }
        return report
    }

    /**
     * Works the overlaps of what is still to come out again. A mission already under way (rung and taken up, and not yet past its end) counts
     * against what is still to come (#19), but two that are both under way are not reported: nothing is left to change about them. The
     * table is only written when they changed, so a quiet run wakes nobody.
     *
     * A full week can hold tens of thousands of overlaps (500 missions in waking hours make about 52,000), and this runs under [writes], so
     * every step is kept to one pass: the occurrences are looked up by id in a map, and the overlaps the person accepted are read in a single
     * query and looked up in a set, rather than a scan of the list and two settings reads for every overlap.
     */
    private suspend fun refreshConflicts(now: Long) {
        val coming = db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED))
            .filter { it.scheduledAtUtc >= now && it.missionId != TEST_MISSION_ID }
        val started = db.occurrences().inStatesBetween(UNDER_WAY_STATES, now - UNDER_WAY_LOOKBACK_MS, now)
            .filter { it.missionId != TEST_MISSION_ID }
        val minutes = HashMap<String, Int>()
        for (occ in coming + started) if (occ.missionId !in minutes) minutes[occ.missionId] = db.missions().get(occ.missionId)?.durationMin ?: 0
        fun endOf(occ: com.command.data.db.OccurrenceRow) = occ.scheduledAtUtc + minutes.getValue(occ.missionId) * 60_000L
        val considered = coming + started.filter { endOf(it) > now }
        val comingIds = coming.mapTo(HashSet()) { it.id }
        // Coming and under way are different states, so no id is in both lists.
        val byId = considered.associateBy { it.id }
        val accepted = db.settings().acceptedOverlapKeys().toHashSet()
        val found = ConflictDetector.detect(considered.map { TimeInterval(it.id, it.scheduledAtUtc, endOf(it)) })
            .filter { it.a in comingIds || it.b in comingIds }
            .map { ConflictRow(it.a, it.b, it.kind) }
            .filter { conflict ->
                val a = byId.getValue(conflict.occA)
                val b = byId.getValue(conflict.occB)
                // Accepted either way round: the pair is stored in the order it was resolved in, which need not be the detector's.
                acceptedOverlapKey(a, b) !in accepted && acceptedOverlapKey(b, a) !in accepted
            }
        val dao = db.calendarDao()
        if (found.toSet() == dao.conflicts().toSet()) return
        db.withTransaction {
            dao.clearConflicts()
            dao.insertConflicts(found)
        }
    }

    /**
     * The settings key that says the person accepted [a] and [b] overlapping (coincide). Both times are in it, so moving either occurrence
     * brings the overlap back. [com.command.data.db.SettingDao.acceptedOverlapKeys] and the pruner's
     * [com.command.data.db.MaintenanceDao.deleteSettingsOf] depend on this shape.
     */
    private fun acceptedOverlapKey(a: com.command.data.db.OccurrenceRow, b: com.command.data.db.OccurrenceRow) =
        "accepted_overlap:${a.id}:${b.id}:${a.scheduledAtUtc}:${b.scheduledAtUtc}"

    // --- global pause -------------------------------------------------------------------------------------------

    /** The pause that is stored: in force, or run out and not yet closed by a reconcile. Null when there is none. */
    fun observePause(): Flow<Pause?> = PauseStore.observe(db)

    /**
     * Pauses COMMAND for [forMs]: nothing that is due before the end rings. The alarms already armed for that time are taken down (their
     * occurrences go back to scheduled), occurrences created meanwhile are left unarmed, and a reconcile is queued for the end. A ring that
     * is going and a question the person is being asked are not touched. Pausing while paused moves the end and keeps the start, so what
     * the pause already held back stays blamed on it.
     */
    suspend fun pause(forMs: Long): Pause = writes.withLock {
        require(forMs in MIN_PAUSE_MS..MAX_PAUSE_MS) { "a pause lasts between a minute and $MAX_PAUSE_HOURS hours" }
        val now = clock.nowMs()
        val stored = PauseStore.read(db)
        // A pause that ran out and was never closed is closed first, so that what it held back is settled before a new one begins.
        if (stored != null && stored.isOver(now)) endPause(stored, now, PauseEnd.EXPIRED)
        val pause = Pause(sinceUtcMs = stored?.takeUnless { it.isOver(now) }?.sinceUtcMs ?: now, untilUtcMs = now + forMs)
        PauseStore.write(db, pause)
        pauseEffects.started(pause.untilUtcMs)
        // The reconcile under the new pause takes down what it holds back, and arms again what a shorter pause than the one before released.
        val report = reconcileLocked(ReconcileTrigger.PAUSE_STARTED)
        occurrences.logEvent(
            EventType.PAUSED, null, EventSource.USER,
            EventPayload.of("since" to pause.sinceUtcMs, "until" to pause.untilUtcMs, "disarmed" to report.paused),
        )
        pause
    }

    /**
     * Ends the pause now. What came due while it lasted is recorded as missed because of it, and everything still to come is armed again.
     * Nothing happens when there is no pause.
     */
    suspend fun resume(): ReconcileReport = writes.withLock {
        val pause = PauseStore.read(db) ?: return@withLock ReconcileReport()
        endPause(pause, clock.nowMs(), PauseEnd.RESUMED)
        reconcileLocked(ReconcileTrigger.RESUMED)
    }

    private enum class PauseEnd { EXPIRED, RESUMED }

    /**
     * Closes [pause]: what came due inside it and was held back (it is still scheduled, never armed) is recorded as missed because of it,
     * the pause is forgotten and the platform is told. What is still to come is armed by the reconcile that follows. Returns how many it
     * recorded.
     */
    private suspend fun endPause(pause: Pause, now: Long, how: PauseEnd): Int {
        // Up to the end of the pause, or up to now when the person ended it early.
        val boundary = minOf(pause.untilUtcMs, now)
        var swallowed = 0
        for (occ in db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED))) {
            if (occ.missionId == TEST_MISSION_ID || occ.scheduledAtUtc < pause.sinceUtcMs || occ.scheduledAtUtc >= boundary) continue
            // One the pause never got to take down (the app stopped in between) is taken down first, to be settled as what it was.
            if (occ.state == OccurrenceState.ARMED && occurrences.apply(occ.id, OccurrenceCommand.Disarm, EventSource.SYSTEM) !is ApplyResult.Applied) continue
            if (occurrences.apply(occ.id, OccurrenceCommand.Miss(MissReason.PAUSED), EventSource.SYSTEM) is ApplyResult.Applied) swallowed++
        }
        PauseStore.clear(db)
        occurrences.logEvent(EventType.UNPAUSED, null, EventSource.SYSTEM, EventPayload.of("how" to how, "swallowed" to swallowed))
        if (how == PauseEnd.RESUMED) pauseEffects.resumed() else pauseEffects.expired()
        return swallowed
    }

    // --- helpers ------------------------------------------------------------------------------------------------

    /** The category as it is stored: what was typed, trimmed, or the default when that leaves nothing. */
    private fun categoryOf(typed: String) = typed.trim().ifEmpty { MissionDraft.DEFAULT_CATEGORY }

    private fun validate(d: MissionDraft): Set<DraftProblem> {
        val out = LinkedHashSet<DraftProblem>()
        if (d.title.isBlank()) out += DraftProblem.TITLE_EMPTY
        if (d.firstAction.isBlank()) out += DraftProblem.FIRST_ACTION_EMPTY
        if (d.category.trim() == TEST_CATEGORY) out += DraftProblem.CATEGORY_RESERVED
        when (val s = d.schedule) {
            is ScheduleDraft.Once ->
                if (s.at.atZone(clock.zone()).toInstant().toEpochMilli() < clock.nowMs() + MIN_LEAD_MS) out += DraftProblem.IN_THE_PAST
            is ScheduleDraft.Repeating ->
                if (s.rule.frequency == Frequency.WEEKLY && s.rule.byDay.isEmpty()) out += DraftProblem.NO_DAYS_SELECTED
        }
        return out
    }

    private fun rowOf(d: MissionDraft, existing: MissionRow?, zone: ZoneId): MissionRow {
        var startAt: Long? = null
        var dtstart: String? = null
        var rrule: String? = null
        val kind: StartKind
        when (val s = d.schedule) {
            is ScheduleDraft.Once -> {
                kind = StartKind.ONE_OFF
                startAt = s.at.atZone(zone).toInstant().toEpochMilli()
            }
            is ScheduleDraft.Repeating -> {
                kind = StartKind.RRULE
                dtstart = LocalDateTime.of(s.firstDate, s.time).toString()
                rrule = RRuleParser.format(s.rule)
            }
        }
        return MissionRow(
            id = existing?.id ?: UUID.randomUUID().toString(), title = d.title.trim(), firstAction = d.firstAction.trim(),
            category = categoryOf(d.category), priority = existing?.priority ?: 2, flexibility = d.flexibility, rigidWeekdays = existing?.rigidWeekdays,
            source = MissionSource.MANUAL, startKind = kind, startAtUtc = startAt, dtstartLocal = dtstart, rrule = rrule,
            zoneMode = ZoneMode.DEVICE, zoneId = null, durationMin = existing?.durationMin ?: 30,
            starterMinutes = d.starterMinutes.coerceIn(1, MAX_STARTER_MINUTES), profileId = d.profileId,
            lockPolicy = existing?.lockPolicy, launcherPackage = existing?.launcherPackage,
            firstActionVariantsJson = existing?.firstActionVariantsJson ?: "[]", enabled = true, deletedAt = null,
            syncRev = (existing?.syncRev ?: 0) + 1, syncDirty = true,
        )
    }

    private fun zoneOf(m: MissionRow, fallback: ZoneId = clock.zone()): ZoneId = when (m.zoneMode) {
        ZoneMode.DEVICE -> fallback
        ZoneMode.FIXED -> try { ZoneId.of(m.zoneId) } catch (e: DateTimeException) { fallback }
    }

    private fun startOf(m: MissionRow): LocalDateTime? = m.dtstartLocal?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    private fun ruleOf(m: MissionRow): RRule? = m.rrule?.let { (RRuleParser.parse(it) as? RRuleParse.Ok)?.rule }

    /**
     * The instants a mission starts at from [now] (or from [lookBackMs] before it): a one-off however far away, a week of a
     * repeating one, and, when that week is empty, the next occurrence however far away, so that a mission that starts next
     * month still has a row on the schedule to open, edit or delete.
     */
    private fun instantsOf(m: MissionRow, zone: ZoneId, now: Long, lookBackMs: Long = 0): List<Long> = when (m.startKind) {
        StartKind.ONE_OFF -> listOfNotNull(m.startAtUtc?.takeIf { it > now - lookBackMs })
        StartKind.RRULE -> {
            // A rule that cannot be read yields nothing rather than a guess.
            val start = startOf(m)
            val rule = ruleOf(m)
            if (start == null || rule == null) {
                emptyList()
            } else {
                val recurring = StartRule.Recurring(start, rule)
                generator.generate(recurring, zone, now - lookBackMs, now + HORIZON_MS)
                    .ifEmpty { generator.generate(recurring, zone, now + HORIZON_MS, now + FAR_MS, limit = 1) }
            }
        }
    }

    /** Arms a row that is waiting for it, and answers how the platform took it; null when the row was no longer waiting. */
    private suspend fun armStored(occurrenceId: String, source: EventSource): ArmMode? =
        if (occurrences.apply(occurrenceId, OccurrenceCommand.Arm(armModeNow()), source) is ApplyResult.Applied) occurrences.get(occurrenceId)?.armMode else null

    /**
     * Creates the occurrences at [instants] that do not exist yet, unarmed, and answers the ids of the new ones. Which of them are armed is
     * decided across every mission at once ([budgetOf]), never mission by mission.
     */
    private suspend fun createAll(m: MissionRow, zone: ZoneId, instants: List<Long>): List<String> =
        instants.mapNotNull { at -> occurrences.createOccurrence(m.id, at, zone.id).takeIf { it.isNew }?.occurrence?.id }

    /** Whether a pause holds this occurrence back. A test alarm is the one thing a pause lets through. */
    private fun isHeld(occ: OccurrenceRow, pause: Pause?): Boolean =
        pause != null && occ.scheduledAtUtc < pause.untilUtcMs && occ.missionId != TEST_MISSION_ID

    /** Which occurrences still to come have a place among the armed alarms ([within]), soonest first, and which wait for one ([beyond]). */
    private class Budget(val within: List<OccurrenceRow>, val beyond: List<OccurrenceRow>)

    /**
     * Shares the [FIRE_ALARM_BUDGET] places out to [rows] by time, soonest first, across every mission (ties by request code, so the answer
     * never depends on the order the rows were read in). A test ring, a delayed alarm the person asked for, and anything due within
     * [ALWAYS_ARM_MS] always have a place, even past the budget: they are few, and the headroom under the platform's limit is kept for them.
     */
    private fun budgetOf(rows: List<OccurrenceRow>, now: Long): Budget {
        val within = ArrayList<OccurrenceRow>()
        val beyond = ArrayList<OccurrenceRow>()
        for (occ in rows.sortedWith(compareBy<OccurrenceRow> { it.scheduledAtUtc }.thenBy { it.requestCode })) {
            val always = occ.missionId == TEST_MISSION_ID || occ.parentOccurrenceId != null || occ.scheduledAtUtc < now + ALWAYS_ARM_MS
            if (always || within.size < FIRE_ALARM_BUDGET) within += occ else beyond += occ
        }
        return Budget(within, beyond)
    }

    /**
     * The window outside a reconcile: arms what waits and now has a place, and takes down an armed alarm that something sooner has pushed out.
     * Alarms already where they should be are not touched, so an edit makes only the platform calls that it changes; what is overdue, lost or
     * refused is left to the next reconcile. What [ownMissionId] arms is the person's doing; the rest is the system's.
     */
    private suspend fun armWithinBudget(now: Long, pause: Pause?, ownMissionId: String?) {
        val coming = db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED))
            .filter { it.scheduledAtUtc >= now && !isHeld(it, pause) }
        val budget = budgetOf(coming, now)
        for (occ in budget.beyond) {
            if (occ.state == OccurrenceState.ARMED) occurrences.apply(occ.id, OccurrenceCommand.Defer, EventSource.SYSTEM)
        }
        for (occ in budget.within) {
            if (occ.state == OccurrenceState.SCHEDULED) armStored(occ.id, if (occ.missionId == ownMissionId) EventSource.USER else EventSource.SYSTEM)
        }
    }

    /**
     * The ids of the mission's occurrences that have not started to ring, except those at the [keep] instants. A delayed
     * child is something the person asked for by delaying: an edit leaves it, a deletion removes it ([includeDelayed]).
     * An alarm the system delivers late can still be armed after its time, so a change that makes it obsolete passes
     * `futureOnly = false`; the periodic refresh passes true and leaves an overdue one to the grace rule.
     */
    private suspend fun unfiredIds(missionId: String, keep: Set<Long>, now: Long, futureOnly: Boolean, includeDelayed: Boolean): List<String> =
        // The state and the time are filtered in SQL: the reconcile runs this for every mission, and a mission's year of history is
        // nothing it could discard. Only the few rows still waiting to ring come back.
        db.occurrences().forMissionInStates(missionId, UNFIRED_STATES, fromUtc = if (futureOnly) now else Long.MIN_VALUE).filter {
            it.scheduledAtUtc !in keep && (includeDelayed || it.parentOccurrenceId == null)
        }.map { it.id }

    /** Discards the mission's coming unfired occurrences except those at the [keep] instants. */
    private suspend fun discardFuture(missionId: String, keep: Set<Long>, now: Long, source: EventSource): Int {
        val doomed = unfiredIds(missionId, keep, now, futureOnly = true, includeDelayed = false)
        return if (doomed.isNotEmpty()) occurrences.discardUnfired(doomed, source) else 0
    }

    private fun armModeNow(): ArmMode = if (scheduler.canScheduleExact()) ArmMode.EXACT else ArmMode.INEXACT

    companion object {
        const val TEST_MISSION_ID = "builtin_test_mission"
        /** An occurrence in one of these states, rung before now and not yet past its end, is under way and still takes up its time (#19). */
        val UNDER_WAY_STATES = listOf(
            OccurrenceState.FIRING, OccurrenceState.ACKNOWLEDGED, OccurrenceState.GUIDED_START,
            OccurrenceState.STARTED_SELF_REPORTED, OccurrenceState.WORKING_SELF_REPORTED,
        )
        /** How far back to look for one under way: the longest mission the importer keeps is a day. */
        const val UNDER_WAY_LOOKBACK_MS = 24 * 60 * 60_000L
        const val TEST_CATEGORY = "TEST"
        const val DEFAULT_STARTER_MINUTES = 5

        /** A pause lasts at least a minute and at most a day: a longer one is a mission that should be deleted. */
        const val MIN_PAUSE_MS = 60_000L
        const val MAX_PAUSE_HOURS = 24
        const val MAX_PAUSE_MS = MAX_PAUSE_HOURS * 3_600_000L

        const val MAX_STARTER_MINUTES = 60

        /**
         * How many alarms still to come are armed at once, soonest first across every mission; the rest wait unarmed and are armed as these
         * ring. Android refuses an app's alarms past about 500 (an IllegalStateException; see `AndroidAlarmScheduler`), and a refused alarm is
         * a missed one. 300 leaves 200 places for what must never be refused: the ring-end and follow-up alarms of every occurrence that is
         * ringing or under way, a test ring, a delayed alarm the person asked for and anything due within [ALWAYS_ARM_MS] (all armed even past
         * the budget), and the alarms a calendar sync moves before the reconcile it queues puts the window right. Normal use (five missions,
         * 35 alarms a week) never comes near it, so everything in the week is armed; at 500 daily missions it reaches about fourteen hours ahead,
         * and a ring and the reconcile it queues move it on.
         */
        const val FIRE_ALARM_BUDGET = 300

        /** Anything due within this long is armed whatever the budget says: there may be no other run before it is due. */
        const val ALWAYS_ARM_MS = 60 * 60_000L
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val HORIZON_MS = 7 * DAY_MS
        private const val FAR_MS = 400 * DAY_MS
        private const val RECENT_MS = DAY_MS
        private const val GRACE_MS = 10 * 60 * 1000L
        private const val MIN_LEAD_MS = 5_000L
        private const val TEST_DELAY_MS = 5_000L
        private const val UPCOMING_LIMIT = 200

        /** An occurrence in one of these has not started to ring: it can still be discarded, and its alarm is still to come. */
        private val UNFIRED_STATES = listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED)

        /** What the DAO's `observeSchedule` reads as still to come; anything else it returned is what has happened. */
        private val UPCOMING_STATES = setOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED, OccurrenceState.FIRING)

        /** How many mission ids [titlesOf] binds in one statement: well under SQLite's oldest limit of 999. */
        private const val TITLE_CHUNK = 500

        /** The most two zones can differ (UTC-12 and UTC+14). */
        private const val ZONE_SLACK_MS = 26 * 60 * 60 * 1000L
        private const val RECENT_LIMIT = 50
        private const val DEFAULT_TEST_TITLE = "Test alarm"
        private const val DEFAULT_TEST_ACTION = "This is a test. Say you are starting."
    }
}

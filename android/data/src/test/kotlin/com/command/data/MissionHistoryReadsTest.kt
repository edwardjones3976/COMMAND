package com.command.data

import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.command.data.db.ConflictRow
import com.command.data.db.OccurrenceRow
import com.command.domain.model.ConflictKind
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.schedule.Frequency
import com.command.domain.schedule.RRule
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

/**
 * The reads that ask after a mission's coming alarms filter in SQL instead of loading the mission's whole stored history (up to a year) and
 * filtering it here. These tests give missions a year of history and check that the reconcile, an edit, a deletion and the editor's two
 * questions (how many overlaps, which alarms are coming) give what they gave when everything was read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MissionHistoryReadsTest {

    private lateinit var f: Fixture
    private lateinit var missions: MissionRepository

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** Request codes for rows written straight into the table, far above the ones the repository hands out. */
    private var nextCode = 1_000_000

    @Before
    fun setUp() {
        f = Fixture(ApplicationProvider.getApplicationContext())
        missions = MissionRepository(f.db, f.repo, f.scheduler, f.clock, f.pauseEffects)
    }

    @After
    fun tearDown() = f.close()

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    private fun daily(timeOfDay: LocalTime) = ScheduleDraft.Repeating(LocalDate.of(2026, 11, 2), timeOfDay, RRule(Frequency.DAILY))

    private fun draft(title: String, schedule: ScheduleDraft, id: String? = null) =
        MissionDraft(id = id, title = title, firstAction = "Open the document", flexibility = com.command.domain.dials.Flexibility.FLEXIBLE, schedule = schedule)

    private suspend fun saved(d: MissionDraft): String = (missions.save(d) as SaveResult.Saved).missionId

    private suspend fun rowsOf(missionId: String) = f.db.occurrences().forMission(missionId)

    private fun row(missionId: String, at: Long, state: OccurrenceState, parent: String? = null) = OccurrenceRow(
        id = UUID.randomUUID().toString(), missionId = missionId, scheduledAtUtc = at, zoneId = "UTC", state = state, stateVersion = 3,
        requestCode = nextCode++, armMode = if (state == OccurrenceState.ARMED) ArmMode.EXACT else ArmMode.NONE, ringMode = null, sessionJson = "{}",
        parentOccurrenceId = parent, skipReason = null, missReason = null,
    )

    private suspend fun insert(row: OccurrenceRow): OccurrenceRow = row.also { f.db.occurrences().insert(it) }

    /** The states a year of history is made of: everything that has rung or was settled without ringing. */
    private val finished = listOf(
        OccurrenceState.COMPLETED_SELF_REPORTED, OccurrenceState.MISSED, OccurrenceState.SKIPPED, OccurrenceState.ACKNOWLEDGED,
        OccurrenceState.BLOCKED, OccurrenceState.DELAYED, OccurrenceState.UNCONFIRMED, OccurrenceState.SAFETY_SILENCED,
    )

    /** A finished occurrence a day apart for [days] days before [firstComing], in one transaction so a big fixture is quick to write. */
    private suspend fun seedHistory(missionId: String, firstComing: Long, days: Int): List<OccurrenceRow> {
        val rows = (1..days).map { k -> row(missionId, firstComing - k * day, finished[k % finished.size]) }
        f.db.withTransaction { for (r in rows) f.db.occurrences().insert(r) }
        return rows.sortedBy { it.scheduledAtUtc }
    }

    /** The rows of [seeded] as they stand now, read through the whole mission; an overdue row that a reconcile settles is not one of them. */
    private suspend fun historyOf(missionId: String, seeded: List<OccurrenceRow>): List<OccurrenceRow> {
        val ids = seeded.mapTo(HashSet()) { it.id }
        return rowsOf(missionId).filter { it.id in ids }
    }

    // --- reconcile, edit and delete with a year behind them -----------------------------------------------------

    @Test
    fun `a reconcile with a year of history behind a daily mission keeps the week and never touches the year`() = run {
        val id = saved(draft("Run", daily(LocalTime.of(10, 0))))
        val week = rowsOf(id)
        assertEquals(7, week.size)
        val history = seedHistory(id, week.first().scheduledAtUtc, days = 365)
        // Never armed and long overdue: a reconcile leaves it to the grace rule (it is not "coming"), so it is not discarded.
        val stale = insert(row(id, f.t0 - 3 * hour, OccurrenceState.SCHEDULED))

        val quiet = missions.reconcile(ReconcileTrigger.OPEN)
        assertEquals(0, quiet.created)
        assertEquals(0, quiet.discarded)
        assertEquals(history, historyOf(id, history))
        assertEquals(week.map { it.id }, rowsOf(id).filter { it.scheduledAtUtc >= f.t0 }.map { it.id })
        assertTrue(rowsOf(id).filter { it.scheduledAtUtc >= f.t0 }.all { it.state == OccurrenceState.ARMED })
        assertNotNull("the overdue one is settled, not discarded", f.db.occurrences().get(stale.id))

        f.clock.zone = ZoneId.of("America/New_York")
        val moved = missions.reconcile(ReconcileTrigger.ZONE_CHANGED)
        assertEquals("the week at the old zone's 10:00 goes", 7, moved.discarded)
        assertEquals("and a week at the new zone's 10:00 comes", 7, moved.created)
        assertEquals(history, historyOf(id, history))
        val coming = rowsOf(id).filter { it.scheduledAtUtc >= f.t0 }
        assertEquals(List(7) { LocalTime.of(10, 0) }, coming.map { Instant.ofEpochMilli(it.scheduledAtUtc).atZone(f.clock.zone).toLocalTime() })
        assertEquals(7, f.scheduler.armed.size)
    }

    @Test
    fun `an edit and a deletion with a year of history remove only what has not rung, as before`() = run {
        val id = saved(draft("Run", daily(LocalTime.of(10, 0))))
        val week = rowsOf(id)
        val history = seedHistory(id, week.first().scheduledAtUtc, days = 365)
        // An edit makes an overdue unarmed one obsolete too (it does not look only ahead), but leaves a delay the person asked for.
        val stale = insert(row(id, f.t0 - 3 * hour, OccurrenceState.SCHEDULED))
        val child = insert(row(id, week.first().scheduledAtUtc + 15 * minute, OccurrenceState.SCHEDULED, parent = week.first().id))

        saved(draft("Run", daily(LocalTime.of(11, 0)), id = id))
        val afterEdit = rowsOf(id)
        assertEquals(history, historyOf(id, history))
        assertEquals(null, f.db.occurrences().get(stale.id))
        // The delay stays where it was. Since the alarm budget (amendment 47) the save also arms what is waiting inside the window, so the
        // child, inserted here unarmed, may come back armed: its time and its parent are what the edit must not touch.
        val kept = f.db.occurrences().get(child.id)!!
        assertEquals(child.scheduledAtUtc, kept.scheduledAtUtc)
        assertEquals(child.parentOccurrenceId, kept.parentOccurrenceId)
        week.forEach { assertEquals("the old week is gone", null, f.db.occurrences().get(it.id)) }
        val coming = afterEdit.filter { it.parentOccurrenceId == null && it.scheduledAtUtc >= f.t0 }
        assertEquals(List(7) { LocalTime.of(11, 0) }, coming.map { Instant.ofEpochMilli(it.scheduledAtUtc).atZone(f.clock.zone).toLocalTime() })
        assertEquals(history.size + 1 + 7, afterEdit.size)

        missions.delete(id)
        assertEquals("a deletion takes the delay too, and leaves exactly the year", history, rowsOf(id))
        assertTrue(f.scheduler.armed.isEmpty())
    }

    // --- the editor's questions ----------------------------------------------------------------------------------

    @Test
    fun `coming alarms and overlap counts are what reading the whole history gave`() = run {
        val id = saved(draft("Run", daily(LocalTime.of(10, 0))))
        val other = saved(draft("Swim", daily(LocalTime.of(18, 0))))
        val week = rowsOf(id)
        // Every state, in the past and still to come, so the filters are put to it.
        val mixed = OccurrenceState.values().flatMapIndexed { i, state ->
            listOf(
                insert(row(id, f.t0 - 2 * hour - i * minute, state)),
                insert(row(id, f.t0 + 30 * minute + i * minute, state)),
            )
        }
        val pastDone = seedHistory(id, week.first().scheduledAtUtc, days = 60).first()
        val comingSkipped = mixed.first { it.state == OccurrenceState.SKIPPED && it.scheduledAtUtc > f.t0 }
        val pastArmed = mixed.first { it.state == OccurrenceState.ARMED && it.scheduledAtUtc < f.t0 }
        val otherOne = rowsOf(other).first()
        // An overlap can name an occurrence that has moved on since it was worked out; the count was never about state, and still is not.
        f.db.calendarDao().insertConflicts(
            listOf(
                ConflictRow(week[0].id, otherOne.id, ConflictKind.OVERLAP),
                ConflictRow(otherOne.id, week[1].id, ConflictKind.NESTED),
                ConflictRow(pastDone.id, comingSkipped.id, ConflictKind.OVERLAP),
                ConflictRow(pastArmed.id, week[0].id, ConflictKind.OVERLAP),
            ),
        )

        // What the two answers were when the whole history was read and filtered here.
        val all = rowsOf(id)
        val conflicted = f.db.calendarDao().conflicts().flatMap { listOf(it.occA, it.occB) }.toSet()
        val expectedConflicts = all.count { it.id in conflicted }
        val now = f.clock.nowMs()
        val expectedComing = all
            .filter { it.scheduledAtUtc >= now && (it.state == OccurrenceState.SCHEDULED || it.state == OccurrenceState.ARMED) }
            .map { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.scheduledAtUtc), f.clock.zone) }

        assertEquals(5, expectedConflicts)
        assertEquals(expectedConflicts, missions.conflictsOf(id))
        assertEquals(1, missions.conflictsOf(other))
        assertEquals(7 + 2, expectedComing.size)
        assertEquals(expectedComing, missions.comingAlarmsOf(id))
    }

    // --- the 100x case --------------------------------------------------------------------------------------------

    @Test
    fun `many missions each with a year of history reconcile to exactly their weeks`() = run {
        // 35 minutes apart, so the 30-minute missions never overlap and the conflict pass stays out of it.
        val ids = (0 until MISSIONS).map { i -> saved(draft("Mission $i", daily(LocalTime.MIDNIGHT.plusMinutes(35L * i)))) }
        val weeks = ids.associateWith { rowsOf(it) }
        weeks.values.forEach { assertEquals(7, it.size) }
        val history = ids.associateWith { seedHistory(it, weeks.getValue(it).first().scheduledAtUtc, days = 365) }
        assertEquals(MISSIONS * (365 + 7), f.db.occurrences().count())

        val quiet = missions.reconcile(ReconcileTrigger.PERIODIC)
        assertEquals(0, quiet.created)
        assertEquals(0, quiet.discarded)
        assertEquals(0, quiet.missed)
        assertEquals(MISSIONS * 7, quiet.rearmed)
        for (id in ids) {
            assertEquals(history.getValue(id), historyOf(id, history.getValue(id)))
            assertEquals(weeks.getValue(id).map { it.id }, rowsOf(id).filter { it.state == OccurrenceState.ARMED }.map { it.id })
            assertEquals(7, missions.comingAlarmsOf(id).size)
            assertEquals(0, missions.conflictsOf(id))
        }

        f.clock.zone = ZoneId.of("America/New_York")
        val moved = missions.reconcile(ReconcileTrigger.ZONE_CHANGED)
        assertEquals(MISSIONS * 7, moved.discarded)
        assertEquals(MISSIONS * 7, moved.created)
        for (id in ids) {
            assertEquals(history.getValue(id), historyOf(id, history.getValue(id)))
            assertEquals(7, rowsOf(id).count { it.state == OccurrenceState.ARMED })
        }
        assertEquals(MISSIONS * 7, f.scheduler.armed.size)
        assertEquals(MISSIONS * (365 + 7), f.db.occurrences().count())
    }

    private companion object {
        const val MISSIONS = 40
    }
}

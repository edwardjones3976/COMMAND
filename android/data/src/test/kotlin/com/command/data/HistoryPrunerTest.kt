package com.command.data

import androidx.test.core.app.ApplicationProvider
import com.command.data.db.CalendarLinkRow
import com.command.data.db.ChallengeRow
import com.command.data.db.CheckInRow
import com.command.data.db.ConflictRow
import com.command.data.db.EventRow
import com.command.data.db.OccurrenceRow
import com.command.data.db.SettingRow
import com.command.domain.dials.HandshakeMode
import com.command.domain.model.ChallengeOutcome
import com.command.domain.model.CheckInAnswer
import com.command.domain.model.ConflictKind
import com.command.domain.model.EventSource
import com.command.domain.model.SettingKeys
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.EventType
import com.command.domain.occurrence.OccurrenceState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

/** History is kept for a year (amendment 46): what is over and older goes with everything that belongs to it, and nothing else does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HistoryPrunerTest {

    private lateinit var f: Fixture
    private lateinit var pruner: HistoryPruner
    private lateinit var missionId: String
    private var nextCode = FIRST_CODE

    private val day = 24 * 3_600_000L

    /** Due 400 days before the fixture's "now": past the year. */
    private val old get() = f.t0 - 400 * day

    /** Due 300 days before "now": inside the year. */
    private val recent get() = f.t0 - 300 * day

    @Before
    fun setUp() {
        f = Fixture(ApplicationProvider.getApplicationContext())
        pruner = HistoryPruner(f.db, f.clock, AppSettings(f.db))
        missionId = runBlocking { f.mission() }.id
    }

    @After
    fun tearDown() = f.close()

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    /** An occurrence written straight into the table, in [state], due at [at]; each one a minute apart from any other so none collide. */
    private suspend fun occurrence(state: OccurrenceState, at: Long, parent: String? = null): OccurrenceRow {
        val row = OccurrenceRow(
            id = UUID.randomUUID().toString(), missionId = missionId, scheduledAtUtc = at + (nextCode - FIRST_CODE) * 60_000L, zoneId = "UTC", state = state,
            stateVersion = 1, requestCode = nextCode++, armMode = ArmMode.NONE, ringMode = null, sessionJson = "{}",
            parentOccurrenceId = parent, skipReason = null, missReason = null,
        )
        f.db.occurrences().insert(row)
        return row
    }

    private suspend fun event(occurrenceId: String?, at: Long, type: EventType = EventType.STATE_CHANGED): Long =
        f.db.events().insert(
            EventRow(
                occurrenceId = occurrenceId, missionId = null, type = type, atUtc = at, elapsedRealtime = 0, bootId = null,
                source = EventSource.SYSTEM, payloadJson = "{}",
            ),
        )

    private suspend fun exists(id: String) = f.db.occurrences().get(id) != null

    @Test
    fun `an old finished occurrence goes with its events, check-ins, attempts, calendar link, conflicts and settings`() = run {
        val gone = occurrence(OccurrenceState.COMPLETED_SELF_REPORTED, old)
        val other = occurrence(OccurrenceState.ARMED, f.t0 + day)
        event(gone.id, gone.scheduledAtUtc, EventType.ALARM_FIRED)
        event(gone.id, gone.scheduledAtUtc + 60_000)
        f.db.checkIns().upsert(CheckInRow(gone.id, 0, gone.scheduledAtUtc, gone.scheduledAtUtc, CheckInAnswer.DONE, null, 0))
        f.db.challenges().insert(ChallengeRow(0, gone.id, 0, HandshakeMode.HOLD, 1, ChallengeOutcome.SUCCESS, gone.scheduledAtUtc, gone.scheduledAtUtc))
        f.db.calendarDao().insertLink(CalendarLinkRow(gone.id, 7, 100, gone.scheduledAtUtc, null, null, "UTC", gone.scheduledAtUtc, 0))
        f.db.calendarDao().insertConflicts(listOf(ConflictRow(gone.id, other.id, ConflictKind.OVERLAP), ConflictRow(other.id, gone.id, ConflictKind.NESTED)))
        f.db.settings().put(SettingRow("command_post_start:${gone.id}", "1"))
        f.db.settings().put(SettingRow("accepted_overlap:${gone.id}:${other.id}:1:2", "true"))
        f.db.settings().put(SettingRow("accepted_overlap:${other.id}:${gone.id}:2:1", "true"))
        f.db.settings().put(SettingRow("command_post_start:${other.id}", "1"))

        val report = pruner.prune()

        assertEquals(PruneReport(occurrences = 1, events = 2), report)
        assertNull(f.db.occurrences().get(gone.id))
        assertTrue(f.db.events().forOccurrence(gone.id).isEmpty())
        assertTrue(f.db.checkIns().forOccurrence(gone.id).isEmpty())
        assertTrue(f.db.challenges().forOccurrence(gone.id).isEmpty())
        assertTrue(f.db.calendarDao().links().none { it.occurrenceId == gone.id })
        assertTrue(f.db.calendarDao().conflicts().isEmpty())
        assertNull(f.db.settings().get("command_post_start:${gone.id}"))
        assertNull(f.db.settings().get("accepted_overlap:${gone.id}:${other.id}:1:2"))
        assertNull(f.db.settings().get("accepted_overlap:${other.id}:${gone.id}:2:1"))
        assertNotNull("what belongs to another occurrence stays", f.db.settings().get("command_post_start:${other.id}"))
        assertTrue("the coming alarm is untouched", exists(other.id))
        assertTrue("the mission stays", f.db.missions().get(missionId) != null)
    }

    @Test
    fun `every settled state goes once it is a year old and every other state stays, with its events`() = run {
        val rows = OccurrenceState.values().associateWith { occurrence(it, old) }
        for (row in rows.values) event(row.id, row.scheduledAtUtc)

        pruner.prune()

        for ((state, row) in rows) {
            val settled = HistoryPruner.isSettled(state)
            assertEquals("$state", !settled, exists(row.id))
            assertEquals("$state events", if (settled) 0 else 1, f.db.events().forOccurrence(row.id).size)
        }
        // Nothing that can still ring, or has a follow-up on the way, is ever taken.
        for (state in listOf(
            OccurrenceState.SCHEDULED, OccurrenceState.ARMED, OccurrenceState.FIRING, OccurrenceState.GUIDED_START,
            OccurrenceState.STARTED_SELF_REPORTED, OccurrenceState.WORKING_SELF_REPORTED, OccurrenceState.RECOVERY_OFFERED,
        )) {
            assertTrue("$state stays", exists(rows.getValue(state).id))
        }
    }

    @Test
    fun `history inside the year stays, whatever its state`() = run {
        val rows = OccurrenceState.values().map { occurrence(it, recent) }
        for (row in rows) event(row.id, row.scheduledAtUtc)

        assertEquals(PruneReport(0, 0), pruner.prune())

        for (row in rows) assertTrue(row.state.name, exists(row.id))
    }

    @Test
    fun `the parent of a delayed occurrence stays while the child does, and goes with it`() = run {
        val parent = occurrence(OccurrenceState.DELAYED, old)
        val child = occurrence(OccurrenceState.GUIDED_START, old, parent = parent.id)

        pruner.prune()
        assertTrue("its child is still under way", exists(parent.id))
        assertTrue(exists(child.id))

        val settledParent = occurrence(OccurrenceState.DELAYED, old)
        val settledChild = occurrence(OccurrenceState.SKIPPED, old, parent = settledParent.id)
        val recentParent = occurrence(OccurrenceState.DELAYED, old)
        val recentChild = occurrence(OccurrenceState.SKIPPED, recent, parent = recentParent.id)

        pruner.prune()
        assertTrue(!exists(settledParent.id) && !exists(settledChild.id))
        assertTrue("its child is inside the year", exists(recentParent.id))
        assertTrue(exists(recentChild.id))
    }

    @Test
    fun `the occurrence the alarm volume record names stays`() = run {
        val named = occurrence(OccurrenceState.MISSED, old)
        AppSettings(f.db).saveVolumeRestore(VolumeRestore(named.id, original = 3, set = 7, atUtc = named.scheduledAtUtc))

        pruner.prune()

        assertTrue(exists(named.id))
        assertEquals(named.id, AppSettings(f.db).volumeRestore()?.occurrenceId)
    }

    @Test
    fun `loose events older than a year go and the rest stay`() = run {
        val kept = occurrence(OccurrenceState.ARMED, old) // overdue and never settled: kept, and so is its old row
        val keptEvent = event(kept.id, old)
        val appOld = event(null, old, EventType.PRECONDITION)
        val appRecent = event(null, recent, EventType.PRECONDITION)
        val orphanOld = event(UUID.randomUUID().toString(), old, EventType.OCCURRENCE_DISCARDED)
        val orphanRecent = event(UUID.randomUUID().toString(), recent, EventType.OCCURRENCE_DISCARDED)

        val report = pruner.prune()

        val left = f.db.events().all().map { it.seq }.toSet()
        assertEquals(2, report.events)
        assertTrue(keptEvent in left && appRecent in left && orphanRecent in left)
        assertTrue(appOld !in left && orphanOld !in left)
    }

    @Test
    fun `the year is counted back from the clock, to the millisecond`() = run {
        val edge = f.t0 - HistoryPruner.RETENTION_MS
        val justInside = OccurrenceRow(
            id = UUID.randomUUID().toString(), missionId = missionId, scheduledAtUtc = edge, zoneId = "UTC", state = OccurrenceState.SKIPPED,
            stateVersion = 1, requestCode = nextCode++, armMode = ArmMode.NONE, ringMode = null, sessionJson = "{}",
            parentOccurrenceId = null, skipReason = null, missReason = null,
        ).also { f.db.occurrences().insert(it) }
        val justOutside = justInside.copy(id = UUID.randomUUID().toString(), scheduledAtUtc = edge - 1, requestCode = nextCode++)
            .also { f.db.occurrences().insert(it) }

        pruner.prune()

        assertTrue(exists(justInside.id))
        assertTrue(!exists(justOutside.id))
    }

    @Test
    fun `more than one batch is pruned in one pass`() = run {
        val rows = (1..HistoryPruner.BATCH * 2 + 7).map { occurrence(OccurrenceState.MISSED, old) }

        assertEquals(rows.size, pruner.prune().occurrences)

        assertEquals("none is left", 0, f.db.occurrences().count())
    }

    @Test
    fun `it prunes at most once a day, and again at once if the clock went back`() = run {
        occurrence(OccurrenceState.MISSED, old)
        assertEquals(1, pruner.pruneIfDue()?.occurrences)
        assertEquals(f.t0.toString(), f.db.settings().get(SettingKeys.HISTORY_PRUNED_AT))

        occurrence(OccurrenceState.MISSED, old)
        f.clock.advance(day - 1)
        assertNull("not a day yet", pruner.pruneIfDue())

        f.clock.advance(1)
        assertEquals(1, pruner.pruneIfDue()?.occurrences)

        occurrence(OccurrenceState.MISSED, old)
        f.clock.nowMs = f.t0 - 3_600_000 // put back an hour: the last pass seems to be in the future
        assertEquals(1, pruner.pruneIfDue()?.occurrences)
    }

    private companion object {
        const val FIRST_CODE = 10_000
    }
}

package com.command.history

import androidx.room.withTransaction
import com.command.data.MissionRepository
import com.command.data.OccurrenceRepository
import com.command.data.db.CommandDb
import com.command.domain.history.HistoryReason
import com.command.domain.history.WindowSummary
import com.command.domain.model.EventSource
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.MissReason
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.occurrence.SkipReason
import com.command.testing.FakeClock
import com.command.testing.android.FakeAlarmModule
import com.command.testing.android.awaitUntil
import com.command.testing.android.testMission
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** What History is made of: the person's own days, newest first, and an honest count of the days on which they started. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class HistoryViewModelTest {

    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var missions: MissionRepository
    @Inject lateinit var repo: OccurrenceRepository
    @Inject lateinit var db: CommandDb
    @Inject lateinit var clock: FakeClock

    private lateinit var vm: HistoryViewModel
    private lateinit var collector: Job

    @Before
    fun setUp() {
        hilt.inject()
        vm = HistoryViewModel(missions, clock)
        // The state is only live while someone is collecting it, as on screen.
        collector = CoroutineScope(Dispatchers.Main.immediate).launch { vm.state.collect { } }
    }

    @After
    fun tearDown() = collector.cancel()

    private val hour = 3_600_000L
    private val today = LocalDate.of(2026, 11, 2) // the fake clock stands at Monday 2026-11-02 09:00 UTC

    private fun ready(): HistoryUiState.Ready? = vm.state.value as? HistoryUiState.Ready

    private val rang = arrayOf(OccurrenceCommand.Arm(ArmMode.EXACT), OccurrenceCommand.Fire)
    private val guided = rang + arrayOf(OccurrenceCommand.Acknowledge(), OccurrenceCommand.StartGuidance)
    private val started = guided + OccurrenceCommand.ReportStarted

    /** An occurrence of a new mission that came due [agoMs] before now, taken through [commands]. */
    private fun occurrence(title: String, agoMs: Long, commands: Array<OccurrenceCommand>, deleted: Boolean = false, zone: String = "UTC"): String = runBlocking {
        val at = FakeAlarmModule.T0 - agoMs
        val mission = testMission(title).copy(startAtUtc = at, deletedAt = if (deleted) FakeAlarmModule.T0 else null)
        db.missions().insert(mission)
        val o = repo.createOccurrence(mission.id, at, zone).occurrence
        for (c in commands) repo.apply(o.id, c, EventSource.SYSTEM)
        o.id
    }

    @Test
    fun `with nothing recorded it is ready, and says there is nothing`() {
        awaitUntil(message = "ready") { ready() != null }
        assertTrue(ready()!!.days.isEmpty())
        assertEquals(0, ready()!!.week.eligibleDays)
        assertEquals(0, ready()!!.month.eligibleDays)
    }

    @Test
    fun `the days are the person's own, newest first, and each day lists its latest first, with what happened`() {
        val morning = occurrence("Morning", 2 * hour, started)
        val dawn = occurrence("Dawn", 4 * hour, rang + OccurrenceCommand.Miss(MissReason.TIMEOUT))
        val yesterday = occurrence("Yesterday", 26 * hour, guided + OccurrenceCommand.ReportDone)

        // The state is made off the main thread from the latest rows, so a state made while the last command was still being written can
        // show for a moment: wait for the one that has everything.
        awaitUntil(message = "three entries, the last one done") {
            ready()?.days?.let { d -> d.sumOf { it.entries.size } == 3 && d.getOrNull(1)?.entries?.singleOrNull()?.reason == HistoryReason.DONE } == true
        }
        val days = ready()!!.days
        assertEquals(listOf(today, today.minusDays(1)), days.map { it.date })
        assertEquals("the latest first within a day", listOf(morning, dawn), days[0].entries.map { it.occurrenceId })
        assertEquals(listOf(HistoryReason.STARTED, HistoryReason.TIMED_OUT), days[0].entries.map { it.reason })
        assertEquals(listOf(yesterday), days[1].entries.map { it.occurrenceId })
        assertEquals(HistoryReason.DONE, days[1].entries.single().reason)
        assertEquals("Morning", days[0].entries.first().title)
    }

    @Test
    fun `the summaries count the days with a start among the days that held something that was the person's to answer`() {
        occurrence("Started", 2 * hour, started) // today: a start
        occurrence("Skipped", 26 * hour, guided + OccurrenceCommand.Skip(SkipReason.USER)) // yesterday: the person's choice, no start
        occurrence("Phone off", 50 * hour, arrayOf(OccurrenceCommand.Arm(ArmMode.EXACT), OccurrenceCommand.Miss(MissReason.DOWNTIME))) // not the person's doing

        awaitUntil(message = "three entries, all counted") { ready()?.let { it.days.sumOf { d -> d.entries.size } == 3 && it.month.eligibleDays == 2 } == true }
        val week = ready()!!.week
        assertEquals(7, week.days)
        assertEquals("a start on one day", 1, week.daysWithStart)
        assertEquals("two days held something that was the person's to answer; the day the phone was off is left out", 2, week.eligibleDays)
        assertEquals(0.5, week.startRate!!, 0.0001)
        assertEquals(1, ready()!!.month.daysWithStart)
        assertEquals(2, ready()!!.month.eligibleDays)
    }

    @Test
    fun `an old occurrence is in the thirty days and not in the seven`() {
        occurrence("Long ago", 10 * 24 * hour, started)
        awaitUntil(message = "one entry, counted") { ready()?.let { it.days.size == 1 && it.month.daysWithStart == 1 } == true }
        assertEquals(0, ready()!!.week.eligibleDays)
        assertEquals(1, ready()!!.month.eligibleDays)
        assertEquals(1, ready()!!.month.daysWithStart)
    }

    @Test
    fun `what is still to come, and missions that were deleted, are not in it`() {
        occurrence("Later today", -3 * hour, arrayOf(OccurrenceCommand.Arm(ArmMode.EXACT)))
        occurrence("Deleted", 2 * hour, started, deleted = true)
        val kept = occurrence("Kept", 3 * hour, started)

        awaitUntil(message = "the kept one") { ready()?.days?.isNotEmpty() == true }
        assertEquals(listOf(kept), ready()!!.days.flatMap { it.entries }.map { it.occurrenceId })
    }

    @Test
    fun `an occurrence of a mission pinned to a zone that is ahead of the phone is in neither the list nor the counts until the phone reaches its day`() {
        // The phone is in Los Angeles at 04:00 on 2 November. A mission pinned to Auckland rang at 00:30 there, which is already the 3rd.
        collector.cancel()
        clock.zone = ZoneId.of("America/Los_Angeles")
        clock.nowMs = FakeAlarmModule.T0 + 3 * hour
        vm = HistoryViewModel(missions, clock)
        collector = CoroutineScope(Dispatchers.Main.immediate).launch { vm.state.collect { } }

        val ahead = occurrence("Pinned", -5 * hour / 2, started, zone = "Pacific/Auckland")
        val here = occurrence("Here", 2 * hour, started)

        awaitUntil(message = "the one on the phone's own day, counted") {
            ready()?.let { r -> r.days.flatMap { it.entries }.any { it.occurrenceId == here } && r.month.eligibleDays == 1 } == true
        }
        assertEquals("only the one that is on the phone's day is listed", listOf(here), ready()!!.days.flatMap { it.entries }.map { it.occurrenceId })
        assertEquals("and only that one is counted", 1, ready()!!.month.eligibleDays)

        // A day later the phone is on the 3rd as well: the pinned one is inside, in the list and in the counts.
        clock.advance(24 * hour)
        occurrence("Touch", 3 * hour, started) // any change makes the screen read its rows again
        awaitUntil(message = "the pinned one, counted") {
            ready()?.let { r -> r.days.flatMap { it.entries }.any { it.occurrenceId == ahead } && r.month.eligibleDays == 2 } == true
        }
        assertEquals(listOf(LocalDate.of(2026, 11, 3)), ready()!!.days.filter { d -> d.entries.any { it.occurrenceId == ahead } }.map { it.date })
        assertEquals(2, ready()!!.month.eligibleDays)
    }

    @Test
    fun `a mission pinned to a zone far ahead of the phone is listed on its own day even when its instant is before the phone's first midnight`() {
        // The phone is in Los Angeles at 04:00 on 2 November, so the thirty days begin on 4 October (midnight there is 07:00Z). A mission
        // pinned to Kiritimati (UTC+14) rang at 00:30 on 4 October there, which is 10:30Z on the 3rd: before the phone's midnight, inside the window.
        collector.cancel()
        clock.zone = ZoneId.of("America/Los_Angeles")
        clock.nowMs = FakeAlarmModule.T0 + 3 * hour
        vm = HistoryViewModel(missions, clock)
        collector = CoroutineScope(Dispatchers.Main.immediate).launch { vm.state.collect { } }

        val pinned = occurrence("Pinned far ahead", 30 * 24 * hour - 3 * hour / 2, started, zone = "Pacific/Kiritimati")

        awaitUntil(message = "the pinned one, counted") {
            ready()?.let { r -> r.days.flatMap { it.entries }.any { it.occurrenceId == pinned } && r.month.daysWithStart == 1 } == true
        }
        assertEquals(listOf(LocalDate.of(2026, 10, 4)), ready()!!.days.map { it.date })
        assertEquals(1, ready()!!.month.eligibleDays)
        assertEquals(1, ready()!!.month.daysWithStart)
    }

    @Test
    fun `at 500 alarms a day the counts take in every day of the month, and the list says how many it leaves out`() {
        // The stress case: 500 missions that each came due once a day, from today back to the day before the thirty, which is left out.
        // On even days back they were done; on odd days the person skipped them. A cap of 10,000 rows would have kept only the newest
        // twenty days and counted 10 starts over 20 days, with nothing on screen to say so.
        val perDay = 500
        val days = 31
        runBlocking {
            val template = repo.createOccurrence(testMission("Template").also { db.missions().insert(it) }.id, FakeAlarmModule.T0 - 60 * 24 * hour, "UTC").occurrence
            var code = 2_000_000
            db.withTransaction {
                repeat(perDay) { m ->
                    val mission = testMission("Mission $m").also { db.missions().insert(it) }
                    for (d in 0 until days) {
                        val done = d % 2 == 0
                        db.occurrences().insert(
                            template.copy(
                                id = "o-$m-$d",
                                missionId = mission.id,
                                scheduledAtUtc = FakeAlarmModule.T0 - d * 24 * hour - (m + 1) * 60_000L, // all before 09:00 on their day
                                state = if (done) OccurrenceState.COMPLETED_SELF_REPORTED else OccurrenceState.SKIPPED,
                                stateVersion = 1,
                                requestCode = code++,
                                skipReason = if (done) null else SkipReason.USER,
                            ),
                        )
                    }
                }
            }
        }

        awaitUntil(message = "the whole month") { ready()?.month?.eligibleDays == 30 }
        val r = ready()!!
        assertEquals("a start on the 15 even days back, among all 30", WindowSummary(30, 15, 30), r.month)
        assertEquals("a start today and 2, 4 and 6 days back", WindowSummary(7, 4, 7), r.week)

        val listed = r.days.flatMap { it.entries }
        assertEquals("the list stops at its bound", HistoryViewModel.LIST_LIMIT, listed.size)
        assertEquals("and says how many of the 15,000 counted it leaves out", perDay * 30 - HistoryViewModel.LIST_LIMIT, r.notListed)
        assertEquals("the newest are the ones listed", listOf(today, today.minusDays(1)), r.days.map { it.date })
        assertEquals("with their names", "Mission 0", r.days.first().entries.first().title)
    }

    @Test
    fun `at ordinary use everything is listed and nothing is said to be left out`() {
        occurrence("Morning", 2 * hour, started)
        occurrence("Yesterday", 26 * hour, guided + OccurrenceCommand.ReportDone)
        awaitUntil(message = "two entries") { ready()?.days?.sumOf { it.entries.size } == 2 }
        assertEquals(0, ready()!!.notListed)
    }

    @Test
    fun `the state carries today, so that the headings follow the clock even when nothing else changed`() {
        occurrence("Morning", 2 * hour, started)
        awaitUntil(message = "one entry") { ready()?.days?.size == 1 }
        assertEquals(today, ready()!!.today)

        clock.advance(24 * hour)
        occurrence("Touch", 3 * hour, started) // makes the screen read its rows again
        awaitUntil(message = "the next day") { ready()?.today == today.plusDays(1) }
    }
}

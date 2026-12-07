package com.command.data

import androidx.test.core.app.ApplicationProvider
import com.command.data.db.OccurrenceRow
import com.command.domain.dials.Flexibility
import com.command.domain.model.EventSource
import com.command.domain.model.StartKind
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.EventType
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.schedule.Frequency
import com.command.domain.schedule.RRule
import com.command.domain.schedule.RRuleParser
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import java.time.ZoneOffset

/**
 * Android refuses an app's alarms past about 500. At 100 times normal use (500 daily missions, 3,500 alarms a week) only the soonest
 * [MissionRepository.FIRE_ALARM_BUDGET] may be armed, whichever missions they belong to, so that an alarm due tomorrow morning is never the one
 * refused. The fake scheduler is given the platform's limit, so a refusal would show as an `ALARM_CAP` event.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlarmBudgetTest {

    private lateinit var f: Fixture
    private lateinit var missions: MissionRepository

    private val hour = 3_600_000L
    private val budget = MissionRepository.FIRE_ALARM_BUDGET

    @Before
    fun setUp() {
        f = Fixture(ApplicationProvider.getApplicationContext())
        missions = MissionRepository(f.db, f.repo, f.scheduler, f.clock, f.pauseEffects)
        f.scheduler.capacity = PLATFORM_LIMIT
        // Monday 21:00 UTC: what is left of today is only part of the window, so tomorrow morning has to win places too.
        f.clock.nowMs = f.t0 + 12 * hour
    }

    @After
    fun tearDown() = f.close()

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    /**
     * [count] daily missions spread over the day, 172 seconds apart, each a minute long so that none overlaps another. They are stored in the
     * reverse order of their times, the order in which arming mission by mission would have given the latest alarms the places first.
     */
    private suspend fun dailyMissions(count: Int) {
        for (i in (0 until count).reversed()) {
            val time = LocalTime.ofSecondOfDay(i * 172L)
            f.db.missions().insert(
                Fixture.missionRow(title = "Mission $i").copy(
                    startKind = StartKind.RRULE, startAtUtc = null,
                    dtstartLocal = LocalDateTime.of(LocalDate.of(2026, 11, 1), time).toString(),
                    rrule = RRuleParser.format(RRule(Frequency.DAILY)), durationMin = 1,
                ),
            )
        }
    }

    /** Everything still to come and not yet rung, soonest first, ties as the repository breaks them. */
    private suspend fun coming(): List<OccurrenceRow> =
        f.db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED))
            .sortedWith(compareBy<OccurrenceRow> { it.scheduledAtUtc }.thenBy { it.requestCode })

    private fun fireIdentity(occurrenceId: String) = "command://occurrence/$occurrenceId"

    private fun fireArmCalls() = f.scheduler.calls.count { it.startsWith("arm command://occurrence/") }

    private fun fireAlarmsHeld() = f.scheduler.armed.keys.count { it.startsWith("command://occurrence/") }

    @Test
    fun `with 500 daily missions the armed alarms are exactly the soonest ones, and nothing due tomorrow is refused`() = run {
        dailyMissions(500)

        val report = missions.reconcile(ReconcileTrigger.OPEN)

        val rows = coming()
        assertEquals("the whole week is still created", 3_500, rows.size)
        assertEquals(3_500, report.created)
        assertEquals(rows.take(budget).map { it.id }, rows.filter { it.state == OccurrenceState.ARMED }.map { it.id })
        assertTrue(rows.drop(budget).all { it.state == OccurrenceState.SCHEDULED && it.armMode == ArmMode.NONE })
        val tomorrowMorning = f.t0 + 26 * hour // Tuesday 11:00
        assertTrue("everything until tomorrow 11:00 is armed", rows.filter { it.scheduledAtUtc < tomorrowMorning }.all { it.state == OccurrenceState.ARMED })
        assertTrue(rows.none { it.armMode == ArmMode.REFUSED })
        assertTrue("Android refused nothing", f.db.events().ofType(EventType.ALARM_CAP).isEmpty())
        assertEquals(0, report.refused)
        assertEquals(budget, fireAlarmsHeld())
        assertEquals("one platform call per armed alarm, not one per occurrence of the week", budget, fireArmCalls())
        assertEquals(3_500 - budget, report.waiting)
        assertTrue("waiting is not a fault", f.db.events().ofType(EventType.ALARM_DEFERRED).isEmpty())
    }

    @Test
    fun `a second reconcile at 100x puts back only the window, and has nothing to say`() = run {
        dailyMissions(500)
        missions.reconcile(ReconcileTrigger.OPEN)
        f.scheduler.calls.clear()

        val again = missions.reconcile(ReconcileTrigger.PERIODIC)

        assertFalse(again.changedAnything)
        assertEquals(budget, again.rearmed)
        assertEquals(0, again.deferred)
        assertEquals(0, again.rolled)
        assertEquals("the week's other 3,200 alarms are not touched", budget, fireArmCalls())
        assertEquals(budget, coming().count { it.state == OccurrenceState.ARMED })
    }

    @Test
    fun `a new mission sooner than the last armed alarm takes its place, and the latest is taken down`() = run {
        dailyMissions(500)
        missions.reconcile(ReconcileTrigger.OPEN)
        val latest = coming().filter { it.state == OccurrenceState.ARMED }.last()
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(f.clock.nowMs + 2 * hour), ZoneOffset.UTC) // Monday 23:00
        assertTrue(f.clock.nowMs + 2 * hour < latest.scheduledAtUtc)

        val saved = missions.save(MissionDraft(title = "New", firstAction = "Begin", flexibility = Flexibility.FLEXIBLE, schedule = ScheduleDraft.Once(at)))

        val newOne = f.db.occurrences().forMission((saved as SaveResult.Saved).missionId).single()
        assertEquals(OccurrenceState.ARMED, newOne.state)
        assertTrue(f.scheduler.isArmed(com.command.domain.alarm.AlarmRequest(newOne.id, newOne.requestCode, com.command.domain.alarm.AlarmKind.FIRE, newOne.scheduledAtUtc)))
        val gaveWay = f.db.occurrences().get(latest.id)!!
        assertEquals(OccurrenceState.SCHEDULED, gaveWay.state)
        assertEquals(ArmMode.NONE, gaveWay.armMode)
        assertNull("its platform alarm is gone, so its place is free", f.scheduler.armed[fireIdentity(latest.id)])
        assertEquals(1, f.db.events().ofType(EventType.ALARM_DEFERRED).count { it.occurrenceId == latest.id })
        assertTrue("it was not paused", f.db.events().ofType(EventType.PAUSED).none { it.occurrenceId == latest.id })
        assertEquals(budget, coming().count { it.state == OccurrenceState.ARMED })
        assertEquals(coming().take(budget).map { it.id }, coming().filter { it.state == OccurrenceState.ARMED }.map { it.id })
        assertTrue(f.db.events().ofType(EventType.ALARM_CAP).isEmpty())
    }

    @Test
    fun `after a ring the reconcile it queues moves the window on by one`() = run {
        dailyMissions(500)
        missions.reconcile(ReconcileTrigger.OPEN)
        val before = coming()
        val first = before.first()
        val next = before[budget]
        assertEquals(OccurrenceState.SCHEDULED, next.state)

        f.clock.nowMs = first.scheduledAtUtc
        assertTrue(f.repo.apply(first.id, OccurrenceCommand.Fire, EventSource.SYSTEM) is ApplyResult.Applied)
        assertEquals("the ring asked for the window to be topped up", 1, f.roller.rolls)
        val report = missions.reconcile(ReconcileTrigger.RING_FIRED)

        assertEquals(OccurrenceState.ARMED, f.db.occurrences().get(next.id)!!.state)
        assertEquals(1, report.rolled)
        assertEquals(0, report.deferred)
        assertEquals(budget, coming().count { it.state == OccurrenceState.ARMED })
        assertFalse("rolling on is routine, not worth a line", report.changedAnything)
        assertTrue(f.db.events().ofType(EventType.ALARM_CAP).isEmpty())
    }

    @Test
    fun `an occurrence waiting for a place is never missed while it is still to come, and is armed once it is near`() = run {
        dailyMissions(500)
        missions.reconcile(ReconcileTrigger.OPEN)
        val waiting = coming()[budget]

        f.clock.advance(6 * hour) // Tuesday 03:00, and nothing rang in between
        missions.reconcile(ReconcileTrigger.PERIODIC)

        val now = f.clock.nowMs
        val missed = f.db.occurrences().inStates(listOf(OccurrenceState.MISSED))
        assertTrue(missed.isNotEmpty())
        assertTrue("only what is past is missed", missed.all { it.scheduledAtUtc < now })
        assertEquals(OccurrenceState.ARMED, f.db.occurrences().get(waiting.id)!!.state)
        val rows = coming()
        assertTrue(rows.all { it.scheduledAtUtc >= now - 10 * 60_000L })
        assertEquals(rows.take(budget).map { it.id }, rows.filter { it.state == OccurrenceState.ARMED }.map { it.id })
        assertTrue(f.db.events().ofType(EventType.ALARM_CAP).isEmpty())
    }

    @Test
    fun `a test ring is armed at once even when the window is full`() = run {
        dailyMissions(500)
        missions.reconcile(ReconcileTrigger.OPEN)

        val test = missions.testRing()

        assertEquals(OccurrenceState.ARMED, f.db.occurrences().get(test)!!.state)
        assertTrue(f.scheduler.armed.containsKey(fireIdentity(test)))
        missions.reconcile(ReconcileTrigger.OPEN)
        assertEquals("the reconcile after it leaves it armed", OccurrenceState.ARMED, f.db.occurrences().get(test)!!.state)
        assertTrue(f.db.events().ofType(EventType.ALARM_CAP).isEmpty())
    }

    @Test
    fun `with normal use everything in the week is armed, as before`() = run {
        f.clock.nowMs = f.t0
        for (h in listOf(7, 10, 13, 16, 19)) {
            missions.save(
                MissionDraft(
                    title = "Mission $h", firstAction = "Begin", flexibility = Flexibility.FLEXIBLE,
                    schedule = ScheduleDraft.Repeating(LocalDate.of(2026, 11, 2), LocalTime.of(h, 0), RRule(Frequency.DAILY)),
                ),
            )
        }

        val rows = coming()
        assertEquals(35, rows.size)
        assertTrue(rows.all { it.state == OccurrenceState.ARMED })
        val report = missions.reconcile(ReconcileTrigger.OPEN)
        assertEquals(0, report.waiting)
        assertEquals(0, report.deferred)
        assertEquals(0, report.rolled)
        assertFalse(report.changedAnything)
        assertTrue(coming().all { it.state == OccurrenceState.ARMED })
    }

    private companion object {
        /** What Android allows one app, about. */
        const val PLATFORM_LIMIT = 500
    }
}

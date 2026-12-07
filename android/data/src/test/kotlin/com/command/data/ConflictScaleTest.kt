package com.command.data

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.command.data.db.CommandDb
import com.command.data.db.ConflictRow
import com.command.data.db.OccurrenceRow
import com.command.data.db.SettingRow
import com.command.domain.calendar.ConflictDetector
import com.command.domain.calendar.TimeInterval
import com.command.domain.dials.Flexibility
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceState
import com.command.testing.FakeAlarmScheduler
import com.command.testing.FakeClock
import com.command.testing.FakePauseEffects
import com.command.testing.FakeRingController
import com.command.testing.FakeWorkEnqueuer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executor

/**
 * Working the overlaps out at a hundred times normal use: 500 missions in waking hours for a week, about 52,000 overlaps. The database here
 * records every query it is sent, so the test can say how many settings reads one run takes, rather than how long it takes on this machine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConflictScaleTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** Monday 2026-11-02 09:00 UTC, as in [Fixture]. */
    private val t0: Long = ZonedDateTime.of(2026, 11, 2, 9, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

    /**
     * The text of every query of the settings table the database ran. Only the text: the list of bound values Room hands the callback is its own
     * and can change while it is read (a ConcurrentModificationException in the first version of this test), so the values are not kept.
     */
    private val queries: MutableList<String> = Collections.synchronizedList(ArrayList())

    private lateinit var db: CommandDb
    private lateinit var missions: MissionRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CommandDb::class.java)
            .addCallback(CommandDb.Seed)
            .setQueryCallback(RoomDatabase.QueryCallback { sql, _ -> if (sql.contains("settings")) queries += sql }, Executor { it.run() })
            .build()
        val clock = FakeClock(nowMs = t0, elapsedMs = 5_000)
        val scheduler = FakeAlarmScheduler()
        val repo = OccurrenceRepository(db, clock, scheduler, FakeWorkEnqueuer(), RecordingPoster(), CountingRoller(), FakeRingController())
        missions = MissionRepository(db, repo, scheduler, clock, FakePauseEffects())
    }

    @After
    fun tearDown() = db.close()

    private fun run(block: suspend () -> Unit) = runBlocking { block() }

    /**
     * 500 missions of 30 minutes, started about two minutes apart across sixteen waking hours from 10:00, every day for a week: 3,500
     * occurrences still to come. They are written straight into the tables so that setting up does not itself work the overlaps out 500 times.
     */
    private suspend fun aWeekOf500Missions(): List<OccurrenceRow> {
        val rows = ArrayList<OccurrenceRow>()
        db.withTransaction {
            for (i in 0 until 500) {
                val mission = Fixture.missionRow(title = "Mission $i", startAt = t0 + hour)
                db.missions().insert(mission)
                for (d in 0 until 7) {
                    val row = OccurrenceRow(
                        id = UUID.randomUUID().toString(), missionId = mission.id,
                        scheduledAtUtc = t0 + hour + d * day + (i * 960L / 500) * minute, zoneId = "UTC", state = OccurrenceState.SCHEDULED,
                        stateVersion = 0, requestCode = 1_000_000 + i * 7 + d, armMode = ArmMode.NONE, ringMode = null, sessionJson = "{}",
                        parentOccurrenceId = null, skipReason = null, missReason = null,
                    )
                    db.occurrences().insert(row)
                    rows += row
                }
            }
        }
        return rows
    }

    private fun key(a: OccurrenceRow, b: OccurrenceRow) = "accepted_overlap:${a.id}:${b.id}:${a.scheduledAtUtc}:${b.scheduledAtUtc}"

    /** The overlaps among what is coming now, worked out here straight from the detector, before any accepted ones are taken out. */
    private suspend fun detectedNow(): List<Pair<ConflictRow, Pair<OccurrenceRow, OccurrenceRow>>> {
        val coming = db.occurrences().inStates(listOf(OccurrenceState.SCHEDULED, OccurrenceState.ARMED)).filter { it.scheduledAtUtc >= t0 }
        val minutes = coming.map { it.missionId }.distinct().associateWith { db.missions().get(it)!!.durationMin }
        val byId = coming.associateBy { it.id }
        return ConflictDetector.detect(coming.map { TimeInterval(it.id, it.scheduledAtUtc, it.scheduledAtUtc + minutes.getValue(it.missionId) * minute) })
            .map { ConflictRow(it.a, it.b, it.kind) to (byId.getValue(it.a) to byId.getValue(it.b)) }
    }

    @Test
    fun `at 100x the overlaps match the detector, accepted ones in either order stay out, and the accepted ones are read once`() = run {
        aWeekOf500Missions()
        val before = detectedNow()
        assertTrue("the case is the one at 100x: ${before.size} overlaps", before.size > 45_000)

        // Every 1000th overlap is accepted the way the detector orders it, the one 500 later the other way round, and the one 250 later is
        // stored as anything but "true", which is not an acceptance.
        val acceptedForward = before.indices.filter { it % 1000 == 0 }.map { before[it] }
        val acceptedBackward = before.indices.filter { it % 1000 == 500 }.map { before[it] }
        val notAccepted = before.indices.filter { it % 1000 == 250 }.map { before[it] }
        for ((_, pair) in acceptedForward) db.settings().put(SettingRow(key(pair.first, pair.second), "true"))
        for ((_, pair) in acceptedBackward) db.settings().put(SettingRow(key(pair.second, pair.first), "true"))
        for ((_, pair) in notAccepted) db.settings().put(SettingRow(key(pair.first, pair.second), "false"))

        // Saving one more mission works the overlaps out again, as every save does.
        queries.clear()
        val started = System.nanoTime()
        val saved = missions.save(
            MissionDraft(
                title = "One more", firstAction = "Open the document", flexibility = Flexibility.FLEXIBLE,
                schedule = ScheduleDraft.Once(LocalDateTime.ofInstant(Instant.ofEpochMilli(t0 + hour + 5 * minute), ZoneOffset.UTC)),
            ),
        )
        val seconds = (System.nanoTime() - started) / 1_000_000_000.0
        assertTrue(saved is SaveResult.Saved)

        assertTrue("the database reported its queries", queries.isNotEmpty())
        // A save reads settings of its own (the pause, the active profile), and since the alarm budget (amendment 47) it arms up to 300 waiting
        // alarms, each of which reads a few. The old refresh read two for each of some 45,000 or more overlaps; the bound sits far below that.
        val singleReads = queries.count { it.contains("FROM settings WHERE key = ?") }
        assertTrue("single settings reads do not grow with the overlaps: $singleReads", singleReads < 5_000)
        assertEquals("the accepted overlaps are read in one query, however many overlaps there are", 1, queries.count { it.contains("accepted_overlap") })

        val acceptedKeys = (acceptedForward + acceptedBackward).map { it.first }.toSet()
        val expected = detectedNow().map { it.first }.filter { it !in acceptedKeys }.toSet()
        val stored = db.calendarDao().conflicts().toSet()
        assertEquals(expected.size, stored.size)
        assertEquals(expected, stored)
        assertTrue("the new mission's overlaps are there too", stored.size > before.size - acceptedKeys.size)
        for ((row, _) in acceptedForward + acceptedBackward) assertFalse("accepted, so not reported: $row", row in stored)
        for ((row, _) in notAccepted) assertTrue("a value other than true is not an acceptance: $row", row in stored)

        // A generous bound only, so that a return to a scan per overlap (minutes at this size) cannot pass unnoticed.
        assertTrue("one save took $seconds s", seconds < 60)
    }
}

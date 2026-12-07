package com.command.debug

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.command.data.MissionRepository
import com.command.data.db.CommandDb
import com.command.domain.occurrence.OccurrenceState
import com.command.testing.android.awaitUntil
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject

/** The shell's seeder for the budget case of scripts/reliability.sh, debug builds only: a week of every mission, and only the soonest armed. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class DebugSeedReceiverTest {

    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var db: CommandDb

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun `seeds a week of daily missions and the rings, arms only the soonest of them, and every id is synthetic`() {
        val intent = Intent(DebugSeedReceiver.ACTION).putExtra("missions", 50).putExtra("rings", 3)
        DebugSeedReceiver().onReceive(context, intent)
        val want = 50 * 7 + 3
        awaitUntil(message = "the seed's reconcile armed the window") {
            runBlocking { db.occurrences().all().count { it.state == OccurrenceState.ARMED } == MissionRepository.FIRE_ALARM_BUDGET }
        }
        val missions = runBlocking { db.missions().all() }
        assertEquals(53, missions.size)
        assertTrue(missions.all { it.id.startsWith("synthetic-") })
        val occurrences = runBlocking { db.occurrences().all() }
        assertEquals(want, occurrences.size)
        val armed = occurrences.filter { it.state == OccurrenceState.ARMED }
        val waiting = occurrences.filter { it.state == OccurrenceState.SCHEDULED }
        assertEquals(want - MissionRepository.FIRE_ALARM_BUDGET, waiting.size)
        assertTrue(armed.maxOf { it.scheduledAtUtc } <= waiting.minOf { it.scheduledAtUtc })
        val ringIds = missions.filter { it.title.startsWith("relbudgetring") }.map { it.id }.toSet()
        assertEquals(3, armed.count { it.missionId in ringIds })
    }
}

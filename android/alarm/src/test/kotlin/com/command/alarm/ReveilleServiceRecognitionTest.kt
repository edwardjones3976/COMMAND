package com.command.alarm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.command.data.OccurrenceRepository
import com.command.data.db.CommandDb
import com.command.data.db.OccurrenceRow
import com.command.domain.model.EventSource
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.testing.FakeClock
import com.command.testing.android.FakeAlarmModule
import com.command.testing.android.FakeRingOutput
import com.command.testing.android.awaitUntil
import com.command.testing.android.testMission
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import javax.inject.Inject

/**
 * The ring goes quiet while the phone listens for the voice handshake's phrase, and comes back (M13c): only for the ring that sounds, never
 * for longer than [ReveilleService.MAX_RECOGNITION_PAUSE_MS], and never across the end of a ring. Nothing about the ring's state changes.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class ReveilleServiceRecognitionTest {

    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var repo: OccurrenceRepository
    @Inject lateinit var db: CommandDb
    @Inject lateinit var clock: FakeClock
    @Inject lateinit var output: FakeRingOutput
    @Inject lateinit var session: RingSession
    @Inject lateinit var pause: RecognitionPause

    private lateinit var context: Context

    @Before
    fun setUp() {
        hilt.inject()
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun armed(): OccurrenceRow = runBlocking {
        val mission = testMission()
        db.missions().insert(mission)
        val occurrence = repo.createOccurrence(mission.id, FakeAlarmModule.T0 + 60_000, "UTC").occurrence
        repo.apply(occurrence.id, OccurrenceCommand.Arm(ArmMode.EXACT), EventSource.SYSTEM)
        repo.get(occurrence.id)!!
    }

    private fun fireIntent(o: OccurrenceRow) = Intent(context, ReveilleService::class.java)
        .setAction(AlarmContract.ACTION_FIRE)
        .setData(Uri.parse("command://occurrence/${o.id}"))
        .putExtra(AlarmContract.EXTRA_OCCURRENCE_ID, o.id)
        .putExtra(AlarmContract.EXTRA_AT, o.scheduledAtUtc)
        .putExtra(AlarmContract.EXTRA_REQUEST_CODE, o.requestCode)

    private fun ringing(o: OccurrenceRow): ReveilleService {
        val service = Robolectric.buildService(ReveilleService::class.java, fireIntent(o)).create().startCommand(0, 1).get()
        awaitUntil(message = "ringing") { service.ringingOccurrenceId == o.id }
        return service
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `the session is what the ring screen is given`() {
        assertSame(session, pause)
    }

    @Test
    fun `a listen quiets the ring that sounds, and its end brings the sound back, with nothing recorded`() {
        val o = armed()
        val service = ringing(o)

        pause.pauseForRecognition(o.id)
        idle()
        assertTrue(output.hushed)
        assertEquals(o.id, service.hushedFor)
        assertTrue("the ring itself goes on", output.ringing)
        assertEquals(OccurrenceState.FIRING, runBlocking { repo.get(o.id)!!.state })

        pause.resumeAfterRecognition(o.id)
        idle()
        assertFalse(output.hushed)
        assertNull(service.hushedFor)
        assertEquals(listOf(true, false), output.hushes)
    }

    @Test
    fun `a second pause while listening hushes once, and another ring's calls change nothing`() {
        val o = armed()
        val service = ringing(o)

        pause.pauseForRecognition("someone-else")
        idle()
        assertFalse("not the ring that sounds", output.hushed)

        pause.pauseForRecognition(o.id)
        pause.pauseForRecognition(o.id)
        pause.resumeAfterRecognition("someone-else")
        idle()
        assertTrue(output.hushed)
        assertEquals(listOf(true), output.hushes)
        assertEquals(o.id, service.hushedFor)
    }

    @Test
    fun `a listen that never reports back cannot keep the ring quiet past the bound`() {
        val o = armed()
        val service = ringing(o)

        pause.pauseForRecognition(o.id)
        idle()
        assertTrue(output.hushed)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ReveilleService.MAX_RECOGNITION_PAUSE_MS - 1))
        assertTrue("still within the bound", output.hushed)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
        assertFalse("the sound is back on its own", output.hushed)
        assertNull(service.hushedFor)
    }

    @Test
    fun `a new pause starts the bound again`() {
        val o = armed()
        ringing(o)

        pause.pauseForRecognition(o.id)
        idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10_000))
        pause.pauseForRecognition(o.id)
        idle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10_000))
        assertTrue("ten seconds into the second listen", output.hushed)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ReveilleService.MAX_RECOGNITION_PAUSE_MS))
        assertFalse(output.hushed)
    }

    @Test
    fun `the end of the ring ends the quiet, so the next ring is never born hushed`() {
        val o = armed()
        val service = ringing(o)
        pause.pauseForRecognition(o.id)
        idle()

        runBlocking { repo.apply(o.id, OccurrenceCommand.SafetySilence, EventSource.USER) }
        session.end(o.id)
        idle()

        assertFalse(output.hushed)
        assertNull(service.hushedFor)
    }

    @Test
    fun `with no ring sounding a pause does nothing`() {
        pause.pauseForRecognition("nothing")
        pause.resumeAfterRecognition("nothing")
        idle()
        assertTrue(output.hushes.isEmpty())
    }
}

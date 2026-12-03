package com.command.alarm

import android.content.Context
import android.os.Looper
import android.os.VibratorManager
import androidx.test.core.app.ApplicationProvider
import com.command.testing.FakeClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.time.Duration

/** The ring's quiet while the phone listens for a spoken phrase (M13c): silent tone, no vibration, through a cycle's gap, and back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RingOutputHushTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = FakeClock(nowMs = 1_000_000, elapsedMs = 5_000)
    private val preferences = RingPreferences(context)

    @Before
    fun setUp() {
        ShadowMediaPlayer.setMediaInfoProvider { _: DataSource -> ShadowMediaPlayer.MediaInfo(60_000, 0) }
    }

    private fun output() = AndroidRingOutput(context, preferences, clock)
    private fun gain(o: AndroidRingOutput): Float = shadowOf(o.tone!!).leftVolume
    private fun vibrating(): Boolean = shadowOf(context.getSystemService(VibratorManager::class.java).defaultVibrator).isVibrating

    @Test
    fun `hushed, the tone is silent and the vibration stops, and unhushed, both come back`() {
        val o = output()
        o.start()
        assertTrue(vibrating())

        o.hush(true)
        assertEquals(0f, gain(o), 0f)
        assertFalse(vibrating())

        o.hush(false)
        assertEquals(1f, gain(o), 0f)
        assertTrue(vibrating())
        o.stop()
    }

    @Test
    fun `a spoken line's duck does not lift the quiet`() {
        val o = output()
        o.start()
        o.hush(true)
        o.duck(true)
        o.duck(false)
        assertEquals(0f, gain(o), 0f)
        o.hush(false)
        assertEquals(1f, gain(o), 0f)
        o.stop()
    }

    @Test
    fun `a cycle that begins while listening begins quiet and still`() {
        val o = output()
        o.start()
        o.hush(true)
        o.stop()
        o.start()
        assertEquals(0f, gain(o), 0f)
        assertFalse(vibrating())
        o.hush(false)
        assertEquals(1f, gain(o), 0f)
        assertTrue(vibrating())
        o.stop()
    }

    @Test
    fun `the gradual rise does not lift the quiet either`() {
        preferences.setGradualStart(true)
        val o = output()
        o.start()
        o.hush(true)
        clock.advance(12_000)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(12_000))
        assertEquals(0f, gain(o), 0f)
        o.hush(false)
        assertEquals("the rise is over by now", 1f, gain(o), 0f)
        o.stop()
    }

    @Test
    fun `unhushed with nothing playing, nothing starts`() {
        val o = output()
        o.hush(true)
        o.hush(false)
        assertFalse(vibrating())
    }
}

package com.command.onboarding

import com.command.data.AppSettings
import com.command.data.ProfileRepository
import com.command.data.db.CommandDb
import com.command.testing.android.awaitUntil
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class StudioSetupViewModelTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @javax.inject.Inject
    lateinit var db: CommandDb
    @javax.inject.Inject lateinit var profiles: ProfileRepository
    @javax.inject.Inject lateinit var settings: AppSettings

    @Before fun setUp() = hilt.inject()

    @Test fun `saved coach follows each selected preset after setup is recreated`() {
        for (preset in listOf("nudge", "steady", "reveille_max")) {
            runBlocking { profiles.activate("builtin_command") }
            val originalCoach = runBlocking { db.profiles().get("builtin_command")!!.voicePackId }
            var saved = false
            StudioSetupViewModel(db, profiles, settings).saveProfile("pack_coach_maya", " Test ") { saved = true }
            awaitUntil(message = "profile saved") { saved }
            assertEquals(originalCoach, runBlocking { db.profiles().get("builtin_command")!!.voicePackId })
            var armed = false
            // A new view model must read the persisted choice, not depend on transient screen state.
            StudioSetupViewModel(db, profiles, settings).arm(preset, "hold") { armed = true }
            awaitUntil(message = "preset armed") { armed }
            val id = "builtin_$preset"
            assertEquals(id, runBlocking { profiles.observeActiveId().first() })
            assertEquals("pack_coach_maya", runBlocking { db.profiles().get(id)!!.voicePackId })
            assertEquals(originalCoach, runBlocking { db.profiles().get("builtin_command")!!.voicePackId })
            assertTrue(runBlocking { settings.onboardingDone.first() })
        }
    }
}
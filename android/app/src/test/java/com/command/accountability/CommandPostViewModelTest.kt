package com.command.accountability

import android.os.Looper
import androidx.lifecycle.ViewModelStore
import com.command.data.OccurrenceRepository
import com.command.data.db.CommandDb
import com.command.domain.model.EventSource
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceCommand
import com.command.testing.FakeClock
import com.command.testing.android.awaitUntil
import com.command.testing.android.testMission
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class CommandPostViewModelTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var db: CommandDb
    @Inject lateinit var repo: OccurrenceRepository
    @Inject lateinit var clock: FakeClock
    private val stores = mutableListOf<ViewModelStore>()
    @Before fun setup() { hilt.inject() }
    @After fun cleanup() { stores.forEach { it.clear() } }
    private fun model(): ActiveMissionCommandPostViewModel = ActiveMissionCommandPostViewModel(repo, TacticalIntegrityManager(db), clock).also {
        stores += ViewModelStore().apply { put("command-post", it) }
    }
    private fun guided(title: String): String = runBlocking {
        val mission = testMission(title = title, profileId = "builtin_steady")
        db.missions().insert(mission)
        val id = repo.createOccurrence(mission.id, clock.nowMs() + 60000, "UTC").occurrence.id
        listOf(OccurrenceCommand.Arm(ArmMode.EXACT), OccurrenceCommand.Fire, OccurrenceCommand.Acknowledge(), OccurrenceCommand.StartGuidance)
            .forEach { repo.apply(id, it, EventSource.USER) }
        id
    }
    @Test fun `recreated model uses persisted remaining time instead of resetting`() {
        val id = guided("First")
        val first = model()
        first.load(id)
        awaitUntil(message = "initial command post") { first.uiState.value.missionTitle == "First" }
        stores.first().clear()
        clock.advance(300000)
        val recreated = model()
        recreated.load(id)
        awaitUntil(message = "restored timer") { recreated.uiState.value.missionTitle == "First" && recreated.uiState.value.totalSecondsRemaining == 1500 }
        assertEquals(1, recreated.uiState.value.currentStepIndex)
        assertEquals(120, recreated.uiState.value.stepSecondsRemaining)
    }
    @Test fun `switching occurrence resets dialogs and cancels prior observation`() {
        val first = guided("First")
        val second = guided("Second")
        val vm = model()
        vm.load(first)
        awaitUntil(message = "first") { vm.uiState.value.missionTitle == "First" }
        vm.openEvidenceDialog()
        vm.load(second)
        awaitUntil(message = "second") { vm.uiState.value.missionTitle == "Second" }
        assertFalse(vm.uiState.value.showEvidenceDialog)
        runBlocking { repo.apply(first, OccurrenceCommand.ReportDone, EventSource.USER) }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(second, vm.uiState.value.occurrenceId)
        assertEquals("Second", vm.uiState.value.missionTitle)
        assertFalse(vm.uiState.value.isCompleted)
    }
}

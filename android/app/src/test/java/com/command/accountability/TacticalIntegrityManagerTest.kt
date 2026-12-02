package com.command.accountability

import com.command.data.OccurrenceRepository
import com.command.data.ApplyResult
import com.command.data.db.CommandDb
import com.command.domain.model.EventSource
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.SkipReason
import com.command.testing.FakeClock
import com.command.testing.android.testMission
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class TacticalIntegrityManagerTest {
    @get:Rule val hilt = HiltAndroidRule(this)
    @Inject lateinit var db: CommandDb
    @Inject lateinit var repo: OccurrenceRepository
    @Inject lateinit var clock: FakeClock
    private lateinit var manager: TacticalIntegrityManager
    @Before fun setup() { hilt.inject(); manager = TacticalIntegrityManager(db) }

    private suspend fun guided(): String {
        val mission = testMission(title = "Write report", profileId = "builtin_steady")
        db.missions().insert(mission)
        val id = repo.createOccurrence(mission.id, clock.nowMs() + 60000, "UTC").occurrence.id
        listOf(OccurrenceCommand.Arm(ArmMode.EXACT), OccurrenceCommand.Fire, OccurrenceCommand.Acknowledge(), OccurrenceCommand.StartGuidance)
            .forEach { assertTrue(repo.apply(id, it, EventSource.USER) is ApplyResult.Applied) }
        return id
    }

    @Test fun `completion is counted once and a later forfeit cannot change it`() = runBlocking {
        val id = guided()
        val proof = VerifiableEvidence(EvidenceType.STATEMENT, "Draft written", clock.nowMs())
        assertTrue(manager.settle(repo, id, OccurrenceCommand.ReportDone, proof) is ApplyResult.Applied)
        assertFalse(manager.settle(repo, id, OccurrenceCommand.ReportDone, proof) is ApplyResult.Applied)
        assertFalse(manager.settle(repo, id, OccurrenceCommand.Skip(SkipReason.USER)) is ApplyResult.Applied)
        assertEquals(1, manager.getSnapshot().completedWithProofCount)
        assertEquals(0, manager.getSnapshot().forfeitCount)
    }

    @Test fun `deadline anchor survives manager recreation and is isolated by occurrence`() = runBlocking {
        assertEquals(1000L, manager.commandPostStart("first", 1000L))
        val recreated = TacticalIntegrityManager(db)
        assertEquals(1000L, recreated.commandPostStart("first", 9000L))
        assertEquals(9000L, recreated.commandPostStart("second", 9000L))
    }

    @Test fun `no evidence completion is not counted as proof`() = runBlocking {
        assertTrue(manager.settle(repo, guided(), OccurrenceCommand.ReportDone) is ApplyResult.Applied)
        assertEquals(0, manager.getSnapshot().completedWithProofCount)
        assertNull(manager.getSnapshot().latestEvidenceSummary)
    }

    @Test fun `missing occurrence never changes the ledger`() = runBlocking {
        assertTrue(manager.settle(repo, "missing", OccurrenceCommand.Skip(SkipReason.USER)) is ApplyResult.NotFound)
        assertEquals(TacticalIntegrityState(), manager.getSnapshot())
    }
}

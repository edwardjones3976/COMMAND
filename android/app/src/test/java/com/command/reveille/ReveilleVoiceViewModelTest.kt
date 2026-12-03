package com.command.reveille

import com.command.data.OccurrenceRepository
import com.command.data.ProfileRepository
import com.command.data.SaveChainResult
import com.command.data.TokenRepository
import com.command.data.db.CommandDb
import com.command.data.db.OccurrenceRow
import com.command.domain.dials.ChainOp
import com.command.domain.dials.ChainSpec
import com.command.domain.dials.HandshakeMode
import com.command.domain.dials.StepSpec
import com.command.domain.handshake.HandshakeCapability
import com.command.domain.handshake.TryId
import com.command.domain.model.ChallengeOutcome
import com.command.domain.model.EventSource
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.testing.FakeClock
import com.command.testing.android.FakeAlarmModule
import com.command.testing.android.awaitUntil
import com.command.testing.android.testMission
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject

/**
 * The voice handshake through the view model (M13c), against a real in-memory database, a phone that can or cannot listen
 * ([FixedCapability]) and a ring whose quiet the test sees ([FakeRecognitionPause]): what a listen does to the ring, what is a try and what is
 * not, what is written down, and that whatever ends a listen brings the sound back.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class ReveilleVoiceViewModelTest {

    @get:Rule val hilt = HiltAndroidRule(this)

    @Inject lateinit var repo: OccurrenceRepository
    @Inject lateinit var profiles: ProfileRepository
    @Inject lateinit var tokens: TokenRepository
    @Inject lateinit var db: CommandDb
    @Inject lateinit var clock: FakeClock

    private val phrases = FixedPhrases(listOf(PHRASE))
    private val phone = FixedCapability(HandshakeCapability(setOf(HandshakeMode.VOICE)))
    private val quiet = FakeRecognitionPause()
    private lateinit var vm: ReveilleViewModel

    @Before
    fun setUp() {
        hilt.inject()
        vm = model()
    }

    private fun model(capability: FixedCapability = phone) = ReveilleViewModel(repo, clock, phrases, capability, tokens, quiet)

    private fun step(mode: HandshakeMode, tries: Int = 3) = StepSpec(mode, tries, 90, 0)

    private fun ringingWith(chain: ChainSpec = ChainSpec(ChainOp.SEQUENCE, listOf(step(HandshakeMode.VOICE)))): OccurrenceRow = runBlocking {
        check(profiles.saveChain("builtin_steady", chain) == SaveChainResult.Saved)
        val mission = testMission()
        db.missions().insert(mission)
        val o = repo.createOccurrence(mission.id, FakeAlarmModule.T0 + 60_000, "UTC").occurrence
        repo.apply(o.id, OccurrenceCommand.Arm(ArmMode.EXACT), EventSource.SYSTEM)
        repo.apply(o.id, OccurrenceCommand.Fire, EventSource.SERVICE)
        repo.get(o.id)!!
    }

    private fun rows(o: OccurrenceRow) = runBlocking { db.challenges().forOccurrence(o.id) }
    private fun stateOf(o: OccurrenceRow) = runBlocking { repo.get(o.id)!!.state }
    private fun firing() = vm.state.value as ReveilleUiState.Firing
    private fun voice() = firing().challenge as Challenge.Voice

    private fun show(o: OccurrenceRow) {
        vm.show(o.id)
        awaitUntil(message = "firing") { vm.state.value is ReveilleUiState.Firing }
    }

    private fun awaitChallenge(message: String, check: (Challenge) -> Boolean) =
        awaitUntil(message = message) { (vm.state.value as? ReveilleUiState.Firing)?.challenge?.let(check) == true }

    private fun settle() {
        var handled = false
        vm.afterPendingEvents { handled = true }
        awaitUntil(message = "the events before this one have been handled") { handled }
    }

    private fun listen() {
        vm.voiceListen(voice().tryId)
        awaitChallenge("listening") { it is Challenge.Voice && it.listening }
    }

    @Test
    fun `a phone that can listen is asked for the phrase, with every try ahead and nothing written`() {
        val o = ringingWith()
        show(o)

        assertEquals(Challenge.Voice(TryId(0, 1), PHRASE, 3, mistaken = false), firing().challenge)
        assertTrue(rows(o).isEmpty())
        assertTrue("nothing is quiet until the person taps Speak", quiet.calls.isEmpty())
    }

    @Test
    fun `a phone that cannot listen is asked to type the phrase, and the record says so once`() {
        vm = model(FixedCapability(HandshakeCapability(setOf(HandshakeMode.QR, HandshakeMode.NFC))))
        val o = ringingWith()
        show(o)

        assertTrue(firing().challenge is Challenge.Typing)
        val row = rows(o).single()
        assertEquals(HandshakeMode.VOICE, row.mode)
        assertEquals(ChallengeOutcome.FALLBACK, row.outcome)
        assertEquals(0, row.attemptNo)
    }

    @Test
    fun speakQuietsTheRingOnceAndIsNotATry() {
        val o = ringingWith()
        show(o)

        listen()
        vm.voiceListen(voice().tryId) // a second tap while listening
        settle()

        assertEquals(listOf("pause:${o.id}"), quiet.calls)
        assertTrue(rows(o).isEmpty())
        assertEquals(3, voice().triesLeft)
    }

    @Test
    fun thePhrasePassesAndTheSoundComesBackFirst() {
        val o = ringingWith()
        show(o)
        clock.advance(1_000)
        listen()
        val began = clock.nowMs()
        clock.advance(4_000)

        vm.voiceHeard(voice().tryId, Heard.Words(listOf("up and moving now")))

        awaitUntil(message = "direction") { vm.state.value is ReveilleUiState.Direction }
        assertEquals(listOf("pause:${o.id}", "resume:${o.id}"), quiet.calls)
        assertEquals(OccurrenceState.GUIDED_START, stateOf(o))
        val row = rows(o).single()
        assertEquals(HandshakeMode.VOICE, row.mode)
        assertEquals(ChallengeOutcome.SUCCESS, row.outcome)
        assertEquals(1, row.attemptNo)
        assertEquals("the try began with the listen", began, row.startedAt)
        assertEquals(began + 4_000, row.endedAt)
    }

    @Test
    fun anyGuessThatIsCloseEnoughPasses() {
        val o = ringingWith()
        show(o)
        listen()

        // The recogniser's best guess drops a word; its second is a near miss within a quarter of the phrase.
        vm.voiceHeard(voice().tryId, Heard.Words(listOf("open the door", "up and movin now")))

        awaitUntil(message = "direction") { vm.state.value is ReveilleUiState.Direction }
        assertEquals(ChallengeOutcome.SUCCESS, rows(o).single().outcome)
    }

    @Test
    fun otherWordsFailOneTryAndSaySo() {
        val o = ringingWith()
        show(o)
        listen()

        vm.voiceHeard(voice().tryId, Heard.Words(listOf("five more minutes")))

        awaitChallenge("try 2") { it is Challenge.Voice && it.tryId.tryNo == 2 }
        assertEquals(Challenge.Voice(TryId(0, 2), PHRASE, 2, mistaken = true), firing().challenge)
        assertEquals(listOf(HandshakeMode.VOICE to ChallengeOutcome.FAILED), rows(o).map { it.mode to it.outcome })
        assertNull("the sound is back", quiet.quietFor)
    }

    @Test
    fun nothingHeardIsNotATry() {
        val o = ringingWith()
        show(o)

        for (nothing in listOf(Heard.Nothing, Heard.Words(emptyList()), Heard.Words(listOf("", "  ", "?")))) {
            listen()
            vm.voiceHeard(voice().tryId, nothing)
            awaitChallenge("nothing heard") { it is Challenge.Voice && !it.listening && it.heardNothing }
            assertNull("the sound is back after $nothing", quiet.quietFor)
        }
        assertTrue(rows(o).isEmpty())
        assertEquals(Challenge.Voice(TryId(0, 1), PHRASE, 3, mistaken = false, heardNothing = true), firing().challenge)
    }

    @Test
    fun aWrongTryAfterNothingHeardSaysTheTryNotTheSilence() {
        val o = ringingWith()
        show(o)
        listen()
        vm.voiceHeard(voice().tryId, Heard.Nothing)
        awaitChallenge("nothing heard") { it is Challenge.Voice && it.heardNothing }
        listen()
        assertFalse("listening again clears the note", voice().heardNothing)

        vm.voiceHeard(voice().tryId, Heard.Words(listOf("no")))
        awaitChallenge("try 2") { it is Challenge.Voice && it.tryId.tryNo == 2 }
        assertFalse(voice().heardNothing)
        assertTrue(voice().mistaken)
        assertEquals(1, rows(o).size)
    }

    @Test
    fun aRecogniserThatCannotBeUsedAsksForTypingAndIsNotATry() {
        val o = ringingWith()
        show(o)
        listen()

        vm.voiceHeard(voice().tryId, Heard.Unavailable)

        awaitChallenge("typing") { it is Challenge.Typing }
        assertEquals(listOf(HandshakeMode.VOICE to ChallengeOutcome.FALLBACK), rows(o).map { it.mode to it.outcome })
        assertEquals(0, rows(o).single().attemptNo)
        assertEquals(listOf("pause:${o.id}", "resume:${o.id}"), quiet.calls)
        assertEquals("a fresh allowance for typing", 3, (firing().challenge as Challenge.Typing).triesLeft)
    }

    @Test
    fun cannotSpeakWhileListeningBringsTheSoundBackAndAsksForTyping() {
        val o = ringingWith()
        show(o)
        listen()

        vm.voiceUnavailable(voice().tryId)
        awaitChallenge("typing") { it is Challenge.Typing }

        assertNull(quiet.quietFor)
        assertEquals(listOf(HandshakeMode.VOICE to ChallengeOutcome.FALLBACK), rows(o).map { it.mode to it.outcome })
        // A second tap, about a try no longer on screen, changes nothing.
        vm.voiceUnavailable(TryId(0, 1))
        settle()
        assertEquals(1, rows(o).size)
    }

    @Test
    fun anAnswerAboutAnotherTryChangesNothing() {
        val o = ringingWith()
        show(o)
        listen()

        vm.voiceHeard(TryId(0, 2), Heard.Words(listOf(PHRASE)))
        vm.voiceHeard(TryId(0, 1, 1), Heard.Words(listOf(PHRASE)))
        settle()

        assertTrue(rows(o).isEmpty())
        assertTrue("still listening for the try on screen", voice().listening)
        assertEquals("pause:${o.id}", quiet.calls.single())
    }

    @Test
    fun anAnswerWhenNotListeningChangesNothing() {
        val o = ringingWith()
        show(o)

        vm.voiceHeard(voice().tryId, Heard.Words(listOf(PHRASE)))
        settle()

        assertTrue("a guess that no Speak asked for is not a try", rows(o).isEmpty())
        assertTrue(quiet.calls.isEmpty())
    }

    @Test
    fun turningToAnotherStepEndsTheListen() {
        val o = ringingWith(ChainSpec(ChainOp.OR, listOf(step(HandshakeMode.VOICE), StepSpec(HandshakeMode.HOLD, 3, 90, 3))))
        show(o)
        listen()

        vm.switchTo(1)
        awaitChallenge("the hold") { it is Challenge.Hold }

        assertNull("the sound is back", quiet.quietFor)
        assertTrue(rows(o).isEmpty())
    }

    @Test
    fun silenceWhileListeningLetsGoOfTheQuiet() {
        val o = ringingWith()
        show(o)
        listen()

        vm.silence()
        awaitUntil(message = "silenced") { stateOf(o) == OccurrenceState.SAFETY_SILENCED }

        assertNull(quiet.quietFor)
        val row = rows(o).single()
        assertEquals(HandshakeMode.VOICE, row.mode)
        assertEquals(ChallengeOutcome.SAFETY_SILENCE, row.outcome)
    }

    @Test
    fun anotherRingTakingOverEndsTheListenOfTheFirst() {
        val a = ringingWith()
        val b = ringingWith()
        show(a)
        listen()

        show(b)

        assertEquals(listOf("pause:${a.id}", "resume:${a.id}"), quiet.calls)
        assertNull(quiet.quietFor)
    }

    @Test
    fun aPhoneThatStopsBeingAbleToListenAsksForTyping() {
        val o = ringingWith()
        show(o)
        phone.now = HandshakeCapability.NONE

        vm.recheckCapability()

        awaitChallenge("typing") { it is Challenge.Typing }
        assertEquals(listOf(HandshakeMode.VOICE to ChallengeOutcome.FALLBACK), rows(o).map { it.mode to it.outcome })
    }

    @Test
    fun aRestoredRingAsksAgainForThePhraseWithTheTriesLeft() {
        val o = ringingWith()
        show(o)
        listen()
        vm.voiceHeard(voice().tryId, Heard.Words(listOf("five more minutes")))
        awaitChallenge("try 2") { it is Challenge.Voice && it.tryId.tryNo == 2 }

        vm = model()
        show(o)

        assertEquals(Challenge.Voice(TryId(0, 2), PHRASE, 2, mistaken = true), firing().challenge)
        assertFalse("a new screen is not listening", voice().listening)
    }

    private companion object {
        const val PHRASE = "Up and moving now"
    }
}

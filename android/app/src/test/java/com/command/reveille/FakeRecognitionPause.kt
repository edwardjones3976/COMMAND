package com.command.reveille

import com.command.alarm.RecognitionPause

/** The ring's quiet as a test sees it: every pause and resume, in order, with the ring it was for. */
internal class FakeRecognitionPause : RecognitionPause {
    val calls = ArrayList<String>()

    /** The ring that is quiet now, if any: paused and not yet resumed. */
    var quietFor: String? = null
        private set

    override fun pauseForRecognition(occurrenceId: String) {
        calls += "pause:$occurrenceId"
        quietFor = occurrenceId
    }

    override fun resumeAfterRecognition(occurrenceId: String) {
        calls += "resume:$occurrenceId"
        if (quietFor == occurrenceId) quietFor = null
    }
}

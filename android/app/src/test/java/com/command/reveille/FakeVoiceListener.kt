package com.command.reveille

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/** A listener a test drives: it counts the listens that are open, and [answer] reports to the latest one, as the recogniser would. */
internal class FakeVoiceListener : VoiceListener {
    var open = 0
        private set
    var started = 0
        private set
    private var latest: ((Heard) -> Unit)? = null

    @Composable
    override fun Listen(onDone: (Heard) -> Unit) {
        DisposableEffect(Unit) {
            open++
            started++
            latest = onDone
            onDispose {
                open--
                if (latest === onDone) latest = null
            }
        }
    }

    fun answer(heard: Heard) {
        checkNotNull(latest) { "nothing is listening" }.invoke(heard)
    }
}

package com.command.handshake

/** The phone's speech recognition as a test says it is: ready unless [now] says otherwise. Counts how often it was asked. */
class FakeVoiceStatus(@Volatile var now: VoiceAvailability = VoiceAvailability.READY) : VoiceStatus {
    @Volatile var reads = 0

    override suspend fun availability(): VoiceAvailability {
        reads++
        return now
    }
}

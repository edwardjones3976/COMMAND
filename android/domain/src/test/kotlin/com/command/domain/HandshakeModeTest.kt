package com.command.domain

import com.command.domain.dials.HandshakeMode
import com.command.domain.dials.HandshakeMode.NFC
import com.command.domain.dials.HandshakeMode.QR
import com.command.domain.dials.HandshakeMode.TYPING
import com.command.domain.dials.HandshakeMode.VOICE
import com.command.domain.handshake.HandshakeCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M13b: NFC is built and needs the phone; M13c: so is voice. Both stay planned until the hardware sign-off. */
class HandshakeModeTest {

    @Test
    fun nfcBuiltNeedsDeviceStillPlannedOffersItself() {
        assertTrue(NFC.built)
        assertTrue(NFC.needsDevice)
        assertTrue("labelled planned until DC2", NFC.planned)
        assertEquals(NFC, NFC.offered)
        assertEquals(TYPING, NFC.fallback)
        assertEquals(setOf(QR, NFC, VOICE), HandshakeMode.values().filter { it.needsDevice }.toSet())
    }

    @Test
    fun voiceBuiltNeedsDeviceStillPlannedOffersItself() {
        assertTrue(VOICE.built)
        assertTrue(VOICE.needsDevice)
        assertTrue("labelled planned until DC2", VOICE.planned)
        assertEquals(TYPING, VOICE.fallback)
        assertEquals(VOICE, VOICE.offered)
    }

    @Test
    fun capabilityAllHoldsQrNfcAndVoice() {
        assertEquals(HandshakeCapability(setOf(QR, NFC, VOICE)), HandshakeCapability.ALL)
        assertTrue(HandshakeCapability.ALL.canRun(NFC))
        assertFalse(HandshakeCapability.NONE.canRun(NFC))
        assertTrue(HandshakeCapability(setOf(QR)).canRun(QR))
        assertFalse(HandshakeCapability(setOf(QR)).canRun(NFC))
        assertFalse("voice needs the phone now", HandshakeCapability.NONE.canRun(VOICE))
        assertTrue(HandshakeCapability(setOf(VOICE)).canRun(VOICE))
        assertFalse(HandshakeCapability(setOf(QR, NFC)).canRun(VOICE))
    }
}

package cz.kuba.dash407.data

import org.junit.Assert.*
import org.junit.Test

class CallSessionTest {
    @Test fun noNotificationExpiresAndAllowsAnotherDial() {
        val requested = CallSession.dialed("Test", "12345", null, 900L)
        assertFalse(CallSession.requestedTimeout(requested).active)
        assertTrue(CallSession.shouldPassDial(900L, 21_000L))
        assertFalse(CallSession.shouldPassDial(900L, 1000L))
        assertTrue(CallSession.shouldPassDial(-1L, 0L))
    }

    @Test fun incomingIsNotConnectedAndHasOnlyVerifiedControls() {
        val s = CallSession.reported(CallInfo(), "test.phone", null, null,
            true, 0L, false, true, 10L, false)
        assertEquals(CallPhase.INCOMING, s.phase)
        assertTrue(s.canAnswer)
        assertFalse(s.canHangUp)
        assertEquals(0L, s.connectedAt)
    }

    @Test fun missingEvidenceAndRemoteEndRemoveControls() {
        val s = CallSession.reported(CallInfo(), "test.phone", null, null,
            false, 10L, true, false, 15L, false)
        assertTrue(s.canHangUp)
        val pending = CallSession.commandStarted(s)
        val unavailable = CallSession.unconfirmed(pending)
        assertFalse(unavailable.commandPending)
        assertFalse(unavailable.canHangUp)
        assertFalse(CallSession.finished().active)
    }

    @Test fun commandTimeoutDoesNotPretendCallEnded() {
        val s = CallSession.reported(CallInfo(), "test.phone", null, null,
            false, 0L, true, false, 15L, false)
        val t = CallSession.commandTimeout(CallSession.commandStarted(s))
        assertTrue(t.active)
        assertFalse(t.canHangUp)
        assertFalse(t.commandPending)
    }
}

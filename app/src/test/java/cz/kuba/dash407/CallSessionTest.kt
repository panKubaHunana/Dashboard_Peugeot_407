package cz.kuba.dash407

import cz.kuba.dash407.data.CallInfo
import cz.kuba.dash407.data.CallPhase
import cz.kuba.dash407.data.CallSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Čísla jsou smyšlená. */
class CallSessionTest {
    private val a = "601000001"
    private val b = "602000002"

    @Test fun `behem hovoru nejde vytocit dalsi`() {
        assertTrue(CallSession.canDial(CallInfo()))
        val dialed = CallSession.dialed(CallInfo(), "A", a)
        assertFalse(CallSession.canDial(dialed))
        assertTrue("nepotvrzený hovor nesmí volání zablokovat", CallSession.canDial(dialed.copy(unknown = true)))
        for (state in 1..3) assertFalse(CallSession.canDial(CallSession.radio(CallInfo(), state, null, a, 1)))
        assertTrue(CallSession.canDial(CallSession.radio(dialed, 4, null, a, 1)))
    }

    @Test fun `bezny odchozi hovor`() {
        var c = CallSession.dialed(CallInfo(), "A", a)
        c = CallSession.radio(c, 2, null, "+420 601 000 001", 5)
        assertEquals("A", c.name)
        c = CallSession.radio(c, 3, null, a, 1000)
        c = CallSession.radio(c, 3, null, a, 9000)
        assertEquals("čas se opakovanou zprávou nenuluje", 1000L, c.connectedAt)
        assertEquals("Hovor  1:05", CallSession.status(c, 66_000))
        assertFalse(CallSession.radio(c, 4, null, null, 1).active)
    }

    @Test fun `druhy prichozi hovor`() {
        val first = CallSession.radio(CallInfo(), 3, null, a, 1000)
        val ring = CallSession.radio(first, 1, null, b, 61_000)
        assertEquals(CallPhase.RINGING, ring.phase)
        assertEquals(1000L, ring.otherAt)
        assertEquals("zpět k prvnímu", 1000L, CallSession.radio(ring, 3, null, a, 70_000).connectedAt)
        assertEquals("přijat druhý", 70_000L, CallSession.radio(ring, 3, null, "+420$b", 70_000).connectedAt)
        assertEquals(0L, CallSession.radio(CallInfo(), 1, null, b, 5).otherAt)
    }

    @Test fun `neznamy stav hovor nemeni`() {
        val c = CallSession.radio(CallInfo(), 3, null, a, 1000)
        assertEquals(c, CallSession.radio(c, 99, null, null, 2000))
        assertTrue(CallSession.status(c.copy(unknown = true), 0).contains("neznámý"))
    }
}

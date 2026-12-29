package cz.kuba.dash407

import cz.kuba.dash407.car.CarBody
import cz.kuba.dash407.car.TwoSource
import org.junit.Assert.*
import org.junit.Test

/** Světla a ruční brzda: čtení zprávy a přednost zdrojů. */
class BodySignalsTest {
    private fun body(b2: Int = 0, b3: Int = 0, b6: Int = 0) = ByteArray(53).also {
        it[0] = 0x2E; it[1] = 2; it[2] = b2.toByte(); it[3] = b3.toByte(); it[6] = b6.toByte(); it[18] = 0x10
    }

    @Test fun `zprava karoserie`() {
        assertNull("prázdná zpráva nic neznamená", CarBody.decode(ByteArray(53).also { it[0] = 0x2E; it[1] = 2 }))
        assertNull(CarBody.decode(body().also { it[1] = 1 }))
        assertEquals(CarBody(lights = false, handbrake = true), CarBody.decode(body(b6 = 0x10)))
        for (d in listOf(body(b2 = 0x40), body(b2 = 0x80), body(b3 = 0x80))) assertTrue(CarBody.decode(d)!!.lights)
        assertFalse("mlhovky a blinkr nejsou světla", CarBody.decode(body(b2 = 0x3E))!!.lights)
    }

    @Test fun `zdroje se nehadaji`() {
        val s = TwoSource()
        s.can(false, 0); assertNull("nula neověřeného zdroje nesmí tvrdit povoleno", s.value)
        s.wire(true, 1_000); assertEquals(true, s.value)
        s.can(true, 2_000); s.can(false, 3_000)
        assertEquals("zpožděný vodič nepřebije CAN box", false, s.value)
        s.wire(false, 13_000); assertEquals(false, s.value)
        s.wire(true, 60_000); assertEquals("CAN box mlčí, platí vodič", true, s.value)
        s.can(false, 61_000); assertEquals(false, s.value)
    }
}

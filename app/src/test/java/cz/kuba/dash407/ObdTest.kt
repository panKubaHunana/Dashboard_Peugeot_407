package cz.kuba.dash407

import cz.kuba.dash407.car.Dtc
import cz.kuba.dash407.car.Engine
import cz.kuba.dash407.car.Obd
import cz.kuba.dash407.data.Clock
import cz.kuba.dash407.data.Trip
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Náhradní adaptér ELM327 na místní síti. [mode]: off = vypnuté zapalování, nodata = ECU mlčí, dead = adaptér mlčí. */
private class FakeElm {
    @Volatile var mode = "off"
    @Volatile var codes = "43010401\r"
    @Volatile var mil = "410181000000\r"
    val asked = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0)
    val port get() = server.localPort

    init {
        thread(isDaemon = true) {
            while (true) {
                val s = server.accept()
                thread(isDaemon = true) {
                    try {
                        val input = s.getInputStream(); val out = s.getOutputStream(); val line = StringBuilder()
                        while (true) {
                            val c = input.read()
                            if (c < 0) break
                            if (c != 13) { line.append(c.toChar()); continue }
                            val q = line.toString(); line.clear(); asked += q
                            if (mode == "dead") continue
                            out.write((answer(q) + "\r\r>").toByteArray()); out.flush()
                        }
                    } catch (e: Exception) { }
                }
            }
        }
    }

    private fun answer(q: String) = when {
        q == "ATZ" -> "ELM327 v1.5"
        q == "ATRV" -> "12.4V"
        q == "ATDPN" -> if (mode == "can") "A6" else "A5"
        q.startsWith("AT") -> "OK"
        mode == "off" -> { Thread.sleep(200); "UNABLE TO CONNECT" }
        mode == "nodata" -> "NO DATA"
        q == "0100" -> "SEARCHING...\r4100183A8010" // umí 04, 05, 0B, 0C, 0D, 0F, 11, 1C
        q == "010C" -> "410C1AF8"
        q == "010D" -> "410D32"
        q == "0105" -> "41057B"
        q == "010F" -> "410F3C"
        q == "010B" -> "410B64"
        q == "0104" -> "41047F"
        q == "0111" -> "411133"
        q == "03" -> codes
        q == "0101" -> mil
        q == "04" -> "44"
        else -> "NO DATA"
    }
}

class ObdTest : AndroidTest() {
    private fun mil(a: Int) = intArrayOf(a, 0, 0, 0)

    @Test fun `chybove kody`() {
        assertEquals(emptyList<String>(), Dtc.codes("NO DATA\r", true, mil(0)))
        assertNull("jednotka hlásí 2 kódy, ale neposlala je", Dtc.codes("NO DATA\r", true, mil(0x82)))
        assertNull(Dtc.codes("NO DATA\r", true, null))
        assertEquals(emptyList<String>(), Dtc.codes("4300\r", true, mil(0)))
        assertEquals(listOf("P0401"), Dtc.codes("43010401\r", true, mil(0x81)))
        assertEquals(listOf("P0401"), Dtc.codes("43040100000000\r", false, mil(0x81)))
        assertNull(Dtc.codes("UNABLE TO CONNECT", true, null))
        assertTrue(Dtc.text("P0401").contains("EGR") || Dtc.text("P0401").contains("Recirkulace"))
    }

    @Test fun `ktere hodnoty jednotka umi`() {
        assertEquals((1..32).toSet(), Obd.supportedPids("4100FFFFFFFF", 0))
        assertEquals(setOf(0x0C, 0x20), Obd.supportedPids("41 00 00 10 00 01\r\r>", 0))
        assertEquals("dvě jednotky se sečtou", setOf(1, 2), Obd.supportedPids("410080000000\r410040000000", 0))
        assertNull(Obd.supportedPids("NO DATA", 0))
        assertNull(Obd.supportedPids("4100BE", 0))
    }

    @Test fun `cela cesta s adapterem`() {
        Clock.source = { System.nanoTime() / 1_000_000 }
        val elm = FakeElm()
        Trip.init(context); Engine.init(context)
        Obd.update { it.copy(mode = "wifi", host = "127.0.0.1", port = elm.port, intervalMs = 100) }
        Obd.connect(context)
        assertTrue("vypnuté zapalování", waitFor(9000) { "auto ne" in Obd.live.value.status })
        assertEquals(12.4, Obd.live.value.volts!!, 0.0)

        elm.mode = "can"
        assertTrue("chytí se samo", waitFor(6000) { Obd.live.value.coolantC != null })
        val l = Obd.live.value
        assertEquals(1726, l.rpm); assertEquals(50, l.speedKmh); assertEquals(83, l.coolantC); assertEquals(20, l.intakeC)
        assertEquals(100, l.mapKpa); assertEquals(49, l.loadPct); assertEquals(20, l.throttlePct)
        assertFalse("na neznámou hodnotu se neptá", "0110" in elm.asked)
        assertEquals("otáčky z OBD", Engine.state.value.source)
        elm.asked.clear(); waitFor(3000) { elm.asked.count { it == "010C" } >= 10 }
        assertTrue("teplota se čte zřídka", elm.asked.count { it == "0105" } <= 3)

        fun read() { Obd.requestDiag("read"); assertTrue(waitFor(6000) { Dtc.state.value.busy == null }) }
        read(); assertEquals(listOf("P0401"), Dtc.state.value.codes)
        elm.codes = "NO DATA"; elm.mil = "410100000000\r"
        read(); assertEquals(emptyList<String>(), Dtc.state.value.codes)
        elm.mil = "NO DATA"
        read(); assertNull("nepotvrzené „bez závad“ se netvrdí", Dtc.state.value.codes)
        assertNotNull(Dtc.state.value.message)

        elm.mode = "nodata"
        assertTrue("staré otáčky zmizí", waitFor(12_000) { Obd.live.value.rpm == null })
        elm.mode = "can"
        assertTrue("návrat jednotky", waitFor(8000) { Obd.live.value.rpm != null })

        elm.mode = "dead"; Obd.requestDiag("read")
        assertTrue("mrtvý adaptér se pozná", waitFor(60_000) { !Obd.live.value.connected })
        assertNull("čtení kódů se nezasekne", Dtc.state.value.busy)
        elm.mode = "can"
        assertTrue("připojí se samo", waitFor(20_000) { Obd.live.value.rpm != null })

        Obd.disconnect(); Obd.connect(context)
        assertTrue("odpojit a hned připojit", waitFor(9000) { Obd.live.value.rpm != null })
        Obd.disconnect()
        Thread.sleep(500)
        assertFalse(Obd.live.value.connected)
    }
}

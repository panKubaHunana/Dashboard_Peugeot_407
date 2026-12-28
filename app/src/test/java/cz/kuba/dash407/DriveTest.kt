package cz.kuba.dash407

import cz.kuba.dash407.car.Engine
import cz.kuba.dash407.data.DriveLog
import cz.kuba.dash407.data.Fix
import cz.kuba.dash407.data.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Start a stop motoru a počítání jízdy. Vše jde za sebou jako v autě, proto je to jeden scénář. */
class DriveTest : AndroidTest() {
    private val clock = FakeClock()
    private var shift = System.currentTimeMillis() - clock.now
    private var lat = 50.0
    private val trip get() = Trip.state.value

    private fun fix(kmh: Float, accuracy: Float = 5f) =
        Trip.onFix(Fix(lat, 15.0, kmh, null, null, accuracy, clock.now + shift, clock.now))

    /** Jízda na sever: [m] metrů za sekundu po dobu [s] sekund. */
    private fun drive(s: Int, m: Double = 22.24) = repeat(s) {
        clock.add(1000); lat += m / 111_195.0
        Engine.onSpeed((m * 3.6).toFloat()); fix((m * 3.6).toFloat())
    }

    @Test fun `jizda od startu do vypnuti`() {
        Trip.init(context)
        Engine.init(context)
        assertTrue("zapnuté rádio = jízda", Engine.state.value.running && trip.active)

        fix(0f); drive(10)
        assertEquals("běžná jízda", 222.4, trip.distanceM, 2.0)

        // Tunel: 4 minuty bez polohy, na výjezdu nejdřív nepřesná.
        val before = trip.distanceM
        clock.add(240_000); lat += 0.05; fix(80f, 60f)
        assertEquals(before, trip.distanceM, 0.0)
        clock.add(10_000); fix(80f)
        assertEquals("tunel se doplní", 5560.0, trip.distanceM - before, 10.0)

        // Stání a nesmyslný skok polohy.
        val stand = trip.distanceM
        clock.add(100_000); lat += 0.0003; fix(0f)
        assertEquals("stání se nepočítá", stand, trip.distanceM, 0.0)
        val home = lat
        clock.add(60_000); lat = 51.5; fix(80f)
        assertEquals("skok o 160 km se nepočítá", stand, trip.distanceM, 0.0)
        clock.add(60_000); lat = home; fix(0f)
        assertEquals(stand, trip.distanceM, 0.0)

        // Rádio si srovná hodiny o dva roky: jízda běží dál a délka zůstane rozumná.
        val length = clock.now + shift - trip.startedAt
        shift += 2 * 365 * 86_400_000L
        clock.add(1000); fix(0f)
        assertTrue(trip.active)
        assertEquals(length + 1000.0, (clock.now + shift - trip.startedAt).toDouble(), 1.0)
        shift -= 2 * 365 * 86_400_000L
        clock.add(1000); fix(0f)

        // OBD: ECU za jízdy zmlkne, jízda pokračuje; až když auto stojí, je to vypnutý motor.
        Engine.onObdRpm(900)
        assertEquals("otáčky z OBD", Engine.state.value.source)
        repeat(20) { drive(1); Engine.onObdRpm(null) }
        assertTrue("jedoucí auto nemá vypnutý motor", Engine.state.value.running)
        Engine.onObdRpm(1500)
        Engine.onSpeed(0f)
        repeat(10) { clock.add(1000); Engine.onObdRpm(null) }
        assertFalse("stojí a ECU mlčí = konec", Engine.state.value.running)
        assertFalse(trip.active)
        assertEquals(1, DriveLog.entries.value.size)
        assertTrue(DriveLog.entries.value[0].distanceM > 5700)

        // Po odpojení OBD jeden skok GPS jízdu nezačne, souvislá jízda ano.
        Engine.onObdDisconnected()
        assertFalse(Engine.state.value.running)
        Engine.onSpeed(60f)
        assertFalse(Engine.state.value.running)
        drive(7)
        assertTrue(Engine.state.value.running && trip.active)

        // Popojetí pod 100 m se do knihy nezapíše.
        Engine.onAcc(false, shuttingDown = true); Engine.onAcc(true)
        val drives = DriveLog.entries.value.size
        val today = trip.drives
        fix(5f); drive(3, 5.0)
        Engine.onAcc(false, shuttingDown = true)
        assertEquals(drives, DriveLog.entries.value.size)
        assertEquals(today - 1, trip.drives)
    }
}

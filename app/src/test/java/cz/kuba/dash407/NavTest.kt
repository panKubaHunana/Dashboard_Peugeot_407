package cz.kuba.dash407

import cz.kuba.dash407.data.Fix
import cz.kuba.dash407.nav.LatLon
import cz.kuba.dash407.nav.Maneuver
import cz.kuba.dash407.nav.NavEngine
import cz.kuba.dash407.nav.NavRoute
import cz.kuba.dash407.nav.Place
import cz.kuba.dash407.nav.Valhalla
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Navigace krok za krokem nad smyšlenou trasou 2 km na sever a 1 km na východ (bez internetu). */
class NavTest : AndroidTest() {
    private val clock = FakeClock()
    private val dest = Place("Cíl", lat = 50.018, lon = 15.014)
    private val route = NavRoute(
        dest, listOf(LatLon(50.0, 15.0), LatLon(50.009, 15.0), LatLon(50.018, 15.0), LatLon(50.018, 15.007), LatLon(50.018, 15.014)),
        listOf(man(1, "Vyjeď", 0), man(10, "Odboč vpravo", 2), man(4, "Cíl", 4)), 3000.0, 180.0
    )

    private fun man(type: Int, text: String, at: Int) = Maneuver(type, text, null, null, null, null, at, 100.0, 0)
    private fun fix(lat: Double, lon: Double) { clock.add(1000); NavEngine.onFix(Fix(lat, lon, 50f, null, null, 5f, clock.now)) }
    private fun call(name: String, vararg a: Any) =
        NavEngine.javaClass.declaredMethods.first { it.name == name }.apply { isAccessible = true }.invoke(NavEngine, *a)
    private val state get() = NavEngine.state.value

    @Test fun `cela cesta`() {
        call("begin", route, true)
        fix(50.001, 15.0)
        assertEquals("Odboč vpravo", state.next!!.instruction)
        assertEquals(1890.0, state.distToNextM, 20.0)
        assertEquals(2890.0, state.remainingM, 30.0)
        fix(50.018, 15.003)
        assertEquals("Cíl", state.next!!.instruction)
        assertTrue(state.remainingS in 30..60)

        // Sjetí z trasy: přepočet až po třech polohách a nezdar se přizná.
        fix(50.025, 15.005); fix(50.026, 15.005)
        assertFalse(state.rerouting)
        fix(50.027, 15.005)
        assertTrue(state.rerouting)
        call("rerouteFailed", "Bez internetu")
        assertEquals("Bez internetu", state.error)
        fix(50.028, 15.005)
        assertEquals("chyba zůstane vidět", "Bez internetu", state.error)
        repeat(8) { fix(50.028, 15.005) }
        assertFalse("další pokus až po delší době", state.rerouting)
        repeat(20) { fix(50.028, 15.005) }
        assertTrue(state.rerouting)
        call("rerouteFailed", "Bez internetu")
        fix(50.018, 15.005)
        assertNull("po návratu na trasu chyba zmizí", state.error)

        fix(50.018, 15.0139)
        assertTrue(state.arrived)

        // Ukončení během přepočtu: navigace se sama znovu nezapne.
        call("load", Fix(50.0, 15.0, 0f, null, null, 5f, clock.now), dest, false)
        NavEngine.stop()
        repeat(20) { Thread.sleep(50); shadowOf(android.os.Looper.getMainLooper()).idle() }
        assertFalse(state.active)
        assertNull(state.route)
    }

    @Test fun `trasa ze serveru a texty vzdalenosti`() {
        val p = Valhalla.decode("_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0].lat, 1e-6); assertEquals(-120.2, p[0].lon, 1e-6)
        assertEquals("300 metrů", NavEngine.spokenDistance(310.0))
        assertEquals("1,5 kilometru", NavEngine.spokenDistance(1500.0))
        assertEquals("2 kilometry", NavEngine.spokenDistance(2000.0))
        assertEquals("5 kilometrů", NavEngine.spokenDistance(5000.0))
        assertNotNull(NavEngine.shownDistance(12_000.0))
    }
}

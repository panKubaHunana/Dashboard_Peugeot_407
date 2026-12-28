package cz.kuba.dash407

import cz.kuba.dash407.data.FuelStops
import cz.kuba.dash407.data.Station
import cz.kuba.dash407.data.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Zastavení u pumpy → nabídka zápisu tankování. */
class InCarFuelTest : InCar() {
    @Test fun `tankovani se nabidne po minute u pumpy`() {
        startGps()
        // Seznam stanic místo stažení z internetu; stanice je smyšlená.
        val lat = 50.1; val lon = 15.6
        fun set(name: String, v: Any) = FuelStops.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(FuelStops, v)
        set("stations", listOf(Station("x", "Pumpa", lat, lon))); set("areaLat", lat); set("areaLon", lon); set("areaLoaded", true)
        fun at(meters: Double, kmh: Float, s: Int) = repeat(s) { pass(1000); location(lat + meters / 111_195, lon, kmh); Thread.sleep(3) }
        at(500.0, 50f, 5)
        at(20.0, 0f, 40); Thread.sleep(100)
        assertNull(FuelStops.prompt.value)
        at(20.0, 0f, 30)
        assertTrue(waitFor(2000) { FuelStops.prompt.value != null })
        assertEquals("Pumpa", FuelStops.prompt.value!!.station.name)
        at(60.0, 30f, 2)
        assertTrue("při rozjezdu okno zmizí", waitFor(2000) { FuelStops.prompt.value == null })
        FuelStops.saved()
        at(500.0, 50f, 5); at(500.0, 0f, 90); Thread.sleep(100)
        assertNull("jinde se nic nenabízí", FuelStops.prompt.value)
        assertTrue(Trip.state.value.active)
    }
}

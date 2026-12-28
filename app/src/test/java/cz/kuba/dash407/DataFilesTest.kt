package cz.kuba.dash407

import cz.kuba.dash407.data.DriveTracks
import cz.kuba.dash407.data.FuelLog
import cz.kuba.dash407.data.Odometer
import cz.kuba.dash407.data.Refuel
import cz.kuba.dash407.data.SafeFile
import cz.kuba.dash407.data.ServiceBook
import cz.kuba.dash407.data.ServiceKind
import cz.kuba.dash407.data.Updater
import java.io.File
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ukládání dat: nic se nesmí ztratit kvůli vypnutí rádia ani jednomu vadnému záznamu. */
class DataFilesTest : AndroidTest() {
    private fun file(name: String) = File(context.filesDir, name)

    @Test fun `zapis je cely nebo zadny`() {
        val f = file("a.json")
        SafeFile.write(f, "1")
        SafeFile.write(f, "2")
        assertEquals("2", f.readText())
        assertFalse(file("a.json.tmp").exists())
        SafeFile.frozen = true
        try { SafeFile.write(f, "3") } finally { SafeFile.frozen = false }
        assertEquals("během obnovy se nezapisuje", "2", f.readText())
    }

    @Test fun `zapis na pozadi ulozi posledni stav`() {
        val f = file("b.json")
        var text = ""
        for (i in 1..50) { text = "$i"; SafeFile.writeLater(f) { text } }
        SafeFile.flush()
        assertEquals("50", f.readText())
    }

    @Test fun `poskozeny soubor se odlozi a neprepise`() {
        val f = file("c.json").apply { writeText("[{\"id\":1") }
        assertNull(SafeFile.load(f) { JSONArray(it) })
        assertEquals("[{\"id\":1", file("c.json.poskozeny").readText())
        file("d.json").writeText("[{")
        file("d.json.tmp").writeText("[1,2]")
        assertEquals(2, SafeFile.load(file("d.json")) { JSONArray(it) }!!.length())
    }

    @Test fun `jeden vadny zaznam nezahodi ostatni`() {
        val f = file("e.json").apply { writeText("[{\"id\":1},{\"x\":1},{\"id\":3}]") }
        assertEquals(listOf(1, 3), SafeFile.records(f, JSONArray(f.readText())) { it.getInt("id") })
        assertTrue(file("e.json.poskozeny").exists())
    }

    @Test fun `kniha tankovani, tachometr a servisni knizka`() {
        FuelLog.init(context)
        ServiceBook.init(context)
        assertNull("bez údajů se nic netvrdí", Odometer.km())
        FuelLog.add(200_000, 50.0, 1800.0, true)
        assertEquals(200_000, Odometer.km())
        assertNull(Odometer.jump(201_000))
        assertEquals(1_800_000, Odometer.jump(2_000_000))
        assertEquals(-180_000, Odometer.jump(20_000))
        Thread.sleep(5)
        ServiceBook.add(ServiceKind.OIL, LocalDate.now().minusYears(1), 185_000, null, "zpětně")
        assertEquals("zpětně dopsaný servis tachometr nemění", 200_000, Odometer.km())
        Thread.sleep(5)
        ServiceBook.setOdometer(200_500)
        assertEquals(200_500, Odometer.km())

        // Po novém spuštění rádia zůstane všechno stejné, i bez uloženého odhadu.
        SafeFile.flush()
        assertEquals(1, JSONArray(file("tankovani.json").readText()).length())
        val book = JSONObject(file("servisni_knizka.json").readText())
        assertEquals(1, book.getJSONArray("entries").length())
        cz.kuba.dash407.data.Prefs.shared().edit().remove("odometer_v1").commit()
        @Suppress("UNCHECKED_CAST")
        (Odometer.javaClass.getDeclaredField("_ref").apply { isAccessible = true }.get(Odometer)
            as kotlinx.coroutines.flow.MutableStateFlow<Any?>).value = null
        assertEquals("platí nejnovější údaj, ne nejvyšší", 200_500, Odometer.km())
    }

    @Test fun `spotreba mezi plnymi nadrzemi`() {
        fun r(id: Long, km: Int, l: Double, full: Boolean) = Refuel(id, id, km, l, 0.0, full)
        val list = listOf(r(4, 101_500, 45.0, true), r(3, 101_000, 20.0, false), r(2, 100_500, 30.0, true), r(1, 100_000, 60.0, true))
        val c = FuelLog.consumptions(list)
        assertEquals(6.0, c[2L]!!, 0.001)
        assertEquals("litry z částečného tankování se počítají", 6.5, c[4L]!!, 0.001)
        assertNull(c[3L])
        assertEquals(1500, FuelLog.stats(list).trackedKm)
    }

    @Test fun `useknuta posledni souradnice se nepouzije`() {
        DriveTracks.init(context)
        file("trasy").mkdirs()
        file("trasy/7.txt").writeText("50.200001,15.800001\n50.200002,15.800002\n50.200003,15.8")
        assertEquals(2, DriveTracks.load(7).size)
        assertTrue(DriveTracks.load(8).isEmpty())
    }

    @Test fun `porovnani verzi`() {
        assertTrue(Updater.isNewer("7.0", "6.6.1"))
        assertTrue(Updater.isNewer("6.10", "6.9.9"))
        assertFalse(Updater.isNewer("7.0", "7.0.0"))
        assertFalse(Updater.isNewer("6.6.1", "7.0"))
    }
}

package cz.kuba.dash407

import cz.kuba.dash407.data.Appearance
import cz.kuba.dash407.data.AppearanceStore
import cz.kuba.dash407.data.Prefs
import cz.kuba.dash407.home.Cell
import cz.kuba.dash407.home.LayoutStore
import cz.kuba.dash407.home.Slot
import cz.kuba.dash407.home.WidgetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Rozložení ploch a vzhled přežijí restart rádia. */
class LayoutTest : AndroidTest() {
    private fun restart() {
        forget(LayoutStore, "loaded" to false); LayoutStore.init()
        forget(AppearanceStore, "loaded" to false); AppearanceStore.init()
    }

    @Before fun start() = restart()

    @Test fun `vychozi plochy maji zname widgety uvnitr mrizky a bez prekryvu`() {
        for (p in LayoutStore.defaults()) for (c in p.cells) {
            assertNotNull(c.type, WidgetType.of(c.type))
            assertTrue("$c", c.x >= 0 && c.y >= 0 && c.x + c.w <= LayoutStore.COLS && c.y + c.h <= LayoutStore.ROWS)
            assertTrue("$c se překrývá", LayoutStore.fits(p.cells.filter { it.id != c.id }, c))
        }
    }

    @Test fun `prvni vlastni upravy po restartu zustanou`() {
        val cells = listOf(Cell("a", WidgetType.CLOCK.name, 1, 2, 8, 4))
        LayoutStore.setCells(Slot.CENTER, cells)
        AppearanceStore.update { it.copy(corner = 20, mapStyle = "osm", animations = true) }
        repeat(2) {
            restart()
            assertEquals(cells, LayoutStore.page(Slot.CENTER).cells)
            assertEquals(20, AppearanceStore.state.value.corner)
            assertEquals("osm", AppearanceStore.state.value.mapStyle)
            assertTrue(AppearanceStore.state.value.animations)
        }
    }

    @Test fun `odstraneny widget se nahradi`() {
        LayoutStore.setCells(Slot.CENTER, listOf(Cell("a", "SPEED", 0, 0, 8, 8)))
        restart()
        assertEquals(WidgetType.SPEED_GAUGE.name, LayoutStore.page(Slot.CENTER).cells.single().type)
    }

    @Test fun `poskozene rozlozeni aplikaci neshodi a zustane stranou`() {
        Prefs.shared().edit().putString("layout_v1", "[{\"slot\":\"CEN").putString("appearance_v1", "{").commit()
        restart()
        assertEquals(LayoutStore.defaults().size, LayoutStore.pages.value.size)
        assertEquals("[{\"slot\":\"CEN", Prefs.shared().getString("layout_v1_poskozene", null))
        assertEquals(Appearance().accent, AppearanceStore.state.value.accent)
    }

    @Test fun `zmena poctu radku widgety neposune mimo plochu`() {
        val rows = LayoutStore.ROWS
        for (r in listOf(27, 40, rows)) {
            LayoutStore.setRows(r)
            for (p in LayoutStore.pages.value) for (c in p.cells) assertTrue("$c při $r", c.y + c.h <= r && c.h >= 1)
        }
    }
}

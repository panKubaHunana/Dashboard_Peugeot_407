package cz.kuba.dash407.home
import org.junit.Test
import org.junit.Assert.*
class ReferenceLayoutTest {
    @Test fun presetIsInsideAndNonOverlapping() {
        val cells = LayoutStore.referenceCells()
        assertEquals(5, cells.size)
        assertEquals(5, cells.map { it.type }.toSet().size)
        for (c in cells) assertTrue("Widget ${c.type}", LayoutStore.fits(cells, c))
    }
}

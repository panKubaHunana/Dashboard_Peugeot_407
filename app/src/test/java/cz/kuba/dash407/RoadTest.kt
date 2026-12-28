package cz.kuba.dash407

import cz.kuba.dash407.data.Fix
import cz.kuba.dash407.data.LimitState
import cz.kuba.dash407.data.RoadMap
import cz.kuba.dash407.data.RoadMatcher
import cz.kuba.dash407.data.RoadZone
import cz.kuba.dash407.data.SpeedLimit
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Offline mapa silnic, která je opravdu v aplikaci, a stárnutí povolené rychlosti. */
class RoadTest : AndroidTest() {
    private val map by lazy {
        val f = RandomAccessFile(File("src/main/assets/silnice.bin"), "r")
        RoadMap { at, n -> ByteArray(n).also { f.seek(at.toLong()); f.readFully(it) } }
    }

    private fun fix(lat: Double, lon: Double, bearing: Float?, t: Long = 0) = Fix(lat, lon, 60f, bearing, null, 5f, t)

    @Test fun `kazda silnice z mapy se najde podle vlastni polohy`() {
        val places = listOf(50.2092 to 15.8328, 50.0755 to 14.4378, 49.1951 to 16.6068, 49.2 to 15.88)
        for ((lat, lon) in places) {
            val roads = map.around(lat, lon)
            assertTrue("žádné silnice u $lat $lon", roads.size > 50)
            for (r in roads.filter { it.points.size >= 6 }.take(200)) {
                val f = fix((r.points[2] + r.points[4]) / 2e5, (r.points[3] + r.points[5]) / 2e5, null)
                assertNotNull(RoadMatcher().match(f, roads))
            }
        }
    }

    @Test fun `mimo mapu silnice neni`() {
        assertNull(RoadMatcher().match(fix(52.5, 13.4, null), map.around(52.5, 13.4)))
    }

    @Test fun `odpoved serveru`() {
        fun way(tags: String) = """{"tags":{$tags},"geometry":[{"lat":50.0,"lon":15.0},{"lat":50.1,"lon":15.1}]}"""
        val roads = SpeedLimit.parse("""{"elements":[${way(""""highway":"primary","maxspeed":"70","ref":"35"""")},
            ${way(""""highway":"secondary","maxspeed":"CZ:urban"""")},${way(""""highway":"footway"""")},{"tags":{}}]}""")
        assertEquals(listOf(70, 50), roads.map { it.kmh })
        assertEquals(listOf(RoadZone.RURAL, RoadZone.TOWN), roads.map { it.zone })
        assertEquals("35", roads[0].name)
        assertTrue(SpeedLimit.parse("{}").isEmpty())
    }

    @Test fun `stary limit bez polohy zmizi`() {
        @Suppress("UNCHECKED_CAST")
        val state = SpeedLimit.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(SpeedLimit) as MutableStateFlow<LimitState>
        state.value = LimitState(50, "Ulice", true, 100_000, RoadZone.TOWN)
        SpeedLimit.expire(111_000)
        assertEquals(50, SpeedLimit.state.value.kmh)
        SpeedLimit.expire(113_000)
        assertNull(SpeedLimit.state.value.kmh)
        assertNull(SpeedLimit.state.value.zone)
    }
}

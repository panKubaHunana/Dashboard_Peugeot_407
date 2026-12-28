package cz.kuba.dash407

import androidx.compose.ui.graphics.Color
import cz.kuba.dash407.data.RoadZone
import cz.kuba.dash407.data.RoadZone.MOTORWAY
import cz.kuba.dash407.data.RoadZone.RURAL
import cz.kuba.dash407.data.RoadZone.TOWN
import cz.kuba.dash407.data.SpeedZone
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedZoneTest {
    private val neutral = Color(0xFF123456)

    private fun check(limit: Int?, zone: RoadZone?, green: Int, red: Int) {
        for (v in 0..220) {
            val want = if (v <= green) SpeedZone.Green else if (v < red) SpeedZone.Orange else SpeedZone.Red
            assertEquals("limit $limit, $zone, $v km/h", want, SpeedZone.color(v, limit, zone, neutral))
        }
    }

    @Test fun `presny limit`() {
        check(30, TOWN, 30, 34)
        check(50, TOWN, 50, 54)
        check(70, RURAL, 70, 79)
        check(80, RURAL, 80, 89)
        check(90, RURAL, 90, 99)
        check(80, MOTORWAY, 80, 95)
        check(130, MOTORWAY, 130, 145)
    }

    @Test fun `bez znacky plati obvykly limit silnice`() {
        check(null, TOWN, 50, 54)
        check(null, RURAL, 90, 99)
        check(null, MOTORWAY, 130, 145)
    }

    @Test fun `neznama silnice nebo rychlost zustane neutralni`() {
        assertEquals(neutral, SpeedZone.color(120, null, null, neutral))
        assertEquals(neutral, SpeedZone.color(null, 50, TOWN, neutral))
    }

    @Test fun `typ silnice z OSM`() {
        assertEquals(MOTORWAY, RoadZone.of(80, "motorway"))
        assertEquals(TOWN, RoadZone.of(50, "secondary"))
        assertEquals(RURAL, RoadZone.of(70, "secondary"))
        assertEquals(TOWN, RoadZone.of(null, "residential"))
        assertEquals(null, RoadZone.of(null, "footway"))
    }
}

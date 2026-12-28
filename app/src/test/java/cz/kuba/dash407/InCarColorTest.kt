package cz.kuba.dash407

import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Road
import cz.kuba.dash407.data.RoadMap
import cz.kuba.dash407.data.SpeedLimit
import cz.kuba.dash407.data.SpeedZone
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Poloha z Androidu → rychloměr, povolená rychlost z mapy a barva. */
class InCarColorTest : InCar() {
    /** Nejdelší rovný úsek silnice s daným limitem v okolí. */
    private fun straight(kmh: Int, lat: Double, lon: Double): Pair<Road, Int> {
        val f = RandomAccessFile(File("src/main/assets/silnice.bin"), "r")
        val map = RoadMap { at, n -> ByteArray(n).also { f.seek(at.toLong()); f.readFully(it) } }
        return map.around(lat, lon).filter { it.kmh == kmh }
            .flatMap { r -> (0 until r.points.size / 2 - 1).map { r to it } }
            .maxByOrNull { (r, i) -> Gps.distance(r.points[i * 2] / 1e5, r.points[i * 2 + 1] / 1e5, r.points[i * 2 + 2] / 1e5, r.points[i * 2 + 3] / 1e5) }!!
    }

    @Test fun `barva rychlomeru za jizdy a vypadek GPS`() {
        startGps()
        SpeedLimit.acquire()
        var tested = 0
        for ((limit, where) in listOf(50 to (50.2092 to 15.8328), 90 to (50.26 to 15.75), 130 to (50.17 to 15.70), 30 to (50.2092 to 15.8328))) {
            val (road, i) = straight(limit, where.first, where.second)
            val p = road.points
            for ((over, color) in listOf(0 to SpeedZone.Green, 2 to SpeedZone.Orange, 20 to SpeedZone.Red)) {
                val v = limit + over
                for (step in 1..6) {
                    val t = 0.3 + step * 0.05
                    pass(1000)
                    location((p[i * 2] + (p[i * 2 + 2] - p[i * 2]) * t) / 1e5, (p[i * 2 + 1] + (p[i * 2 + 3] - p[i * 2 + 1]) * t) / 1e5, v.toFloat())
                    waitFor(400) { SpeedLimit.state.value.at == SystemClock.elapsedRealtime() }
                }
                val s = SpeedLimit.state.value
                assertEquals("limit $limit", limit, s.kmh)
                assertEquals(v, Gps.speedKmh.value)
                assertEquals("$v km/h při limitu $limit", color, SpeedZone.color(Gps.speedKmh.value, s.kmh, s.zone, Color.White))
                tested++
            }
        }
        assertEquals(12, tested)

        // Poloha přestane chodit: rychlost do pár sekund zmizí, limit po chvíli taky.
        pass(6_000)
        assertNull("stará rychlost nesmí svítit", Gps.speedKmh.value)
        pass(10_000)
        assertNull(SpeedLimit.state.value.zone)
        // A hned se vrátí s další polohou.
        location(50.2, 15.8, 40f)
        assertEquals(40, Gps.speedKmh.value)
        SpeedLimit.release()
    }
}

package cz.kuba.dash407.data

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/** Kus silnice se stejným typem a rychlostí. Body jsou v 1e-5 stupně: lat, lon, lat, lon… */
class Road(val zone: RoadZone, val kmh: Int?, val name: String?, val points: IntArray)

/**
 * 6.0.4: offline mapa silnic ČR (assets/silnice.bin, vyrábí ji tools/roads_cz.py – tam je i popis formátu).
 * Čte jen buňky kolem auta (asi 7 × 7 km), v paměti drží posledních pár.
 */
class RoadMap(private val read: (offset: Int, length: Int) -> ByteArray) {
    private val rows: Int
    private val cols: Int
    private val index: IntArray
    private val dataStart: Int
    /** Datum mapových podkladů. */
    val date: String

    init {
        val h = little(read(0, HEADER))
        require(h.int == MAGIC) { "neznámý soubor mapy" }
        val year = h.short
        val month = h.get()
        date = "${h.get()}. $month. $year"
        rows = h.int
        cols = h.int
        val size = (rows * cols + 1) * 4
        index = IntArray(rows * cols + 1).also { little(read(HEADER, size)).asIntBuffer().get(it) }
        dataStart = HEADER + size
    }

    private val cache = object : LinkedHashMap<Int, List<Road>>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<Int, List<Road>>) = size > 18
    }

    fun around(lat: Double, lon: Double): List<Road> {
        val r = floor((lat - LAT0) * 1e5 / CELL_LAT).toInt()
        val c = floor((lon - LON0) * 1e5 / CELL_LON).toInt()
        val out = ArrayList<Road>()
        for (y in r - 1..r + 1) for (x in c - 1..c + 1) {
            if (y in 0 until rows && x in 0 until cols) out += cell(y, x)
        }
        return out
    }

    private fun cell(r: Int, c: Int): List<Road> {
        val i = r * cols + c
        cache[i]?.let { return it }
        val length = index[i + 1] - index[i]
        val roads = if (length == 0) emptyList() else decode(unpack(read(dataStart + index[i], length)), r, c)
        cache[i] = roads
        return roads
    }

    private fun unpack(b: ByteArray): ByteArray {
        val inflater = Inflater(true)
        try {
            inflater.setInput(b)
            val out = java.io.ByteArrayOutputStream(b.size * 3)
            val buf = ByteArray(16_384)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && inflater.needsInput()) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun decode(d: ByteArray, r: Int, c: Int): List<Road> {
        var i = 0
        fun varint(): Int {
            var v = 0
            var shift = 0
            while (true) {
                val b = d[i++].toInt()
                v = v or ((b and 127) shl shift)
                if (b >= 0) return v
                shift += 7
            }
        }
        fun signed(): Int = varint().let { (it ushr 1) xor -(it and 1) }
        val names = List(varint()) {
            val n = varint()
            String(d, i, n, Charsets.UTF_8).also { i += n }
        }
        val baseLat = Math.round(LAT0 * 1e5).toInt() + r * CELL_LAT
        val baseLon = Math.round(LON0 * 1e5).toInt() + c * CELL_LON
        return List(varint()) {
            val flags = d[i++].toInt()
            val kmh = d[i++].toInt() and 0xFF
            val name = varint()
            val p = IntArray(varint() * 2)
            var lat = baseLat
            var lon = baseLon
            for (k in p.indices step 2) {
                lat += signed()
                lon += signed()
                p[k] = lat
                p[k + 1] = lon
            }
            Road(RoadZone.values()[flags and 3], if (flags and 4 != 0) kmh else null, names.getOrNull(name - 1), p)
        }
    }

    private fun little(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)

    private companion object {
        const val MAGIC = 0x314C4953 // "SIL1"
        const val HEADER = 16
        const val LAT0 = 48.5
        const val LON0 = 12.05
        const val CELL_LAT = 2000
        const val CELL_LON = 3000
    }
}

/**
 * Přiřadí polohu z GPS k silnici. Nerozhoduje jen vzdálenost: silnice napříč směrem jízdy (křižovatka, nadjezd)
 * dostane přirážku a silnice, po které auto už jede, má přednost. Nový typ silnice platí, až ho potvrdí
 * dvě polohy po sobě, takže barva rychloměru na křižovatkách nebliká.
 */
class RoadMatcher {
    private var current: Road? = null
    private var waiting: Road? = null

    fun match(f: Fix, roads: List<Road>): Road? {
        val best = nearest(f, roads)
        val now = current
        if (best == null || now == null || sameRules(best, now)) {
            current = best
            waiting = null
        } else if (waiting?.let { sameRules(it, best) } == true) {
            current = best
            waiting = null
        } else {
            waiting = best
        }
        return current
    }

    private fun sameRules(a: Road, b: Road) = a.zone == b.zone && a.kmh == b.kmh

    private fun nearest(f: Fix, roads: List<Road>): Road? {
        val kLat = 1.112
        val kLon = 1.1132 * cos(Math.toRadians(f.lat))
        val lat = f.lat * 1e5
        val lon = f.lon * 1e5
        val reach = MAX_DISTANCE + (f.accuracy ?: 0f).coerceIn(0f, 25f)
        val moving = (f.speedKmh ?: 0f) > 7f
        var best: Road? = null
        var bestCost = Double.MAX_VALUE
        for (r in roads) {
            val p = r.points
            var y1 = (p[0] - lat) * kLat
            var x1 = (p[1] - lon) * kLon
            for (i in 2 until p.size step 2) {
                val y0 = y1
                val x0 = x1
                y1 = (p[i] - lat) * kLat
                x1 = (p[i + 1] - lon) * kLon
                if ((y0 > reach && y1 > reach) || (y0 < -reach && y1 < -reach) || (x0 > reach && x1 > reach) || (x0 < -reach && x1 < -reach)) continue
                val dy = y1 - y0
                val dx = x1 - x0
                val l2 = dx * dx + dy * dy
                val t = if (l2 == 0.0) 0.0 else (-(x0 * dx + y0 * dy) / l2).coerceIn(0.0, 1.0)
                val d = hypot(x0 + t * dx, y0 + t * dy)
                if (d > reach) continue
                var cost = d
                if (moving && f.bearing != null && l2 > 0.0) {
                    var turn = abs(Math.toDegrees(atan2(dx, dy)) - f.bearing) % 180.0
                    if (turn > 90) turn = 180 - turn
                    cost += turn / 90 * CROSSING
                }
                // Souběžné silnice: 120 km/h se nejezdí po místní ulici vedle dálnice.
                if ((f.speedKmh ?: 0f) > (r.kmh ?: r.zone.orangeFrom) + 40) cost += 10
                val now = current
                if (now != null && r.name != null && r.name == now.name) cost -= 6
                if (cost < bestCost) { bestCost = cost; best = r }
            }
        }
        return best
    }

    private companion object {
        const val MAX_DISTANCE = 30.0
        const val CROSSING = 35.0
    }
}

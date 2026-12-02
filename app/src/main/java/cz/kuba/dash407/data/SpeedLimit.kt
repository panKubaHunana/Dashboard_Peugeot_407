package cz.kuba.dash407.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/** Nejvyšší povolená rychlost a typ silnice, kde auto právě jede. */
data class LimitState(
    val kmh: Int? = null, val road: String? = null, val known: Boolean = false, val at: Long = 0L,
    /** Typ silnice pro barvu rychlosti; null = zatím neznámý. */
    val zone: RoadZone? = null,
    /** Proč typ silnice chybí (pro popisek pod rychloměrem). */
    val status: String? = null,
)

/**
 * Typ silnice (v obci / mimo obec / dálnice) z OpenStreetMap – nově BEZ dotazu za jízdy na každém kroku.
 *
 * Verze 3.1 se ptala serveru Overpass každých 8 s; přes mobilní data to často neprošlo
 * (přetížený server, výpadky signálu) a typ silnice zůstal „viset“ – proto třeba „dálnice“ i v obci.
 * Nejdřív se bere offline mapa ČR (OfflineRoads, soubor z GitHubu), mimo ČR / bez ní se
 * stáhne najednou celé okolí (čtverec cca 1 × 1 km: silnice s tvarem + zastavěná území),
 * uloží se do rádia (příště i bez internetu) a typ silnice se určuje přímo v rádiu při každé poloze GPS.
 * Dopředu se stahuje i sousední čtverec ve směru jízdy.
 *
 * Silnice = nejbližší k poloze (s přirážkou za jiný směr než jízda); obec = značka CZ:urban,
 * povolená rychlost ≤ 50, nebo auto je uvnitř zastavěného území. Typ se přepne až po 3 shodných
 * polohách za sebou, aby neblikal na křižovatkách a mostech.
 */
object SpeedLimit {
    private val _state = MutableStateFlow(LimitState(status = "čekám na GPS"))
    val state: StateFlow<LimitState> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var users = 0
    private var dir: File? = null

    // Čtverce mřížky: 0,01° šířky × 0,015° délky (u nás ~1,1 × 1,07 km).
    private const val CELL_LAT = 0.01
    private const val CELL_LON = 0.015
    private const val MARGIN = 0.0025 // přesah dotazu, aby silnice na okraji čtverce nechyběly
    private const val MAX_CELLS = 60
    private const val MAX_FILES = 500
    private const val MAX_AGE_MS = 60L * 86_400_000L

    private class Road(
        val highway: String, val kmh: Int?, val hint: String?, val name: String?,
        val lat: DoubleArray, val lon: DoubleArray,
        val minLat: Double, val maxLat: Double, val minLon: Double, val maxLon: Double,
    )
    private class Area(val lat: DoubleArray, val lon: DoubleArray, val minLat: Double, val maxLat: Double, val minLon: Double, val maxLon: Double)
    private class Cell(val roads: List<Road>, val areas: List<Area>)

    private val cells = object : LinkedHashMap<Long, Cell>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Cell>?) = size > MAX_CELLS
    }
    private val loading = HashSet<Long>()
    private val failedAt = HashMap<Long, Long>()
    private var lastError: String? = null

    private val SERVERS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )
    @Volatile private var server = 0

    private const val ROADS =
        "motorway|motorway_link|trunk|trunk_link|primary|primary_link|secondary|secondary_link|" +
            "tertiary|tertiary_link|unclassified|residential|living_street"
    private const val BUILT_UP = "residential|retail|commercial"

    // Ustálení typu silnice.
    private var candidate: RoadZone? = null
    private var candidateCount = 0

    fun init(context: Context) {
        if (dir != null) return
        dir = File(context.applicationContext.filesDir, "osm_ctverce").apply { mkdirs() }
        scope.launch { prune() }
    }

    @Synchronized fun acquire() { users++ }
    @Synchronized fun release() { users = (users - 1).coerceAtLeast(0) }

    private fun keyOf(lat: Double, lon: Double): Long {
        val y = floor(lat / CELL_LAT).toLong()
        val x = floor(lon / CELL_LON).toLong()
        return (y shl 32) or (x and 0xFFFFFFFFL)
    }

    private fun yOf(key: Long) = (key shr 32)
    private fun xOf(key: Long) = (key and 0xFFFFFFFFL).toInt().toLong()

    fun onFix(f: Fix) {
        if (users == 0) return
        if ((f.accuracy ?: 0f) > 80f) return
        val key = keyOf(f.lat, f.lon)
        ensure(key)
        // Dopředu: sousední čtverec ve směru jízdy, když je okraj blíž než ~300 m.
        val speed = f.speedKmh ?: 0f
        val bearing = f.bearing
        if (bearing != null && speed > 15f) {
            val rad = Math.toRadians(bearing.toDouble())
            val aheadLat = f.lat + cos(rad) * 0.003
            val aheadLon = f.lon + kotlin.math.sin(rad) * 0.0045
            val ahead = keyOf(aheadLat, aheadLon)
            if (ahead != key) ensure(ahead)
        }
        val cell = synchronized(cells) { cells[key] }
        if (cell == null) {
            // Data okolí zatím nejsou: poslední typ silnice platí nejvýš 2 min, pak „neznámý“.
            val st = _state.value
            val now = System.currentTimeMillis()
            val why = lastError ?: "stahuji mapu okolí"
            if (st.zone != null && now - st.at <= 120_000) return
            if (st.zone != null || st.status != why) _state.value = LimitState(at = st.at, status = why)
            return
        }
        match(cell, f)
    }

    private fun match(cell: Cell, f: Fix) {
        val kLat = 111_320.0
        val kLon = 111_320.0 * cos(Math.toRadians(f.lat))
        val pad = 0.0006 // ~60 m
        var best: Road? = null
        var bestScore = Double.MAX_VALUE
        for (r in cell.roads) {
            if (f.lat < r.minLat - pad || f.lat > r.maxLat + pad || f.lon < r.minLon - pad * 1.5 || f.lon > r.maxLon + pad * 1.5) continue
            val s = score(r, f, kLat, kLon)
            if (s < bestScore) { bestScore = s; best = r }
        }
        // Zastavěné území: uvnitř, nebo do 35 m od okraje – v OSM bývá silnice obcí mezi dvěma
        // plochami bydlení, ne uvnitř nich.
        var builtUp = false
        val near = 0.0004
        for (a in cell.areas) {
            if (f.lat < a.minLat - near || f.lat > a.maxLat + near || f.lon < a.minLon - near * 1.5 || f.lon > a.maxLon + near * 1.5) continue
            if (inside(a, f.lat, f.lon) || edgeDistance(a, f.lat, f.lon, kLat, kLon) < 35.0) { builtUp = true; break }
        }
        val road = if (bestScore <= 45.0) best else null
        // Hustá síť ulic (aspoň 4 další silnice do 120 m, bez dálnic) = obec, i když v mapě chybí
        // zastavěné území (centra měst, průtahy vesnicí).
        if (!builtUp && road != null) {
            var others = 0
            val pad2 = 0.0011
            for (r in cell.roads) {
                if (r === road || r.highway.startsWith("motorway") || r.highway.startsWith("trunk")) continue
                if (f.lat < r.minLat - pad2 || f.lat > r.maxLat + pad2 || f.lon < r.minLon - pad2 * 1.5 || f.lon > r.maxLon + pad2 * 1.5) continue
                if (distance(r, f, kLat, kLon) < 120.0 && ++others >= 4) { builtUp = true; break }
            }
        }
        val now = System.currentTimeMillis()
        val zone = if (road != null) RoadZone.of(road.kmh, road.highway, road.hint, builtUp)
            else if (builtUp) RoadZone.TOWN else null
        // Ustálení: přepnout až po 3 shodných polohách (u neznámého typu nechat poslední).
        val cur = _state.value.zone
        val shown = when {
            zone == null -> cur
            zone == cur -> { candidate = null; candidateCount = 0; cur }
            zone == candidate -> { candidateCount++; if (candidateCount >= 3 || cur == null) zone else cur }
            else -> { candidate = zone; candidateCount = 1; if (cur == null) zone else cur }
        }
        _state.value = LimitState(
            road?.kmh, road?.name, road?.kmh != null, now, shown,
            if (shown == null) "silnice nenalezena" else null
        )
    }

    private fun distance(r: Road, f: Fix, kLat: Double, kLon: Double): Double {
        var best = Double.MAX_VALUE
        for (i in 0 until r.lat.size - 1) {
            val ax = (r.lon[i] - f.lon) * kLon
            val ay = (r.lat[i] - f.lat) * kLat
            val dx = (r.lon[i + 1] - f.lon) * kLon - ax
            val dy = (r.lat[i + 1] - f.lat) * kLat - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val d = sqrt((ax + t * dx) * (ax + t * dx) + (ay + t * dy) * (ay + t * dy))
            if (d < best) best = d
        }
        return best
    }

    private fun score(r: Road, f: Fix, kLat: Double, kLon: Double): Double {
        var best = Double.MAX_VALUE
        var heading: Double? = null
        for (i in 0 until r.lat.size - 1) {
            val ax = (r.lon[i] - f.lon) * kLon
            val ay = (r.lat[i] - f.lat) * kLat
            val bx = (r.lon[i + 1] - f.lon) * kLon
            val by = (r.lat[i + 1] - f.lat) * kLat
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val px = ax + t * dx
            val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) {
                best = d
                heading = if (len2 > 0) Math.toDegrees(Math.atan2(dx, dy)) else null
            }
        }
        val bearing = f.bearing
        if (bearing != null && (f.speedKmh ?: 0f) > 10f && heading != null) {
            var diff = abs(bearing - heading) % 180.0
            if (diff > 90) diff = 180 - diff
            // Silnice napříč směrem jízdy (křižovatka, most nad dálnicí) je méně pravděpodobná.
            best += diff / 90.0 * 25.0
        }
        return best
    }

    private fun edgeDistance(a: Area, lat: Double, lon: Double, kLat: Double, kLon: Double): Double {
        var best = Double.MAX_VALUE
        for (i in 0 until a.lat.size - 1) {
            val ax = (a.lon[i] - lon) * kLon
            val ay = (a.lat[i] - lat) * kLat
            val dx = (a.lon[i + 1] - lon) * kLon - ax
            val dy = (a.lat[i + 1] - lat) * kLat - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val px = ax + t * dx
            val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) best = d
        }
        return best
    }

    /** Bod v mnohoúhelníku (paprsková metoda). */
    private fun inside(a: Area, lat: Double, lon: Double): Boolean {
        var c = false
        var j = a.lat.size - 1
        for (i in a.lat.indices) {
            if ((a.lat[i] > lat) != (a.lat[j] > lat) &&
                lon < (a.lon[j] - a.lon[i]) * (lat - a.lat[i]) / (a.lat[j] - a.lat[i]) + a.lon[i]
            ) c = !c
            j = i
        }
        return c
    }

    // ---- Stahování a mezipaměť ----

    private fun ensure(key: Long) {
        synchronized(cells) {
            if (cells.containsKey(key) || key in loading) return
            val failed = failedAt[key]
            if (failed != null && System.currentTimeMillis() - failed < 15_000) return
            loading.add(key)
        }
        scope.launch {
            try {
                val cell = offline(key) ?: readDisk(key) ?: download(key)
                synchronized(cells) { cells[key] = cell; failedAt.remove(key) }
                lastError = null
            } catch (e: Exception) {
                synchronized(cells) { failedAt[key] = System.currentTimeMillis() }
                lastError = if (e is HttpError) "mapový server přetížen" else "bez internetu"
                server = (server + 1) % SERVERS.size
            } finally {
                synchronized(cells) { loading.remove(key) }
            }
        }
    }

    /** Čtverec z offline mapy ČR (prázdný čtverec = žádná silnice); mimo ČR / bez mapy null. */
    private fun offline(key: Long): Cell? {
        val lat = (yOf(key) + 0.5) * CELL_LAT
        val lon = (xOf(key) + 0.5) * CELL_LON
        if (!OfflineRoads.covers(lat, lon)) return null
        val text = OfflineRoads.cell("${yOf(key)}_${xOf(key)}") ?: return Cell(emptyList(), emptyList())
        return parse(JSONObject(text))
    }

    /** Po stažení / smazání offline mapy načíst čtverce znovu. */
    fun clearCache() {
        synchronized(cells) { cells.clear(); failedAt.clear() }
    }

    private fun file(key: Long) = dir?.let { File(it, "${yOf(key)}_${xOf(key)}.json") }

    private fun readDisk(key: Long): Cell? {
        val f = file(key) ?: return null
        if (!f.exists()) return null
        if (System.currentTimeMillis() - f.lastModified() > MAX_AGE_MS) return null
        return try { parse(JSONObject(f.readText())) } catch (e: Exception) { f.delete(); null }
    }

    private fun download(key: Long): Cell {
        val s = yOf(key) * CELL_LAT - MARGIN
        val w = xOf(key) * CELL_LON - MARGIN * 1.5
        val n = (yOf(key) + 1) * CELL_LAT + MARGIN
        val e = (xOf(key) + 1) * CELL_LON + MARGIN * 1.5
        val bb = "%.5f,%.5f,%.5f,%.5f".format(java.util.Locale.US, s, w, n, e)
        val q = "[out:json][timeout:25];" +
            "way[\"highway\"~\"^($ROADS)$\"]($bb);out tags geom;" +
            "(way[\"landuse\"~\"^($BUILT_UP)$\"]($bb);rel[\"landuse\"~\"^($BUILT_UP)$\"]($bb););out tags geom;"
        val text = Net.postForm(SERVERS[server], "data=" + URLEncoder.encode(q, "UTF-8"), timeoutMs = 30_000)
        val compact = compact(JSONObject(text))
        val cell = parse(compact)
        file(key)?.let { f ->
            try {
                val tmp = File(f.path + ".tmp")
                tmp.writeText(compact.toString())
                tmp.renameTo(f)
            } catch (ex: Exception) { }
        }
        return cell
    }

    /** Odpověď Overpass → úsporný tvar pro disk: silnice s pár značkami a obrysy zastavěných území. */
    private fun compact(o: JSONObject): JSONObject {
        val roads = JSONArray()
        val areas = JSONArray()
        val el = o.optJSONArray("elements") ?: JSONArray()
        fun pts(g: JSONArray?): JSONArray? {
            if (g == null || g.length() < 2) return null
            val a = JSONArray()
            for (i in 0 until g.length()) {
                val p = g.optJSONObject(i) ?: continue
                a.put(Math.round(p.optDouble("lat") * 1e6)).put(Math.round(p.optDouble("lon") * 1e6))
            }
            return a
        }
        for (i in 0 until el.length()) {
            val e = el.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: JSONObject()
            if (tags.has("highway")) {
                val p = pts(e.optJSONArray("geometry")) ?: continue
                val hint = sequenceOf("maxspeed:type", "zone:traffic", "zone:maxspeed", "source:maxspeed")
                    .map { tags.optString(it) }.firstOrNull { it.isNotBlank() }
                roads.put(
                    JSONObject().put("h", tags.optString("highway")).put("m", tags.optString("maxspeed"))
                        .put("t", hint ?: "").put("n", tags.optString("ref").ifBlank { tags.optString("name") }).put("p", p)
                )
            } else if (tags.has("landuse")) {
                if (e.optString("type") == "relation") {
                    val mem = e.optJSONArray("members") ?: continue
                    for (k in 0 until mem.length()) {
                        val m = mem.optJSONObject(k) ?: continue
                        if (m.optString("role") != "outer") continue
                        pts(m.optJSONArray("geometry"))?.let { areas.put(it) }
                    }
                } else pts(e.optJSONArray("geometry"))?.let { areas.put(it) }
            }
        }
        return JSONObject().put("v", 1).put("roads", roads).put("areas", areas)
    }

    private fun parse(o: JSONObject): Cell {
        // v1 = souřadnice celé (mezipaměť ze serveru), v2 = rozdíly od předchozího bodu (offline mapa ČR).
        val delta = o.optInt("v", 1) >= 2
        fun arr(p: JSONArray): Pair<DoubleArray, DoubleArray> {
            val n = p.length() / 2
            val la = DoubleArray(n)
            val lo = DoubleArray(n)
            var a = 0L
            var b = 0L
            for (i in 0 until n) {
                val x = p.getLong(i * 2)
                val y = p.getLong(i * 2 + 1)
                if (delta && i > 0) { a += x; b += y } else { a = x; b = y }
                la[i] = a / 1e6
                lo[i] = b / 1e6
            }
            return la to lo
        }
        val roads = ArrayList<Road>()
        val ra = o.optJSONArray("roads") ?: JSONArray()
        for (i in 0 until ra.length()) {
            val r = ra.getJSONObject(i)
            val (la, lo) = arr(r.getJSONArray("p"))
            if (la.size < 2) continue
            roads.add(
                Road(
                    r.optString("h"), parse(r.optString("m")), r.optString("t").ifBlank { null }, r.optString("n").ifBlank { null },
                    la, lo, la.min(), la.max(), lo.min(), lo.max()
                )
            )
        }
        val areas = ArrayList<Area>()
        val aa = o.optJSONArray("areas") ?: JSONArray()
        for (i in 0 until aa.length()) {
            val (la, lo) = arr(aa.getJSONArray(i))
            if (la.size < 3) continue
            areas.add(Area(la, lo, la.min(), la.max(), lo.min(), lo.max()))
        }
        return Cell(roads, areas)
    }

    private fun prune() {
        val files = dir?.listFiles() ?: return
        val now = System.currentTimeMillis()
        files.filter { now - it.lastModified() > MAX_AGE_MS || it.name.endsWith(".tmp") }.forEach { it.delete() }
        val left = dir?.listFiles()?.sortedBy { it.lastModified() } ?: return
        if (left.size > MAX_FILES) left.take(left.size - MAX_FILES).forEach { it.delete() }
    }

    /** Hodnota maxspeed z OSM: číslo, nebo zkratka typu CZ:urban. */
    private fun parse(raw: String): Int? {
        if (raw.isBlank()) return null
        raw.trim().takeWhile { it.isDigit() }.toIntOrNull()?.let {
            return if (raw.contains("mph")) (it * 1.609).toInt() else it
        }
        return when (raw.lowercase()) {
            "cz:urban", "sk:urban", "de:urban", "at:urban", "pl:urban" -> 50
            "cz:rural", "sk:rural", "pl:rural" -> 90
            "de:rural", "at:rural" -> 100
            "cz:trunk" -> 110
            "cz:motorway", "sk:motorway", "at:motorway" -> 130
            "cz:living_street", "sk:living_street", "de:living_street" -> 20
            "walk" -> 10
            else -> null
        }
    }
}

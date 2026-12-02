package cz.kuba.dash407.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** Nejvyšší povolená rychlost na silnici, kde auto jede (OpenStreetMap, služba Overpass). */
data class LimitState(
    val kmh: Int? = null, val road: String? = null, val known: Boolean = false, val at: Long = 0L,
    /** Typ silnice pro barvu rychlosti; když ho OSM neurčí, drží se poslední známý. */
    val zone: RoadZone? = null,
)

/**
 * Povolená rychlost a typ silnice (v obci / mimo obec / dálnice) z OSM.
 *
 * Silnice se vybírá podle skutečné vzdálenosti od polohy a směru jízdy (ne první nalezená),
 * obec se pozná i u silnic bez značky maxspeed: podle maxspeed:type / zone:traffic
 * (CZ:urban) a podle toho, zda auto stojí uvnitř zastavěného území (landuse=residential…).
 * Když hlavní server Overpass neodpoví, zkusí se záložní.
 */
object SpeedLimit {
    private val _state = MutableStateFlow(LimitState())
    val state: StateFlow<LimitState> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var users = 0
    @Volatile private var busy = false
    private var lastLat = 0.0
    private var lastLon = 0.0
    private var lastAt = 0L
    private var fails = 0

    private val SERVERS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )
    private var server = 0

    private const val ROADS =
        "motorway|motorway_link|trunk|trunk_link|primary|primary_link|secondary|secondary_link|" +
            "tertiary|tertiary_link|unclassified|residential|living_street"
    private const val BUILT_UP = "residential|retail|commercial"

    @Synchronized fun acquire() { users++ }
    @Synchronized fun release() { users = (users - 1).coerceAtLeast(0) }

    fun onFix(f: Fix) {
        if (users == 0 || busy) return
        if ((f.accuracy ?: 0f) > 60f) return
        val now = System.currentTimeMillis()
        // Po chybě se zkouší znovu dřív (a jiný server), ať se typ silnice nezasekne.
        val gap = if (fails > 0) 4_000 else 8_000
        if (now - lastAt < gap) return
        if (fails == 0 && lastAt != 0L && Gps.distance(lastLat, lastLon, f.lat, f.lon) < 60) return
        busy = true
        lastAt = now
        lastLat = f.lat
        lastLon = f.lon
        scope.launch {
            try {
                _state.value = query(f, now)
                fails = 0
            } catch (e: Exception) {
                // Bez signálu / přetížený server: necháme poslední známou hodnotu, příště jiný server.
                fails++
                server = (server + 1) % SERVERS.size
            } finally {
                busy = false
            }
        }
    }

    private fun query(f: Fix, now: Long): LimitState {
        val p = "${f.lat},${f.lon}"
        val q = "[out:json][timeout:10];" +
            "way(around:30,$p)[\"highway\"~\"^($ROADS)$\"];out tags geom 12;" +
            "is_in($p)->.a;(way(pivot.a)[\"landuse\"~\"^($BUILT_UP)$\"];rel(pivot.a)[\"landuse\"~\"^($BUILT_UP)$\"];);out tags 3;"
        val text = Net.postForm(SERVERS[server], "data=" + URLEncoder.encode(q, "UTF-8"), timeoutMs = 12_000)
        val elements = JSONObject(text).optJSONArray("elements") ?: JSONArray()
        var builtUp = false
        var best: JSONObject? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: continue
            if (tags.has("landuse")) { builtUp = true; continue }
            if (!tags.has("highway")) continue
            val score = score(e, f)
            if (score < bestScore) { bestScore = score; best = e }
        }
        val prevZone = _state.value.zone
        val tags = best?.optJSONObject("tags")
            ?: return LimitState(at = now, zone = if (builtUp) RoadZone.TOWN else prevZone)
        val road = tags.optString("ref").ifBlank { tags.optString("name") }.ifBlank { null }
        val kmh = parse(tags.optString("maxspeed"))
        val hint = sequenceOf("maxspeed:type", "zone:traffic", "zone:maxspeed", "source:maxspeed")
            .map { tags.optString(it) }.firstOrNull { it.isNotBlank() }
        val zone = RoadZone.of(kmh, tags.optString("highway"), hint, builtUp)
        return LimitState(kmh, road, kmh != null, now, zone ?: prevZone)
    }

    /** Vzdálenost polohy od silnice v metrech; silnice proti směru jízdy dostane přirážku. */
    private fun score(way: JSONObject, f: Fix): Double {
        val geom = way.optJSONArray("geometry") ?: return 1_000.0
        val kLat = 111_320.0
        val kLon = 111_320.0 * cos(Math.toRadians(f.lat))
        var best = Double.MAX_VALUE
        var bestHeading: Double? = null
        for (i in 0 until geom.length() - 1) {
            val a = geom.getJSONObject(i)
            val b = geom.getJSONObject(i + 1)
            val ax = (a.getDouble("lon") - f.lon) * kLon
            val ay = (a.getDouble("lat") - f.lat) * kLat
            val bx = (b.getDouble("lon") - f.lon) * kLon
            val by = (b.getDouble("lat") - f.lat) * kLat
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 0) (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0) else 0.0
            val px = ax + t * dx
            val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best) {
                best = d
                bestHeading = if (len2 > 0) Math.toDegrees(Math.atan2(dx, dy)) else null
            }
        }
        val bearing = f.bearing
        if (bearing != null && (f.speedKmh ?: 0f) > 10f && bestHeading != null) {
            var diff = abs(bearing - bestHeading) % 180.0
            if (diff > 90) diff = 180 - diff
            // Silnice napříč směrem jízdy (křižovatka, most nad dálnicí) je méně pravděpodobná.
            best += diff / 90.0 * 15.0
        }
        return best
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

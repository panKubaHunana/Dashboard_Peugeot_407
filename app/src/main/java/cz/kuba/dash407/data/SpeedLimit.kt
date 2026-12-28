package cz.kuba.dash407.data

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URLEncoder

/** Nejvyšší povolená rychlost a typ silnice, po které auto jede (OpenStreetMap). */
data class LimitState(
    val kmh: Int? = null, val road: String? = null, val known: Boolean = false,
    /** Kdy byl údaj určen (čas od zapnutí rádia). */
    val at: Long = 0L,
    /** Typ silnice pro barvu rychlosti; po krátkém výpadku se drží poslední známý, pak null. */
    val zone: RoadZone? = null,
)

/**
 * 6.0.4: typ silnice se bere z offline mapy ČR ([RoadMap]), takže nezávisí na signálu ani na cizím serveru.
 * Internet (Overpass) je jen záloha tam, kde mapa silnici nemá: za hranicí nebo na úplně nové silnici.
 * Stáhne se najednou okolí auta, dotaz je nejvýš jednou za 30 s a po chybě se čeká déle.
 */
@SuppressLint("StaticFieldLeak") // drží se jen applicationContext
object SpeedLimit {
    private const val TAG = "SpeedLimit"
    private const val ASSET = "silnice.bin"
    private const val SERVER = "https://overpass.private.coffee/api/interpreter"
    /** Poloměr stažených silnic a vzdálenost od středu, po které se stahuje znovu (m). */
    private const val AREA = 2500
    private const val AREA_USABLE = 1800
    /** Jak dlouho a jak daleko od poslední známé silnice ještě platí její typ. */
    private const val KEEP_MS = 30_000L
    private const val KEEP_M = 500.0
    /** Bez přesné polohy se limit po této době smaže, aby nesvítil starý (tunel, garáž, výpadek GPS). */
    private const val LOST_MS = 12_000L

    private val _state = MutableStateFlow(LimitState())
    val state: StateFlow<LimitState> = _state
    private val _source = MutableStateFlow("zatím bez polohy")
    /** Odkud je poslední údaj, pro Nastavení. */
    val source: StateFlow<String> = _source

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var users = 0
    @Volatile private var busy = false
    @Volatile private var downloading = false
    @Volatile private var app: Context? = null

    private var opened = false
    private var map: RoadMap? = null
    private val matcher = RoadMatcher()
    /** Poslední poloha, u které byla silnice nalezena. */
    private var found: Fix? = null

    @Volatile private var online: List<Road> = emptyList()
    @Volatile private var onlineAt: Fix? = null
    private var nextQuery = 0L
    private var pause = 30_000L

    fun init(context: Context) { app = context.applicationContext }

    @Synchronized fun acquire() { users++ }
    @Synchronized fun release() { users = (users - 1).coerceAtLeast(0) }

    fun onFix(f: Fix) {
        if (users == 0 || busy) return
        if ((f.accuracy ?: 0f) > 60f) {
            // Nepřesná poloha silnici neurčí; starý limit nesmí platit donekonečna.
            expire(f.mono)
            return
        }
        busy = true
        scope.launch {
            try {
                update(f)
            } catch (e: Throwable) {
                Log.w(TAG, "typ silnice se nepodařilo určit", e)
            } finally {
                busy = false
            }
        }
    }

    /** Bez nové přesné polohy (volá i hlídač v [Gps]) starý limit po chvíli zmizí. */
    fun expire(now: Long) {
        val s = _state.value
        if (s.zone == null || now - s.at <= LOST_MS) return
        _state.value = LimitState(at = now)
        _source.value = "čekám na přesnou polohu"
    }

    private fun update(f: Fix) {
        val m = openMap()
        val area = onlineAt?.takeIf { Gps.distance(it.lat, it.lon, f.lat, f.lon) < AREA_USABLE }
        val road = matcher.match(f, m?.around(f.lat, f.lon).orEmpty() + if (area != null) online else emptyList())
        if (road != null) {
            found = f
            _state.value = LimitState(road.kmh, road.name, road.kmh != null, f.mono, road.zone)
            _source.value = "${road.name ?: "silnice bez názvu"} · ${road.zone.label}" +
                (if (road.kmh != null) " · ${road.kmh} km/h podle OSM" else " · bez značky v OSM") + (if (road in online) " · z internetu" else "")
            return
        }
        val last = found
        if (last == null || f.mono - last.mono > KEEP_MS || Gps.distance(last.lat, last.lon, f.lat, f.lon) > KEEP_M) {
            _state.value = LimitState(at = f.mono)
            _source.value = "tady žádnou silnici neznám"
        }
        // Stahování běží vedle (až 25 s), aby mezitím nestálo určování silnice z offline mapy.
        if ((f.speedKmh ?: 0f) > 25f && area == null && !downloading) {
            downloading = true
            scope.launch { try { download(f) } finally { downloading = false } }
        }
    }

    private fun openMap(): RoadMap? {
        if (opened) return map
        val c = app ?: return null
        opened = true
        map = try {
            RoadMap(reader(c))
        } catch (e: Throwable) {
            Log.w(TAG, "mapa silnic nejde otevřít", e)
            null
        }
        return map
    }

    /** Soubor je v APK nezabalený (noCompress), takže jde číst po kouscích; jinak se načte celý. */
    private fun reader(c: Context): (Int, Int) -> ByteArray = try {
        val fd = c.assets.openFd(ASSET)
        val stream = fd.createInputStream()
        val read = { offset: Int, length: Int ->
            val b = java.nio.ByteBuffer.allocate(length)
            while (b.hasRemaining() && stream.channel.read(b, fd.startOffset + offset + b.position()) > 0) Unit
            b.array()
        }
        read
    } catch (e: java.io.IOException) {
        val all = c.assets.open(ASSET).use { it.readBytes() }
        val read = { offset: Int, length: Int -> all.copyOfRange(offset, offset + length) }
        read
    }

    /** Pro Nastavení. */
    fun mapInfo(): String = map?.let { "offline mapa ČR z ${it.date}" } ?: if (opened) "offline mapa nejde otevřít" else "offline mapa se otevře s první polohou"

    private fun download(f: Fix) {
        if (Clock.mono() < nextQuery) return
        try {
            val q = "[out:json][timeout:20];way(around:$AREA,${f.lat},${f.lon})[\"highway\"~\"^(${RoadZone.CAR_ROADS.joinToString("|")})$\"];out tags geom;"
            online = parse(Net.postForm(SERVER, "data=" + URLEncoder.encode(q, "UTF-8"), 25_000))
            onlineAt = f
            pause = 30_000L
        } catch (e: Exception) {
            pause = (pause * 2).coerceAtMost(600_000L)
        }
        nextQuery = Clock.mono() + pause
    }

    internal fun parse(text: String): List<Road> {
        val elements = JSONObject(text).optJSONArray("elements") ?: return emptyList()
        return (0 until elements.length()).mapNotNull { i ->
            val e = elements.getJSONObject(i)
            val tags = e.optJSONObject("tags") ?: return@mapNotNull null
            val line = e.optJSONArray("geometry")?.takeIf { it.length() > 1 } ?: return@mapNotNull null
            val kmh = limit(tags.optString("maxspeed"))
            val zone = RoadZone.of(kmh, tags.optString("highway")) ?: return@mapNotNull null
            val points = IntArray(line.length() * 2)
            for (k in 0 until line.length()) {
                val p = line.getJSONObject(k)
                points[k * 2] = Math.round(p.getDouble("lat") * 1e5).toInt()
                points[k * 2 + 1] = Math.round(p.getDouble("lon") * 1e5).toInt()
            }
            Road(zone, kmh, tags.optString("ref").ifBlank { tags.optString("name") }.ifBlank { null }, points)
        }
    }

    /** Hodnota maxspeed z OSM: číslo, nebo zkratka typu CZ:urban. */
    private fun limit(raw: String): Int? {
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

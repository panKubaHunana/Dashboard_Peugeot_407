package cz.kuba.dash407.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import cz.kuba.dash407.nav.RouteState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Jedna poloha z GPS. Rychlost v km/h, kurz ve stupních od severu. */
data class Fix(
    val lat: Double,
    val lon: Double,
    val speedKmh: Float?,
    val bearing: Float?,
    val altitude: Double?,
    val accuracy: Float?,
    /** Kdy poloha přišla podle hodin rádia (můžou poskočit – jen pro zápis data a času). */
    val time: Long,
    /** Kdy ji GPS změřila, v čase od zapnutí rádia: pro všechny rozdíly času. */
    val mono: Long = time
)

/** Počet satelitů: použité pro výpočet polohy / viditelné. */
data class Satellites(val used: Int = 0, val visible: Int = 0)

/**
 * Poloha z GPS pro celé prostředí. Spouští ji aktivita i služba Jízda,
 * běží, dokud ji potřebuje aspoň jeden z nich.
 *
 * 6.0.7: Android umí přihlášené aplikaci polohu tiše přestat posílat, i když ji ostatní dostávají dál
 * (25. 12. 2026 za jízdy zůstala na rychloměru stará rychlost). Proto se hlídá stáří poslední polohy, viz [guard].
 */
object Gps {
    private const val TICK_MS = 1_000L
    /** Po této době bez polohy se rychlost přestane ukazovat, aby nestála na staré hodnotě. */
    private const val STALE_MS = 4_000L
    /** Po této době se poloha u Androidu objedná znovu; při dalším tichu se čekání zdvojnásobuje. */
    private const val RENEW_MS = 6_000L
    private const val RENEW_MAX_MS = 60_000L
    private const val KEY_OUTAGE = "gps_outage"

    private val _speedKmh = MutableStateFlow<Int?>(null)
    val speedKmh: StateFlow<Int?> = _speedKmh

    private val _fix = MutableStateFlow<Fix?>(null)
    val fix: StateFlow<Fix?> = _fix

    private val _satellites = MutableStateFlow(Satellites())
    val satellites: StateFlow<Satellites> = _satellites

    private val _allowed = MutableStateFlow(false)
    val allowed: StateFlow<Boolean> = _allowed

    private var manager: LocationManager? = null
    private var running = false
    private val users = HashSet<String>()
    @Volatile private var demo = false

    private val main = Handler(Looper.getMainLooper())
    private var listener: LocationListener = Listener()
    /** Kdy přišla poslední poloha a kdy ji GPS změřila (čas od zapnutí rádia). */
    private var heardAt = 0L
    private var measuredAt = 0L
    private var measuredTime = 0L
    /** Polohu teď nedostáváme přihlášením, ale ptáme se na ni každou sekundu. */
    private var asking = false
    private var renewAfter = RENEW_MS
    private var renewAt = 0L
    private var renewed = 0
    /** Od začátku přihlášení už aspoň jedna poloha přišla (jinak ticho znamená jen čekání na satelity). */
    private var heardAny = false

    private val _outage = MutableStateFlow("")
    /** Poslední výpadek polohy, pro Nastavení. */
    val outage: StateFlow<String> = _outage

    private class Listener : LocationListener {
        override fun onLocationChanged(location: Location) = received(location, fromListener = true)

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) {
            if (!demo) _speedKmh.value = null
        }
    }

    private fun received(location: Location, fromListener: Boolean) {
        // Stejná poloha může přijít dvakrát (přihlášením i dotazem v [guard]).
        if (location.elapsedRealtimeNanos == measuredAt && location.time == measuredTime) return
        val now = SystemClock.elapsedRealtime()
        if (heardAny && now - heardAt >= STALE_MS) noteOutage(now - heardAt, if (fromListener) "přihlášení" else "dotaz na systém")
        measuredAt = location.elapsedRealtimeNanos
        measuredTime = location.time
        heardAt = now
        heardAny = true
        asking = !fromListener
        if (fromListener) {
            renewAfter = RENEW_MS
            renewAt = now + RENEW_MS
            renewed = 0
        }
        if (demo) return
        publish(fix(location, System.currentTimeMillis()))
    }

    private fun fix(l: Location, time: Long) = Fix(
        lat = l.latitude,
        lon = l.longitude,
        speedKmh = if (l.hasSpeed()) l.speed * 3.6f else null,
        bearing = if (l.hasBearing()) l.bearing else null,
        altitude = if (l.hasAltitude()) l.altitude else null,
        accuracy = if (l.hasAccuracy()) l.accuracy else null,
        time = time,
        mono = l.elapsedRealtimeNanos / 1_000_000
    )

    /**
     * Hlídač polohy: po chvíli ticha smaže starou rychlost, zeptá se Androidu na poslední polohu z GPS
     * a objedná si ji znovu. Nové přihlášení vznikne dřív, než se zruší staré, takže se GPS nevypne.
     */
    private val guard = object : Runnable {
        override fun run() {
            if (!running) return
            main.postDelayed(this, TICK_MS)
            if (demo) return
            val now = SystemClock.elapsedRealtime()
            val silent = now - heardAt >= STALE_MS
            if (!silent && !asking) return
            SpeedLimit.expire(now)
            if (!fromSystem(now) && silent) _speedKmh.value = null
            if (now >= renewAt) {
                renew()
                renewAt = now + renewAfter
                renewAfter = (renewAfter * 2).coerceAtMost(RENEW_MAX_MS)
            }
        }
    }

    /** Poslední poloha, kterou zná Android; použije se jen čerstvá a novější než naše. */
    @SuppressLint("MissingPermission")
    private fun fromSystem(now: Long): Boolean {
        val l = try { manager?.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (e: Exception) { null } ?: return false
        if (l.elapsedRealtimeNanos == measuredAt || now - l.elapsedRealtimeNanos / 1_000_000 !in 0..STALE_MS) return false
        // Příjem funguje, jen ho nedostáváme: přihlásit se hned znovu.
        if (!asking) renewAt = now
        received(l, fromListener = false)
        return true
    }

    @SuppressLint("MissingPermission")
    private fun renew() {
        val m = manager ?: return
        val old = listener
        val fresh = Listener()
        try {
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, fresh, Looper.getMainLooper())
            listener = fresh
            m.removeUpdates(old)
            // Zamrznout může i počet satelitů, objedná se znovu stejně.
            m.unregisterGnssStatusCallback(gnss)
            registerGnss(m)
            renewed++
        } catch (e: Exception) {
            android.util.Log.w("Gps", "polohu nejde objednat znovu", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerGnss(m: LocationManager) {
        @Suppress("DEPRECATION")
        m.registerGnssStatusCallback(gnss, main)
    }

    private fun noteOutage(ms: Long, way: String) {
        val text = java.text.SimpleDateFormat("d. M. H:mm:ss", java.util.Locale("cs")).format(java.util.Date()) +
            " · bez polohy ${ms / 1000} s · satelity ${_satellites.value.used} · obnovil: $way (pokusů $renewed)"
        _outage.value = text
        android.util.Log.w("Gps", text)
        try { Prefs.shared().edit().putString(KEY_OUTAGE, text).apply() } catch (e: Exception) { }
    }

    private val gnss = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            var used = 0
            for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
            _satellites.value = Satellites(used, status.satelliteCount)
        }
    }

    /**
     * [fake] = vymyšlená poloha z ukázkového režimu: jde jen do widgetů, mapy a navigace,
     * nikdy do Knihy jízd, odhadu tachometru ani automatického tankování.
     */
    private fun publish(f: Fix, fake: Boolean = false) {
        _fix.value = f
        _speedKmh.value = shown(f.speedKmh)
        SpeedLimit.onFix(f)
        // Jízda, tankování a navigace se počítají mimo vlákno, které kreslí displej; po jedné a popořadě.
        worker.execute {
            try {
                if (!fake) {
                    f.speedKmh?.let { cz.kuba.dash407.car.Engine.onSpeed(it) }
                    Trip.onFix(f)
                    FuelStops.onFix(f)
                }
                Perf.onFix(f)
                RouteState.onFix(f)
                cz.kuba.dash407.nav.NavEngine.onFix(f)
            } catch (e: Exception) {
                Diag.log("Zpracování polohy", e)
            }
        }
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "dash407-poloha").apply { isDaemon = true } }

    private var moving = false

    /**
     * 6.0.5: GPS i u stojícího auta hlásí 1–2 km/h. Zobrazená rychlost proto naskočí až od 4 km/h
     * a pod 2,5 km/h spadne na 0. Kniha jízd a navigace dál dostávají původní hodnotu ve [Fix].
     */
    private fun shown(kmh: Float?): Int? {
        if (kmh == null) return null
        moving = kmh >= if (moving) 2.5f else 4f
        return if (moving) kmh.roundToInt() else 0
    }

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    @Synchronized
    fun start(context: Context, who: String = "app") {
        val ok = hasPermission(context)
        _allowed.value = ok
        if (!ok) return
        users.add(who)
        if (running) return
        val m = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        manager = m
        try {
            if (m.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
                running = true
                heardAny = false
                heardAt = SystemClock.elapsedRealtime()
                renewAfter = RENEW_MS
                renewAt = heardAt + RENEW_MS
                main.removeCallbacks(guard)
                main.postDelayed(guard, TICK_MS)
            }
            if (_outage.value.isEmpty()) _outage.value = try { Prefs.shared().getString(KEY_OUTAGE, "") ?: "" } catch (e: Exception) { "" }
            registerGnss(m)
            // Poslední známá poloha, aby mapa a počasí nečekaly na první fix. Může být hodiny stará, proto
            // bez rychlosti, se skutečným časem a nikdy do Knihy jízd, tankování ani typu silnice.
            if (_fix.value == null) {
                m.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { _fix.value = fix(it, it.time).copy(speedKmh = null) }
            }
        } catch (e: Exception) {
            running = false
        }
    }

    @Synchronized
    fun stop(who: String = "app") {
        users.remove(who)
        if (!running || users.isNotEmpty()) return
        try {
            manager?.removeUpdates(listener)
            manager?.unregisterGnssStatusCallback(gnss)
        } catch (e: Exception) {
            // Nic k uklizení.
        }
        main.removeCallbacks(guard)
        running = false
    }

    /** Ukázkový režim si rychlost nastavuje sám. */
    fun demoSpeed(value: Int?) {
        _speedKmh.value = value
    }

    /** Ukázkový režim: vymyšlená poloha místo skutečné. */
    fun demoFix(f: Fix?) {
        if (f == null && demo) {
            // Vymyšlená poloha po vypnutí ukázky nesmí zůstat (počasí, start navigace, zápis tankování).
            _fix.value = null
            _speedKmh.value = null
            _satellites.value = Satellites()
            worker.execute { Perf.reset() }
        }
        demo = f != null
        if (f != null) {
            publish(f, fake = true)
            _satellites.value = Satellites(12, 17)
        }
    }

    /** Vzdálenost dvou bodů v metrech (haversine). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}

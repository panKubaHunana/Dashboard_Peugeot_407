package cz.kuba.dash407.nav

import cz.kuba.dash407.data.Gps
import cz.kuba.dash407.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

/**
 * 4.1: údaje o probíhající navigaci pod oknem Mapy.com.
 * Zdroj 1: oznámení aplikace Mapy.com (když v něm údaje jsou). Zdroj 2: vlastní trasa Dashe k cíli z Rychlé navigace + GPS.
 */
data class NavTripInfo(
    val remainingM: Double?,
    val totalM: Double?,
    val remainingS: Int?,
    val arrival: LocalTime?,
    /** "Mapy.com", "Dash 407" nebo null (bez údajů) */
    val source: String?
)

object NavTrip {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _target = MutableStateFlow<String?>(null)
    /** Cíl zadaný z Rychlé navigace (adresa). */
    val target: StateFlow<String?> = _target
    private var ownRoute = false
    private var maxNoticeM = 0.0

    /** Navigace spuštěná z Dashe: najde cíl a naplánuje vlastní trasu pro výpočet (Mapy.com navigují samy). */
    fun start(query: String) {
        _target.value = query
        maxNoticeM = 0.0
        scope.launch {
            val near = Gps.fix.value
            val key = Prefs.mapyKey.value
            val place = try {
                withContext(Dispatchers.IO) {
                    (if (key.isNotBlank()) Mapy.search(query, near, key) else Nominatim.search(query, near)).firstOrNull()
                }
            } catch (e: Exception) { null } ?: return@launch
            ownRoute = true
            RouteState.plan(place)
        }
    }

    /** Vypnutí navigace na ploše: vlastní trasa se zahodí (cizí trasu z panelu Cíl nechá být). */
    fun stop() {
        _target.value = null
        maxNoticeM = 0.0
        if (ownRoute) { RouteState.clear(); ownRoute = false }
    }

    private val ticker = flow { while (true) { emit(System.currentTimeMillis()); delay(15_000) } }

    val info: StateFlow<NavTripInfo> = combine(NavNotice.state, RouteState.route, RouteState.progress, ticker) { n, route, prog, _ ->
        val fromNotice = n?.let { parse(listOfNotNull(it.title, it.text, it.sub).joinToString(" · ")) }
        val now = LocalTime.now()
        if (fromNotice != null && (fromNotice.remainingM != null || fromNotice.arrival != null || fromNotice.remainingS != null)) {
            fromNotice.remainingM?.let { if (it > maxNoticeM) maxNoticeM = it }
            val secs = fromNotice.remainingS ?: fromNotice.arrival?.let { a -> secondsUntil(now, a) } ?: prog?.remainingS
            NavTripInfo(
                remainingM = fromNotice.remainingM ?: prog?.remainingM,
                totalM = route?.lengthM?.toDouble() ?: maxNoticeM.takeIf { it > 0 },
                remainingS = secs,
                arrival = fromNotice.arrival ?: secs?.let { now.plusSeconds(it.toLong()) },
                source = "Mapy.com"
            )
        } else if (route != null && prog != null) {
            NavTripInfo(prog.remainingM, route.lengthM.toDouble(), prog.remainingS, now.plusSeconds(prog.remainingS.toLong()), "Dash 407")
        } else NavTripInfo(null, null, null, null, null)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), NavTripInfo(null, null, null, null, null))

    private fun secondsUntil(now: LocalTime, a: LocalTime): Int {
        var s = a.toSecondOfDay() - now.toSecondOfDay()
        if (s < -3600) s += 24 * 3600 // příjezd po půlnoci
        return s.coerceAtLeast(0)
    }

    /**
     * Rozbor textu oznámení. Formát Mapy.com není veřejně popsaný, proto se berou jen údaje u klíčových slov
     * (příjezd, cíl, zbývá), aby se nepletla vzdálenost k dalšímu odbočení se vzdáleností do cíle.
     */
    internal fun parse(t: String): NavTripInfo? {
        val s = t.replace(' ', ' ')
        val key = Regex("(?i)(příjezd|do cíle|cíl|zbývá|ETA)").containsMatchIn(s)
        if (!key) return null
        val arrival = Regex("(?i)(?:příjezd|ETA)\\D{0,15}?(\\d{1,2})[:.](\\d{2})").find(s)?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toInt()
            if (h in 0..23 && m in 0..59) LocalTime.of(h, m) else null
        }
        val km = Regex("(\\d+(?:[.,]\\d+)?)\\s*km\\b").findAll(s).map { it.groupValues[1].replace(',', '.').toDouble() * 1000 }.maxOrNull()
        val m = if (km == null) Regex("(\\d+)\\s*m\\b").findAll(s).map { it.groupValues[1].toDouble() }.maxOrNull() else null
        val dur = Regex("(?i)(?:(\\d+)\\s*h(?:od)?\\.?\\s*)?(\\d+)\\s*min").find(s)?.let {
            (it.groupValues[1].toIntOrNull() ?: 0) * 3600 + it.groupValues[2].toInt() * 60
        }
        return NavTripInfo(km ?: m, null, dur, arrival, "Mapy.com")
    }
}

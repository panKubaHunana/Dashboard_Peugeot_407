package cz.kuba.dash407.data

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

/**
 * Denní / noční režim. „Automaticky“ se řídí výškou Slunce nad obzorem v místě auta
 * (poslední poloha z GPS, bez ní Hradec Králové): den = Slunce výš než 3° pod obzorem,
 * tedy noční režim naskočí krátce po západu slunce a skončí krátce před východem.
 * Podle světel to nejde – v Česku se svítí i ve dne.
 */
object DayNight {
    private const val HOME_LAT = 50.21
    private const val HOME_LON = 15.83

    /** Režimy v pořadí, jak je přepíná tlačítko v Menu. */
    val MODES = listOf("light" to "Den", "dark" to "Noc", "auto" to "Automaticky")

    fun label(theme: String): String = when (theme) {
        "light" -> "Den"
        "dark" -> "Noc"
        "auto" -> "Automaticky"
        else -> "Podle systému"
    }

    fun next(theme: String): String {
        val i = MODES.indexOfFirst { it.first == theme }
        return MODES[(i + 1).mod(MODES.size)].first
    }

    /** Je teď den (pro režim Automaticky)? */
    fun isDayNow(now: Long = System.currentTimeMillis()): Boolean {
        val f = Gps.fix.value
        return sunAltitude(f?.lat ?: HOME_LAT, f?.lon ?: HOME_LON, now) > -3.0
    }

    /** Výška Slunce nad obzorem ve stupních (přibližný výpočet NOAA, přesnost ~1°). */
    fun sunAltitude(lat: Double, lon: Double, timeMs: Long): Double {
        val d = timeMs / 86_400_000.0 + 2440587.5 - 2451545.0 // dny od J2000
        val g = Math.toRadians((357.529 + 0.98560028 * d).mod(360.0))
        val q = (280.459 + 0.98564736 * d).mod(360.0)
        val l = Math.toRadians((q + 1.915 * sin(g) + 0.020 * sin(2 * g)).mod(360.0))
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val dec = asin(sin(e) * sin(l))
        val ra = Math.atan2(cos(e) * sin(l), cos(l))
        val gmst = (18.697374558 + 24.06570982441908 * d).mod(24.0) * 15.0
        val ha = Math.toRadians(gmst + lon) - ra
        val la = Math.toRadians(lat)
        val alt = asin(sin(la) * sin(dec) + cos(la) * cos(dec) * cos(ha))
        return alt * 180.0 / PI
    }
}

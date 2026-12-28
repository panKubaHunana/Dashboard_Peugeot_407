package cz.kuba.dash407.data

import android.os.SystemClock

/**
 * Čas od zapnutí rádia v ms. Na rozdíl od hodin nikdy neposkočí (rádio si hodiny po startu
 * srovnává podle GPS nebo internetu), proto se jím měří všechny rozdíly času.
 */
object Clock {
    /** Vyměňuje se jen v testech. */
    @Volatile internal var source: () -> Long = { SystemClock.elapsedRealtime() }

    fun mono(): Long = source()
}

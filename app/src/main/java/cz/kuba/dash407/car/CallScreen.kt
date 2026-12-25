package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import cz.kuba.dash407.data.Brightness
import cz.kuba.dash407.data.CallLog
import cz.kuba.dash407.data.CallState
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * 6.0.10: po hovoru zůstala v rádiu černá obrazovka, hudba hrála dál (Kuba 25. 12. 2026). Příčina není potvrzená,
 * podezřelé je zhasnuté podsvícení. Během hovoru a chvíli po něm se proto zapisuje stav displeje a po konci
 * hovoru se displej znovu rozsvítí. Nedělá nic, když byl displej zhasnutý už před hovorem nebo je vypnuté zapalování.
 */
@SuppressLint("StaticFieldLeak") // drží se jen applicationContext
object CallScreen {
    private const val TAG = "CallScreen"
    private const val SAMPLE_MS = 2_000L
    private const val WATCH_AFTER_MS = 20_000L
    private val RELIGHT_MS = longArrayOf(1_500, 6_000)

    private var app: Context? = null
    private val main = Handler(Looper.getMainLooper())
    private var inCall = false
    private var litBefore = true
    private var levelBefore = 0
    private var last = ""

    private data class Screen(val on: Boolean, val level: Int?, val off: String?, val light: String?, val acc: String?) {
        /** Rádio poweroff.state: 1 = zhasnuté podsvícení, 2 = „vypnuto“ podržením tlačítka. [light] se jen zapisuje, jeho běžná hodnota není ověřená. */
        val lit get() = on && off != "1" && off != "2" && (level == null || level >= Brightness.MIN)
        override fun toString() = "displej " + (if (lit) "svítí" else "NESVÍTÍ") + " (Android " + (if (on) "zapnutý" else "vypnutý") +
            ", jas ${level ?: "–"}, rádio ${off ?: "–"}/${light ?: "–"}, zapalování ${acc ?: "–"})"
    }

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        MainScope().launch { CallState.state.collect { if (it.active != inCall) { inCall = it.active; if (inCall) started() else ended() } } }
    }

    private fun now(c: Context) = Screen(
        on = try { (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive } catch (e: Exception) { true },
        level = try { Settings.System.getInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { null },
        off = prop("sys.qf.poweroff.state"), light = prop("sys.qf.is.backlight.open"), acc = prop("sys.qf.is.acc.on"),
    )

    private fun prop(name: String) = radioProp(name)?.takeIf { it.isNotBlank() }

    private fun started() {
        val c = app ?: return
        main.removeCallbacksAndMessages(null)
        val s = now(c)
        litBefore = s.lit
        levelBefore = s.level ?: 0
        last = ""
        CallLog.add("začátek hovoru")
        sample()
    }

    private fun ended() {
        main.removeCallbacksAndMessages(null)
        CallLog.add("konec hovoru")
        sample()
        if (litBefore) RELIGHT_MS.forEach { main.postDelayed(::relight, it) }
        main.postDelayed({ main.removeCallbacksAndMessages(null); app?.let { CallLog.add("20 s po hovoru: " + now(it)) } }, WATCH_AFTER_MS)
    }

    /** Zapíše stav displeje, jen když se změnil. */
    private fun sample() {
        val s = now(app ?: return).toString()
        if (s != last) { last = s; CallLog.add(s) }
        main.postDelayed(::sample, SAMPLE_MS)
    }

    /**
     * Rozsvítí displej: probudí Android a nepatrně pohne jasem, aby Android zapsal hodnotu do podsvícení znovu
     * (firmware ho umí zhasnout i mimo Android, ten pak o tom neví). Když displej svítí, není to vidět.
     */
    private fun relight() {
        val c = app ?: return
        val s = now(c)
        if (s.acc == "false") return
        if (!s.lit) CallLog.add("displej nesvítí, zkouším rozsvítit")
        if (!s.on) wake(c)
        val level = s.level ?: return
        if (!Brightness.canWrite(c)) return
        val want = if (level >= Brightness.MIN) level else levelBefore.takeIf { it >= Brightness.MIN } ?: 128
        write(c, if (want > 128) want - 2 else want + 2)
        main.postDelayed({ write(c, want) }, 300)
    }

    @Suppress("DEPRECATION")
    private fun wake(c: Context) = hold(c, PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, 3_000)

    private fun hold(c: Context, kind: Int, ms: Long) {
        try {
            (c.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(kind, "dash407:displej").acquire(ms)
        } catch (e: Exception) {
            Log.w(TAG, "displej nejde probudit", e)
        }
    }

    // ---- 6.0.11: ruční záchrana zhaslého displeje, aby nebyl potřeba reset rádia ----

    private val rescueHandler = Handler(Looper.getMainLooper())
    private val taps = ArrayDeque<Long>()
    private var lastRescue = 0L
    private var lastTouchRelight = -TOUCH_MS

    /** Dotyk kdekoli na obrazovce: zhaslý displej rozsvítí hned, jinak až po [TAPS] rychlých klepnutích (nepozná-li se zhasnutí). */
    fun touched() {
        val c = app ?: return
        val t = SystemClock.elapsedRealtime()
        taps.addLast(t)
        while (taps.first() < t - TAPS_MS) taps.removeFirst()
        if (taps.size >= TAPS || (t - lastTouchRelight > TOUCH_MS && !now(c).lit)) {
            taps.clear()
            lastTouchRelight = t
            relight()
        }
    }

    /**
     * Podržení horní lišty. Poprvé displej jen rozsvítí; podruhé do [AGAIN_MS] ho [off] úplně vypne a Dash ho hned zapne,
     * což je nejblíž tomu, co s displejem udělá restart rádia.
     */
    fun rescue(off: () -> Boolean) {
        val c = app ?: return
        val t = SystemClock.elapsedRealtime()
        val again = lastRescue > 0 && t - lastRescue < AGAIN_MS
        lastRescue = if (again) 0 else t
        CallLog.add((if (again) "2. podržení lišty, vypínám a zapínám displej" else "podržení lišty") + ": " + now(c))
        if (!again) { relight(); return }
        hold(c, PowerManager.PARTIAL_WAKE_LOCK, 10_000) // rádio nesmí mezitím usnout
        if (!off()) CallLog.add("displej nejde vypnout")
        for (ms in WAKE_AT) rescueHandler.postDelayed({ wake(c) }, ms)
        rescueHandler.postDelayed({ relight(); CallLog.add("po zapnutí: " + now(c)) }, WAKE_AT.last() + 1_000)
    }

    private const val TAPS = 5
    private const val TOUCH_MS = 3_000L
    private const val TAPS_MS = 2_500L
    private const val AGAIN_MS = 30_000L
    private val WAKE_AT = longArrayOf(1_200, 3_000)

    private fun write(c: Context, level: Int) = try {
        Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
    } catch (e: Exception) {
        false
    }
}

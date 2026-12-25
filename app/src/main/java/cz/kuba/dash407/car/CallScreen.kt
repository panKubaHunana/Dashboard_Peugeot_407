package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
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
        /** Hodnoty rádia: poweroff.state 1 = zhasnuté podsvícení, 2 = „vypnuto“ podržením tlačítka. */
        val lit get() = on && off != "1" && off != "2" && light != "false" && (level == null || level >= Brightness.MIN)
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
        if (!s.lit) CallLog.add("displej po hovoru nesvítí, zkouším rozsvítit")
        if (!s.on) try {
            @Suppress("DEPRECATION")
            (c.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "dash407:hovor").acquire(3_000)
        } catch (e: Exception) {
            Log.w(TAG, "displej nejde probudit", e)
        }
        val level = s.level ?: return
        if (!Brightness.canWrite(c)) return
        val want = if (level >= Brightness.MIN) level else levelBefore.takeIf { it >= Brightness.MIN } ?: 128
        write(c, if (want > 128) want - 2 else want + 2)
        main.postDelayed({ write(c, want) }, 300)
    }

    private fun write(c: Context, level: Int) = try {
        Settings.System.putInt(c.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)
    } catch (e: Exception) {
        false
    }
}

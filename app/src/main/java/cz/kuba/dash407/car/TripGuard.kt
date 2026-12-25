package cz.kuba.dash407.car

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import cz.kuba.dash407.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 6.0.6: tlačítko TRIP na volantu otevře v rádiu obrazovku výrobce „řidicí počítač“. Povel přichází z auta po CAN
 * a rádio ho zpracuje samo, takže mu Dash nezabrání; obrazovku ale hned zavře a vrátí předchozí aplikaci.
 * Poznává se podle textů, aby zůstaly na místě ostatní okna výrobce (couvání, parkovací čidla, hovor).
 */
class TripGuard(
    private val context: Context,
    private val window: () -> AccessibilityNodeInfo?,
    private val back: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    /** Poslední aplikace na obrazovce, která nepatří výrobci rádia. */
    private var previous: String? = null

    fun onEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        if (!isActivity(pkg, cls)) return
        main.removeCallbacksAndMessages(null)
        if (pkg != openedByUser) openedByUser = null
        if (!pkg.startsWith(VENDOR)) { previous = pkg; return }
        if (!enabled.value || pkg == openedByUser) return
        // Obsah okna bývá čitelný až chvíli po jeho otevření.
        CHECKS.forEach { main.postDelayed({ check(pkg, cls) }, it) }
    }

    fun stop() = main.removeCallbacksAndMessages(null)

    private fun check(pkg: String, cls: String) {
        val root = window() ?: return
        if (root.packageName?.toString() != pkg || !isTrip(texts(root))) return
        main.removeCallbacksAndMessages(null)
        note(cls)
        back()
        // Zpět mohlo skončit jen v nabídce výrobce; pak se předchozí aplikace otevře přímo.
        main.postDelayed({
            if (window()?.packageName?.toString() == pkg) reopen()
        }, AFTER_BACK)
    }

    private fun reopen() {
        val pm = context.packageManager
        val i = previous?.let { pm.getLaunchIntentForPackage(it) } ?: pm.getLaunchIntentForPackage(context.packageName) ?: return
        try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            android.util.Log.w("TripGuard", "předchozí aplikaci nejde otevřít", e)
        }
    }

    private fun isActivity(pkg: String, cls: String) = try {
        context.packageManager.getActivityInfo(ComponentName(pkg, cls), 0); true
    } catch (e: Exception) {
        false
    }

    private fun texts(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        val queue = ArrayDeque(listOf(root))
        var seen = 0
        while (queue.isNotEmpty() && seen++ < MAX_NODES) {
            val n = queue.removeFirst()
            n.text?.let { out += it.toString() }
            for (k in 0 until n.childCount) n.getChild(k)?.let { queue += it }
        }
        return out
    }

    private fun note(cls: String) {
        _last.value = java.text.SimpleDateFormat("H:mm:ss", java.util.Locale("cs")).format(java.util.Date()) +
            " · zavřeno (${cls.substringAfterLast('.')})"
    }

    companion object {
        private const val VENDOR = "com.qf."
        private const val KEY = "trip_guard"
        private const val AFTER_BACK = 500L
        private const val MAX_NODES = 300
        private val CHECKS = longArrayOf(0, 150, 400, 900, 1800)
        /** Texty z fotky rádia 25. 12. 2026; stačí dva, jednotlivě by mohly být i v nabídce výrobce. */
        private val SIGNS = listOf("řidicí počítač", "informace o řízení", "okamžitá spotřeba paliva", "časování funkce start stop")

        private val _enabled = MutableStateFlow(true)
        val enabled: StateFlow<Boolean> = _enabled
        private val _last = MutableStateFlow("")
        /** Poslední zavření, pro Nastavení › Lišty. */
        val last: StateFlow<String> = _last

        /** Aplikace výrobce otevřená z Dashe schválně; ta zůstane, dokud ji nevystřídá jiná. */
        @Volatile private var openedByUser: String? = null

        fun opening(pkg: String) { if (pkg.startsWith(VENDOR)) openedByUser = pkg }

        fun init() {
            _enabled.value = try { Prefs.shared().getBoolean(KEY, true) } catch (e: Exception) { true }
        }

        fun set(on: Boolean) {
            _enabled.value = on
            Prefs.shared().edit().putBoolean(KEY, on).apply()
        }

        fun isTrip(texts: List<String>): Boolean =
            SIGNS.count { s -> texts.any { it.trim().lowercase(java.util.Locale("cs")).startsWith(s) } } >= 2
    }
}

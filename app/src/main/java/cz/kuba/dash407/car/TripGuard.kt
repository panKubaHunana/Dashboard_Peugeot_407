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
 * 6.0.6: tlačítko TRIP na páčce otevře v rádiu obrazovku výrobce „řidicí počítač“. Povel přichází z auta po CAN
 * a rádio ho zpracuje samo, takže mu Dash nezabrání; obrazovku ale hned zavře a vrátí předchozí aplikaci.
 * Poznává se podle textů, aby zůstaly na místě ostatní okna výrobce (couvání, parkovací čidla, hovor).
 *
 * 6.0.8: v autě to nezabralo. Nespoléhá se už na název aplikace výrobce ani na to, že jde o běžnou obrazovku
 * (může to být okno nad ostatními), a okna, která rádio otevřelo, se zapisují do Nastavení › Lišty.
 */
class TripGuard(
    private val context: Context,
    /** Okno, se kterým se právě pracuje. */
    private val active: () -> AccessibilityNodeInfo?,
    /** Všechna okna na obrazovce. */
    private val windows: () -> List<AccessibilityNodeInfo>,
    private val back: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    /** Aplikace, do které se po zavření vrátit. */
    private var previous: String? = null
    private var tripPackage: String? = null
    private var closing = false
    /** Obrazovka z poslední události, pro záznam. */
    private var lastScreen = ""

    fun onEvent(event: AccessibilityEvent) {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            val cls = event.className?.toString().orEmpty()
            if (pkg != null && isActivity(pkg, cls)) {
                if (pkg != openedByUser) openedByUser = null
                if (!pkg.startsWith(VENDOR) && pkg != tripPackage) previous = pkg
            }
            if (pkg != null && !ignored(pkg)) lastScreen = pkg + "/" + cls.substringAfterLast('.')
            // Vlastní okna Dashe a systémové lišty palubní počítač být nemohou; okna výrobce se ohlásí sama.
            if (pkg != null && ignored(pkg)) return
        }
        if (!enabled.value || closing) return
        main.removeCallbacksAndMessages(null)
        // Obsah okna bývá čitelný až chvíli po jeho otevření.
        CHECKS.forEach { delay -> main.postDelayed({ check(last = delay == CHECKS.last()) }, delay) }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        closing = false
    }

    /** Okno s palubním počítačem výrobce, nebo null. */
    private fun find(): AccessibilityNodeInfo? = (listOfNotNull(active()) + windows()).firstOrNull {
        val pkg = it.packageName?.toString()
        pkg != null && !ignored(pkg) && pkg != openedByUser && isTrip(texts(it))
    }

    private fun check(last: Boolean) {
        val trip = find()
        if (trip == null) {
            if (last) record()
            return
        }
        main.removeCallbacksAndMessages(null)
        closing = true
        val pkg = trip.packageName.toString()
        tripPackage = pkg
        if (previous == pkg) previous = null
        // Zpět dostane jen okno, se kterým se pracuje; jinak by zavřelo aplikaci pod ním.
        if (active()?.packageName?.toString() == pkg) back() else reopen()
        main.postDelayed({ if (active()?.packageName?.toString() == pkg || find() != null) reopen() }, AFTER_BACK)
        main.postDelayed({
            closing = false
            note((if (find() == null) "zavřeno" else "NEPODAŘILO SE ZAVŘÍT") + " · $pkg · $lastScreen")
        }, AFTER_ALL)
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

    private fun ignored(pkg: String) = pkg == context.packageName || pkg == "com.android.systemui"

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
            n.contentDescription?.let { out += it.toString() }
            for (k in 0 until n.childCount) n.getChild(k)?.let { queue += it }
        }
        return out
    }

    /** Cizí okno, které se nezavíralo: zapíše se jen název obrazovky a kolik textů z ní jde přečíst, texty ne. */
    private fun record() {
        val root = active()
        val pkg = root?.packageName?.toString()
        if (pkg != null && ignored(pkg)) return
        val name = if (pkg == null || lastScreen.startsWith("$pkg/")) lastScreen else pkg
        if (name.isEmpty()) return
        val found = if (root == null) "obsah nejde číst" else texts(root).let { "textů ${it.size}, shoda ${signs(it)}" }
        note("$name · $found")
    }

    private fun note(what: String) {
        if (_log.value.firstOrNull()?.substringAfter(" · ") == what) return
        val time = java.text.SimpleDateFormat("H:mm:ss", java.util.Locale("cs")).format(java.util.Date())
        _log.value = (listOf("$time · $what") + _log.value).take(LOG_SIZE)
        try { Prefs.shared().edit().putString(KEY_LOG, _log.value.joinToString("\n")).apply() } catch (e: Exception) { }
    }

    companion object {
        private const val VENDOR = "com.qf."
        private const val KEY = "trip_guard"
        private const val KEY_LOG = "trip_guard_log"
        private const val LOG_SIZE = 6
        private const val AFTER_BACK = 500L
        private const val AFTER_ALL = 1500L
        private const val MAX_NODES = 300
        private val CHECKS = longArrayOf(0, 150, 400, 900, 1800)
        /** Texty z fotky rádia 25. 12. 2026, bez háčků a čárek; stačí dva, jednotlivě by mohly být i v nabídce výrobce. */
        private val SIGNS = listOf("ridici pocitac", "informace o rizeni", "okamzita spotreba paliva", "casovani funkce start stop")

        private val _enabled = MutableStateFlow(true)
        val enabled: StateFlow<Boolean> = _enabled
        private val _log = MutableStateFlow<List<String>>(emptyList())
        /** Poslední cizí obrazovky a co s nimi Dash udělal (nejnovější první), pro Nastavení › Lišty. */
        val log: StateFlow<List<String>> = _log

        /** Aplikace otevřená z Dashe schválně; ta zůstane, dokud ji nevystřídá jiná. */
        @Volatile private var openedByUser: String? = null

        fun opening(pkg: String) { openedByUser = pkg }

        fun init() {
            try {
                _enabled.value = Prefs.shared().getBoolean(KEY, true)
                _log.value = Prefs.shared().getString(KEY_LOG, "").orEmpty().split("\n").filter { it.isNotBlank() }
            } catch (e: Exception) { }
        }

        fun set(on: Boolean) {
            _enabled.value = on
            Prefs.shared().edit().putBoolean(KEY, on).apply()
        }

        private val marks = Regex("\\p{Mn}+")
        private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(marks, "")
            .replace('\u00A0', ' ').trim().lowercase(java.util.Locale.ROOT)

        private fun signs(texts: List<String>): Int = texts.map(::plain).let { t -> SIGNS.count { s -> t.any { it.contains(s) } } }

        fun isTrip(texts: List<String>): Boolean = signs(texts) >= 2
    }
}

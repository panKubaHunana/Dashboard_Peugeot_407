package cz.kuba.dash407.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import cz.kuba.dash407.MainActivity

/**
 * 6.0.2 (převzato ze 4.5): spuštění Dash 407 po zapnutí rádia. Řada 6.0 vychází z 3.0.2, kde tato část chyběla.
 * Android výchozí aplikaci „Domů“ po startu sám neotevře, když ji firmware rádia přebije vlastní aplikací,
 * proto Dash otevírá sám: 1) BOOT_COMPLETED a rychlý start, 2) rozsvícení displeje (služba Jízda a služba lišt),
 * 3) start služby lišt. Android 10 zakazuje otevírat okna z pozadí bez „Zobrazit přes jiné aplikace“.
 */
object AutoStart {
    private const val KEY_ON = "autostart_on"
    private const val KEY_LAST = "autostart_last"
    private var lastLaunch = 0L

    fun canDrawOverlays(context: Context): Boolean = try { Settings.canDrawOverlays(context) } catch (e: Exception) { false }

    fun enabled(): Boolean = try { Prefs.shared().getBoolean(KEY_ON, true) } catch (e: Exception) { true }

    fun setEnabled(on: Boolean) {
        try { Prefs.shared().edit().putBoolean(KEY_ON, on).apply() } catch (e: Exception) { }
    }

    fun launch(context: Context, reason: String) {
        try {
            Prefs.init(context.applicationContext)
            if (!enabled()) return
            val now = SystemClock.elapsedRealtime()
            if (lastLaunch != 0L && now - lastLaunch < 15_000) return
            lastLaunch = now
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
            Prefs.shared().edit().putString(KEY_LAST, reason + " " + java.text.SimpleDateFormat("d. M. H:mm:ss", java.util.Locale("cs")).format(java.util.Date())).apply()
        } catch (e: Exception) {
            try { Prefs.shared().edit().putString(KEY_LAST, "$reason: ${e.message}").apply() } catch (e2: Exception) { }
        }
    }

    fun last(): String = try { Prefs.shared().getString(KEY_LAST, "") ?: "" } catch (e: Exception) { "" }

    /** Příjem rozsvícení displeje (registruje se za běhu ve službách). */
    val wake = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { launch(context, "probuzení") }
    }

    fun wakeFilter() = android.content.IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
    }
}

/** Příjem hlášení o startu systému. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AutoStart.launch(context, intent.action?.substringAfterLast('.') ?: "start")
        // Služba Jízda pak hlídá rozsvícení displeje (rádio se často jen uspává).
        try { cz.kuba.dash407.service.DriveService.start(context) } catch (e: Exception) { }
    }
}

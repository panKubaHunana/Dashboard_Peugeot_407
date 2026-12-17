package cz.kuba.dash407.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import cz.kuba.dash407.MainActivity

/**
 * 4.5: spuštění Dash 407 po zapnutí rádia. Android výchozí aplikaci „Domů“ po startu sám neotevře, když ji
 * firmware rádia přebije vlastní aplikací, proto Dash otevírá sám z těchto míst:
 * 1) příjem BOOT_COMPLETED (restart rádia), 2) služba přístupnosti horní lišty (systém ji spouští po startu),
 * 3) rozsvícení displeje po uspání (viz TopBarService).
 * Android 10 zakazuje otevírat okna z pozadí, pokud aplikace nemá povolené „Zobrazit přes jiné aplikace“.
 */
object AutoStart {
    private var lastLaunch = 0L

    fun canDrawOverlays(context: Context): Boolean = try { Settings.canDrawOverlays(context) } catch (e: Exception) { false }

    fun launch(context: Context, reason: String) {
        try {
            Prefs.init(context.applicationContext)
            if (!Opts.autoStart.value) return
            // 5.0.2: během hovoru Dash nikdy nevytahovat před telefon rádia (rozsvícení displeje při hovoru
            // jinak přikryje obrazovku telefonu – černá obrazovka).
            if (inCall(context)) {
                Prefs.shared().edit().putString("autostart_last", "$reason: přeskočeno (hovor)").apply()
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (lastLaunch != 0L && now - lastLaunch < 15_000) return
            lastLaunch = now
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
            Prefs.shared().edit().putString("autostart_last", reason + " " + java.text.SimpleDateFormat("d. M. H:mm:ss", java.util.Locale("cs")).format(java.util.Date())).apply()
        } catch (e: Exception) {
            try { Prefs.shared().edit().putString("autostart_last", "$reason: ${e.message}").apply() } catch (e2: Exception) { }
        }
    }

    /** Probíhá nebo se vytáčí hovor (režim zvuku, nebo hovor zadaný přes Dash). */
    fun inCall(context: Context): Boolean = try {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val m = am.mode
        m == android.media.AudioManager.MODE_IN_CALL || m == android.media.AudioManager.MODE_IN_COMMUNICATION ||
            m == android.media.AudioManager.MODE_RINGTONE || CallState.state.value.active
    } catch (e: Exception) { false }

    fun last(): String = try { Prefs.shared().getString("autostart_last", "") ?: "" } catch (e: Exception) { "" }
}

/** Příjem hlášení o startu systému. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AutoStart.launch(context, intent.action?.substringAfterLast('.') ?: "start")
    }
}

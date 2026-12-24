package cz.kuba.dash407.car

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import cz.kuba.dash407.data.Prefs

/** Vlastnost systému, kterou nastavuje firmware rádia; null = chybí nebo je prázdná. */
@SuppressLint("PrivateApi")
internal fun radioProp(name: String): String? = try {
    (Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, name) as? String)
        ?.takeIf { it.isNotEmpty() }
} catch (e: Throwable) {
    null
}

/**
 * 6.0.4: rádio K706 má vlastní volbu spouštěče (persist.sys.qf.launcher). Tu otevírá po startu, po probuzení
 * i tlačítkem Domů a na výchozí aplikaci Androidu se neptá. Změnu dělá nastavení rádia na požádání
 * zprávou SET_LAUNCHER, stejně jako jeho vlastní výběr; rádio se při ní může restartovat, proto jen na klepnutí.
 */
object RadioLauncher {
    private const val PROP = "persist.sys.qf.launcher"
    private const val ACTION = "com.qf.action.SET_LAUNCHER"
    private const val EXTRA = "packageName"
    private const val KEY_ORIGINAL = "radio_launcher_original"

    /** Balíček, který rádio po startu otevírá; null = rádio takovou volbu nemá. */
    fun current(): String? = radioProp(PROP)

    fun original(): String? = Prefs.shared().getString(KEY_ORIGINAL, null)

    fun useDash(c: Context) {
        val now = current() ?: return
        if (now == c.packageName) return
        // Zapsat hned: rádio se po změně může restartovat.
        Prefs.shared().edit().putString(KEY_ORIGINAL, now).commit()
        ask(c, c.packageName)
    }

    fun giveBack(c: Context) = original()?.let { ask(c, it) }

    private fun ask(c: Context, pkg: String) = c.sendBroadcast(Intent(ACTION).putExtra(EXTRA, pkg))
}

package cz.kuba.dash407.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Skrytí lišt rádia systémovým nastavením „policy_control“ (celoobrazovkový režim jen pro Dash 407).
 * Funguje do Androidu 10 a jen s oprávněním WRITE_SECURE_SETTINGS, které se přidělí jednou přes ADB:
 *   adb shell pm grant cz.kuba.dash407 android.permission.WRITE_SECURE_SETTINGS
 */
object Bars {
    private const val KEY = "policy_control"

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** Systém tento způsob podporuje (Android 10 a starší). */
    val supported: Boolean get() = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q

    fun current(context: Context): String? = try { Settings.Global.getString(context.contentResolver, KEY) } catch (e: Exception) { null }

    /**
     * Zapíše nastavení podle přepínačů; vrací text výsledku pro diagnostiku.
     * [topBar]: běží vlastní horní lišta Dash 407 (4.0) – lišta rádia se pak schová pro všechny aplikace.
     */
    fun applySystem(context: Context?, hideTop: Boolean, hideBottom: Boolean, topBar: Boolean = false, bottomBar: Boolean = false): String {
        if (context == null) return "bez okna"
        if (!hasPermission(context)) return "chybí oprávnění (ADB)"
        val pkg = context.packageName
        val parts = ArrayList<String>()
        // 6.0.2: lišta Dash 407 dole = lišta klimatizace rádia se schová všude (video z auta ukázalo, že
        // immersive.navigation ji opravdu schová) a naše lišta leží na jejím místě – dřív byly vidět obě.
        when {
            topBar || bottomBar -> {
                if (topBar) parts.add("immersive.status=*") else if (hideTop) parts.add("immersive.status=$pkg")
                if (bottomBar) parts.add("immersive.navigation=*") else if (hideBottom) parts.add("immersive.navigation=$pkg")
            }
            hideTop && hideBottom -> parts.add("immersive.full=$pkg")
            hideTop -> parts.add("immersive.status=$pkg")
            hideBottom -> parts.add("immersive.navigation=$pkg")
        }
        val value = parts.joinToString(":").ifEmpty { null }
        return try {
            val cur = current(context)
            if (value == cur) return "beze změny"
            if (value == null) {
                // Mazat jen to, co zapsal Dash 407 – nastavení jiné aplikace nebo firmwaru zůstane.
                if (cur.isNullOrBlank() || !(cur.contains(pkg) || cur.contains("immersive.status=*") || cur.contains("immersive.navigation=*"))) return "beze změny"
            }
            Settings.Global.putString(context.contentResolver, KEY, value)
            if (value == null) "vypnuto" else "nastaveno: $value"
        } catch (e: Exception) {
            "nepovedlo se: ${e.message}"
        }
    }
}

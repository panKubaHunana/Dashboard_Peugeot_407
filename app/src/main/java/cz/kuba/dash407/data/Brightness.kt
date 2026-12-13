package cz.kuba.dash407.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * 4.0: jas obrazovky rádia pro okno Rychlé nastavení.
 * Systémový jas jde měnit s oprávněním „Změna nastavení systému“ (jednou povolit v Androidu).
 * Bez něj se změní aspoň jas, dokud je Dash 407 vpředu (jas okna aplikace).
 */
object Brightness {
    private const val MAX = 255
    private const val MIN = 5

    fun canWrite(context: Context): Boolean = try { Settings.System.canWrite(context) } catch (e: Exception) { false }

    /** Jas v procentech 0–100. */
    fun percent(context: Context): Int {
        val v = try { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { 160 }
        return ((v - MIN) * 100f / (MAX - MIN)).toInt().coerceIn(0, 100)
    }

    /** Nastaví systémový jas; vrací false, když chybí oprávnění. */
    fun set(context: Context, percent: Int): Boolean {
        if (!canWrite(context)) return false
        val v = (MIN + (MAX - MIN) * percent.coerceIn(0, 100) / 100f).toInt()
        return try {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, v)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Otevře v Androidu povolení „Změna nastavení systému“ pro Dash 407. */
    fun askPermission(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            try { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) { }
        }
    }
}

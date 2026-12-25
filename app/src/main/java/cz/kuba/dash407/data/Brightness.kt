package cz.kuba.dash407.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import cz.kuba.dash407.car.radioProp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 6.0.9: jas obrazovky rádia pro panel jasu (tah dolů z horní lišty). Mění systémový jas Androidu,
 * k tomu je potřeba jednou povolit „Změna nastavení systému“.
 */
object Brightness {
    private const val MAX = 255
    /** Nikdy ne na nulu: se zhasnutým podsvícením rádio zahazuje dotyky. */
    private const val MIN = 10

    private val _last = MutableStateFlow("")
    /** Poslední změna pro Nastavení › Lišty. */
    val last: StateFlow<String> = _last

    /** Oko vnímá tmavé stupně citlivěji, proto druhá mocnina: jemné kroky dole, větší nahoře. */
    fun toSystem(percent: Int): Int {
        val f = percent.coerceIn(0, 100) / 100f
        return Math.round(MIN + (MAX - MIN) * f * f)
    }

    fun toPercent(system: Int): Int =
        Math.round(100 * kotlin.math.sqrt((system - MIN).coerceIn(0, MAX - MIN) / (MAX - MIN).toFloat()))

    fun canWrite(context: Context): Boolean = try { Settings.System.canWrite(context) } catch (e: Exception) { false }

    private fun system(context: Context): Int? =
        try { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) } catch (e: Exception) { null }

    /** Současný jas 0–100. */
    fun percent(context: Context): Int = toPercent(system(context) ?: 128)

    /** Nastaví systémový jas a vypne automatický; false = nepovedlo se. */
    fun set(context: Context, percent: Int): Boolean {
        val want = toSystem(percent)
        val ok = try {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, want)
        } catch (e: Exception) {
            false
        }
        return ok
    }

    /** Zapíše, co po posunutí hlásí Android a co samo rádio (když jas v autě nereaguje, je vidět proč). */
    fun note(context: Context, percent: Int) {
        fun prop(name: String) = radioProp(name)?.takeIf { it.isNotBlank() } ?: "–"
        _last.value = java.text.SimpleDateFormat("H:mm:ss", java.util.Locale("cs")).format(java.util.Date()) +
            " · $percent % · Android ${system(context) ?: "–"} / $MAX (chtěl ${toSystem(percent)})" +
            " · rádio ${prop("sys.xl.backlight.percent")} / ${prop("persist.sys.qf.brightness")}"
    }

    /** Otevře v Androidu povolení „Změna nastavení systému“ pro Dash 407. */
    fun askPermission(context: Context) {
        val app = Uri.parse("package:" + context.packageName)
        for (i in listOf(
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, app),
            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        )) try {
            context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
        } catch (e: Exception) { }
    }
}

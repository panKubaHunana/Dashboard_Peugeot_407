package cz.kuba.dash407.nav

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.mutableStateOf
import cz.kuba.dash407.MainActivity

/**
 * Plnohodnotná aplikace Mapy.com v plovoucím okně nad plochou Navigace (jako v Meridianu).
 *
 * Android neumí vložit cizí aplikaci dovnitř jiné aplikace (ActivityView je jen pro systémové
 * aplikace podepsané klíčem výrobce) a do obrazu v obraze (PiP) se může přepnout jen aplikace
 * sama. Jediná cesta bez rootu je okno „freeform“: Mapy.com se spustí jako samostatné okno
 * s přesnou polohou a velikostí (ActivityOptions.setLaunchBounds).
 *
 * Okna freeform musí být v rádiu zapnutá (jednou, pak restart rádia):
 *   adb shell settings put global enable_freeform_support 1
 *   adb shell settings put global force_resizable_activities 1
 * Když má Dash 407 oprávnění WRITE_SECURE_SETTINGS (stejné jako pro skrytí lišt), zapne je sám.
 */
object MapyWindow {
    /** 5.1: plovoucí okna (freeform) jsou vypnutá, aplikace se otevírají normálně na celou obrazovku. */
    const val DISABLED = true

    private const val FREEFORM = "enable_freeform_support"
    private const val RESIZABLE = "force_resizable_activities"
    /** WindowConfiguration.WINDOWING_MODE_FREEFORM (skrytá konstanta Androidu). */
    private const val WINDOWING_MODE_FREEFORM = 5

    /** Navigace zapnutá vypínačem na ploše (okno s Mapy.com). */
    val on = mutableStateOf(false)

    /** Poslední text o výsledku (zobrazí se ve widgetu). */
    val status = mutableStateOf<String?>(null)

    private fun global(context: Context, key: String): Int =
        try { Settings.Global.getInt(context.contentResolver, key, 0) } catch (e: Exception) { 0 }

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    /** Rádio umí okna freeform (vlastnost systému, nebo zapnuté nastavení – to platí až po restartu). */
    fun supported(context: Context): Boolean =
        !DISABLED && (context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) ||
            global(context, FREEFORM) != 0)

    /** Zapne okna freeform v nastavení systému. Vrací text pro uživatele. */
    fun enable(context: Context): String {
        if (DISABLED) return "Plovoucí okna jsou ve verzi 5.1 vypnutá"
        if (!hasPermission(context)) return "Chybí oprávnění – okna zapni jednou přes ADB (návod v Nastavení › Navigace)"
        return try {
            Settings.Global.putInt(context.contentResolver, FREEFORM, 1)
            Settings.Global.putInt(context.contentResolver, RESIZABLE, 1)
            "Okna zapnuta – restartuj rádio (vypni a zapni zapalování)"
        } catch (e: Exception) {
            "Okna se nepodařilo zapnout: ${e.message}"
        }
    }

    /** Text pro diagnostiku v Nastavení. */
    fun diagnostics(context: Context): String {
        val feature = context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
        return "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · okna freeform: " +
            (if (feature) "ano (systém)" else if (global(context, FREEFORM) != 0) "zapnuto v nastavení" else "vypnuto") +
            " · oprávnění: " + (if (hasPermission(context)) "ano" else "ne") +
            " · Mapy.com: " + (if (Mapy.isInstalled(context)) "nainstalované" else "chybí")
    }

    /** Android 10 a starší: povolí volání skrytých metod (setLaunchWindowingMode). */
    private fun allowHidden() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) return
        try {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod", String::class.java, arrayOf<Class<*>>()::class.java
            )
            val vmRuntime = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getMethod.invoke(vmRuntime, "getRuntime", null) as java.lang.reflect.Method
            val setExemptions = getMethod.invoke(
                vmRuntime, "setHiddenApiExemptions", arrayOf<Class<*>>(Array<String>::class.java)
            ) as java.lang.reflect.Method
            setExemptions.invoke(getRuntime.invoke(null), arrayOf("L"))
        } catch (e: Throwable) {
            // Bez výjimky to zkusíme jen s polohou okna.
        }
    }

    private fun options(bounds: Rect): ActivityOptions {
        val o = ActivityOptions.makeBasic()
        o.setLaunchBounds(bounds)
        allowHidden()
        try {
            ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                .invoke(o, WINDOWING_MODE_FREEFORM)
        } catch (e: Throwable) {
            // Systém metodu nepustil; s polohou okna freeform většinou stačí.
        }
        return o
    }

    /**
     * Otevře Mapy.com v okně s danou polohou na obrazovce (pixely).
     * Bez podpory oken se aplikace otevře na celou obrazovku.
     */
    fun open(context: Context, bounds: Rect) {
        val intent = context.packageManager.getLaunchIntentForPackage(Mapy.APP)
        if (intent == null) {
            status.value = "Aplikace Mapy.com není v rádiu nainstalovaná"
            on.value = false
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!supported(context)) {
            status.value = "Okna nejsou v rádiu zapnutá – Mapy.com se otevřely na celou obrazovku"
            try { context.startActivity(intent) } catch (e: Exception) { }
            return
        }
        try {
            context.startActivity(intent, options(bounds).toBundle())
            status.value = null
        } catch (e: Exception) {
            status.value = "Okno se nepodařilo otevřít: ${e.message}"
            try { context.startActivity(intent) } catch (e2: Exception) { }
        }
    }

    /**
     * 4.0: Rychlá navigace – Mapy.com spustí navigaci na adresu (nebo hledání, např. „čerpací stanice“)
     * v plovoucím okně nad plochou; bez podpory oken na celou obrazovku.
     */
    fun navigate(context: Context, query: String) {
        NavTrip.start(query) // 4.1: vlastní trasa pro údaje pod oknem, když je Mapy.com v oznámení neukazují
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(query)))
            .setPackage(Mapy.APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        on.value = true
        try {
            if (supported(context)) context.startActivity(intent, options(defaultBounds(context)).toBundle())
            else context.startActivity(intent)
            status.value = null
        } catch (e: Exception) {
            on.value = false
            status.value = "Aplikace Mapy.com není v rádiu nainstalovaná"
            android.widget.Toast.makeText(context, "Aplikace Mapy.com není v rádiu nainstalovaná", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /** Výchozí plovoucí okno nad plochou (pod horní lištou, nad spodní lištou rádia), v pixelech. */
    fun defaultBounds(context: Context): Rect {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val top = (h * 0.19f).toInt()
        val bottom = (h * 0.82f).toInt()
        return Rect((w * 0.04f).toInt(), top, w - (w * 0.04f).toInt(), bottom)
    }

    /**
     * 4.0: libovolná aplikace v plovoucím okně (seznam Aplikace, horní lišta).
     * Vrací false, když rádio okna neumí – pak se má aplikace spustit normálně.
     */
    fun openPackage(context: Context, pkg: String, bounds: Rect = defaultBounds(context)): Boolean {
        if (!supported(context)) return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent, options(bounds).toBundle())
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Schová okno Mapy.com: Dash 407 se vrátí dopředu přes celou obrazovku (Mapy.com běží dál). */
    fun hide(context: Context) {
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        } catch (e: Exception) {
            // Dash už je vpředu.
        }
    }
}

package cz.kuba.dash407.data

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class AppEntry(val label: String, val packageName: String, val icon: ImageBitmap?)

/** Nainstalované aplikace, které jdou spustit. */
object AppsRepo {
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps

    private val scope = CoroutineScope(Dispatchers.IO)

    fun reload(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val pm = app.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val seen = HashSet<String>()
            val list = ArrayList<AppEntry>()
            for (info in pm.queryIntentActivities(intent, 0)) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == app.packageName || !seen.add(pkg)) continue
                val icon = try {
                    info.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
                } catch (e: Exception) {
                    null
                }
                list.add(AppEntry(info.loadLabel(pm).toString(), pkg, icon))
            }
            _apps.value = list.sortedBy { it.label.lowercase() }
        }
    }

    private val _floating = MutableStateFlow(true)
    /** 4.0: aplikace ze seznamu se otevírají v plovoucím okně nad plochou (když to rádio umí). */
    val floating: StateFlow<Boolean> = _floating
    private var floatingLoaded = false

    fun floatingInit() {
        if (floatingLoaded) return
        floatingLoaded = true
        _floating.value = try { Prefs.shared().getBoolean("apps_floating", true) } catch (e: Exception) { true }
    }

    fun setFloating(on: Boolean) {
        _floating.value = on
        try { Prefs.shared().edit().putBoolean("apps_floating", on).apply() } catch (e: Exception) { }
    }

    fun launch(context: Context, packageName: String) {
        floatingInit()
        if (_floating.value && cz.kuba.dash407.nav.MapyWindow.openPackage(context, packageName)) return
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // Aplikace mezitím zmizela nebo ji nejde spustit.
        }
    }
}

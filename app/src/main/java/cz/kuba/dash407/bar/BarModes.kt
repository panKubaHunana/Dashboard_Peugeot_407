package cz.kuba.dash407.bar

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Co je na horní nebo spodní straně obrazovky: lišta rádia, naše lišta přes ni, nebo nic. */
enum class BarMode { RADIO, DASH, HIDDEN }

/**
 * 5.3: jediné místo, kde se rozhoduje o lištách. Nahrazuje dřívější tři oddělené volby
 * (vypínač horní lišty Dash 407, „Skrýt horní lištu“ a „Skrýt spodní lištu“).
 * Starší nastavení se při prvním spuštění převedou.
 */
object BarModes {
    private const val PREF = "dash_bars"

    private val _top = MutableStateFlow(BarMode.RADIO)
    val top: StateFlow<BarMode> = _top
    private val _bottom = MutableStateFlow(BarMode.RADIO)
    val bottom: StateFlow<BarMode> = _bottom
    private val _climateKeys = MutableStateFlow(true)
    /** 6.6: velká tlačítka spodní lišty ovládají klimatizaci (true), nebo jsou to zkratky aplikací. */
    val climateKeys: StateFlow<Boolean> = _climateKeys

    @Volatile private var loaded = false

    private fun parse(s: String?): BarMode? = BarMode.values().firstOrNull { it.name == s }

    fun init(c: Context) {
        if (loaded) return
        val app = c.applicationContext
        val p = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val old = app.getSharedPreferences("dash407", Context.MODE_PRIVATE)
        val oldDash = app.getSharedPreferences("dash_topbar", Context.MODE_PRIVATE).getBoolean("wanted", false)
        _top.value = parse(p.getString("top", null)) ?: when {
            oldDash -> BarMode.DASH
            old.getBoolean("hide_top_bar", false) -> BarMode.HIDDEN
            else -> BarMode.RADIO
        }
        _bottom.value = parse(p.getString("bottom", null)) ?: when {
            oldDash -> BarMode.DASH
            old.getBoolean("hide_bottom_bar", false) -> BarMode.HIDDEN
            else -> BarMode.RADIO
        }
        _climateKeys.value = p.getBoolean("climate_keys", true)
        loaded = true
    }

    fun setClimateKeys(c: Context, on: Boolean) {
        init(c)
        _climateKeys.value = on
        c.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("climate_keys", on).apply()
    }

    val anyDash: Boolean get() = _top.value == BarMode.DASH || _bottom.value == BarMode.DASH

    fun set(c: Context, topSide: Boolean, mode: BarMode) {
        init(c)
        if (topSide) _top.value = mode else _bottom.value = mode
        save(c)
        TopBar.setWanted(c, anyDash)
    }

    /** Pojistka (podržení Domů): naše lišty pryč, lišty rádia zpět. */
    fun dashOff(c: Context) {
        init(c)
        if (_top.value == BarMode.DASH) _top.value = BarMode.RADIO
        if (_bottom.value == BarMode.DASH) _bottom.value = BarMode.RADIO
        save(c)
        TopBar.setWanted(c, false)
    }

    private fun save(c: Context) {
        c.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("top", _top.value.name).putString("bottom", _bottom.value.name).apply()
    }
}

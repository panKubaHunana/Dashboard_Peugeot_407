package cz.kuba.dash407.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 6.0.10: co se dělo při posledních hovorech (příkazy rádiu, stav displeje) – pro Nastavení › Telefon a kontakty.
 * Přežije restart. Jména ani čísla se nezapisují.
 */
object CallLog {
    private const val KEY = "call_log"
    private const val SIZE = 14
    private var loaded = false

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    /** Nejnovější první. */
    val lines: StateFlow<List<String>> = _lines

    fun load() {
        if (loaded) return
        try {
            _lines.value = Prefs.shared().getString(KEY, "").orEmpty().split("\n").filter { it.isNotBlank() }
            loaded = true
        } catch (e: Exception) { }
    }

    fun add(what: String) {
        load()
        val time = SimpleDateFormat("d. M. H:mm:ss", Locale("cs")).format(Date())
        _lines.value = (listOf("$time · $what") + _lines.value).take(SIZE)
        try { Prefs.shared().edit().putString(KEY, _lines.value.joinToString("\n")).apply() } catch (e: Exception) { }
    }
}

package cz.kuba.dash407.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Poslední potíže, které aplikace sama překonala (dřív se tiše zahodily). Drží se jen v paměti
 * do vypnutí aplikace a ukazuje je Nastavení › Záznam pádů.
 */
object Diag {
    private const val KEEP = 12
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    /** Od nejnovějšího. */
    val lines: StateFlow<List<String>> = _lines

    @Synchronized
    fun log(what: String, e: Throwable? = null) {
        val text = what + (e?.let { ": " + (it.message ?: it.javaClass.simpleName) } ?: "")
        // Stejná potíž dokola nesmí vytlačit ostatní.
        val rest = _lines.value.filter { it.substringAfter(" · ") != text }
        _lines.value = (listOf(SimpleDateFormat("d. M. HH:mm", Locale.ROOT).format(Date()) + " · " + text) + rest).take(KEEP)
    }
}

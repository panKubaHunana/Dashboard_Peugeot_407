package cz.kuba.dash407.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 4.0: volby z nového Nastavení (Chování aplikace, Diagnostika, Kniha jízd, Servis).
 * Hodnoty se načtou až při prvním použití (Prefs už jsou v tu chvíli připravené).
 */
object Opts {
    class Bool(private val key: String, private val def: Boolean) {
        private val f by lazy { MutableStateFlow(try { Prefs.shared().getBoolean(key, def) } catch (e: Exception) { def }) }
        val flow: StateFlow<Boolean> get() = f
        val value: Boolean get() = f.value
        fun set(v: Boolean) { f.value = v; try { Prefs.shared().edit().putBoolean(key, v).apply() } catch (e: Exception) { } }
    }

    class Num(private val key: String, private val def: Int) {
        private val f by lazy { MutableStateFlow(try { Prefs.shared().getInt(key, def) } catch (e: Exception) { def }) }
        val flow: StateFlow<Int> get() = f
        val value: Int get() = f.value
        fun set(v: Int) { f.value = v; try { Prefs.shared().edit().putInt(key, v).apply() } catch (e: Exception) { } }
    }

    class Str(private val key: String, private val def: String) {
        private val f by lazy { MutableStateFlow(try { Prefs.shared().getString(key, def) ?: def } catch (e: Exception) { def }) }
        val flow: StateFlow<String> get() = f
        val value: String get() = f.value
        fun set(v: String) { f.value = v; try { Prefs.shared().edit().putString(key, v).apply() } catch (e: Exception) { } }
    }

    /** 4.5: po zapnutí rádia (start systému, probuzení displeje) otevřít Dash 407. */
    val autoStart = Bool("opt_autostart", true)
    /** Pípnutí při otevřených dveřích za jízdy, přehřátí, nízkém napětí a novém chybovém kódu. */
    val soundAlerts = Bool("opt_sound_alerts", true)
    /** 10 s po nastartování načíst chybové kódy a monitory. */
    val diagAuto = Bool("opt_diag_auto", true)
    /** Upozornění (toast) na nový chybový kód. */
    val diagNotify = Bool("opt_diag_notify", true)
    /** Jízdy pod touto délkou (m) se do knihy nezapisují. */
    val logMinM = Num("opt_log_min_m", 100)
    val logAuto = Bool("opt_log_auto", true)
    /** off, day, week, month */
    val exportEvery = Str("opt_export_every", "off")
    val lastExport = Num("opt_last_export_day", 0)
    /** Export knihy jízd do soukromého repozitáře GitHub po nastartování. */
    val ghExport = Bool("opt_gh_export", false)
    val ghRepo = Str("opt_gh_repo", "")
    val ghToken = Str("opt_gh_token", "")
    val fuelRise = Bool("opt_fuel_rise", true)
    val serviceWatch = Bool("opt_service_watch", true)
    /** Datum ve tvaru 2027-03-31; prázdné = nezadáno. */
    val stkDate = Str("opt_stk_date", "")
    val serviceDate = Str("opt_service_date", "")
    /** Rychlá navigace: cíle 3 a 4 (název|ikona|adresa). Cíle 1 a 2 jsou adresy Domů a Práce. */
    val nav3 = Str("opt_nav3", "Čerpací stanice|fuel|čerpací stanice")
    val nav4 = Str("opt_nav4", "Parkoviště|park|parkoviště")
    val nav1Name = Str("opt_nav1_name", "Domů")
    val nav2Name = Str("opt_nav2_name", "Práce")
}

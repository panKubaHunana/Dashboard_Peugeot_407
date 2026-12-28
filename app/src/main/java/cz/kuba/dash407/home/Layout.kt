package cz.kuba.dash407.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import cz.kuba.dash407.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Pět ploch uspořádaných do kříže: střed a čtyři strany. */
enum class Slot(val dx: Int, val dy: Int, val where: String) {
    CENTER(0, 0, "uprostřed"),
    UP(0, -1, "nahoře"),
    DOWN(0, 1, "dole"),
    LEFT(-1, 0, "vlevo"),
    RIGHT(1, 0, "vpravo"),
    /** Speciální plocha Menu pod plochou „dole“ – nemá widgety, nahrazuje spodní lištu. */
    MENU(0, 2, "menu");

    companion object {
        fun at(dx: Int, dy: Int): Slot? = values().firstOrNull { it.dx == dx && it.dy == dy }
    }
}

/** Jeden widget na ploše: typ a obdélník v mřížce (sloupec, řádek, šířka, výška). */
data class Cell(
    val id: String,
    val type: String,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val scale: Float = 1f
) {
    fun overlaps(o: Cell): Boolean = x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
}

data class Page(val slot: Slot, val name: String, val enabled: Boolean, val cells: List<Cell>)

/** Rozložení všech ploch, uložené jako JSON. */
object LayoutStore {
    /** 24 sloupců; počet řádků se dopočítá z tvaru plochy, aby buňky byly čtverce (verze 2.11). */
    const val COLS = 24
    private const val ROWS_KEY = "layout_rows"
    /** Počet řádků mřížky; mění se jen při změně tvaru plochy (např. skryté lišty rádia). */
    var ROWS by androidx.compose.runtime.mutableIntStateOf(32)
        private set
    /**
     * Výchozí rozložení podle Kubova Sandboxu (6.0.1) už bylo nasazeno. Dřívější převody mřížek z verzí 2.x
     * ve verzi 7.0 zmizely: tenhle krok stejně všechny plochy nahradí, takže na jejich výsledku nezáleželo.
     */
    private const val DEFAULTS_FLAG = "layout_all_v601"
    private const val KEY = "layout_v1"

    private val _pages = MutableStateFlow(defaults())
    val pages: StateFlow<List<Page>> = _pages
    private var loaded = false

    fun init() {
        if (loaded) return
        loaded = true
        ROWS = try { Prefs.shared().getInt(ROWS_KEY, 32) } catch (e: Exception) { 32 }
        val raw = try { Prefs.shared().getString(KEY, null) } catch (e: Exception) { null }
        if (raw == null) {
            // Nová instalace: výchozí rozložení už je v aktuální mřížce.
            _pages.value = defaults()
            try {
                // Bez příznaku by první vlastní úpravy ploch při dalším startu přepsalo výchozí rozložení.
                Prefs.shared().edit().putBoolean(DEFAULTS_FLAG, true).apply()
            } catch (e: Exception) { }
            return
        }
        try {
            val a = JSONArray(raw)
            val list = ArrayList<Page>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val slot = Slot.valueOf(o.getString("slot"))
                val cs = o.getJSONArray("cells")
                val cells = (0 until cs.length()).map {
                    val c = cs.getJSONObject(it)
                    Cell(
                        c.getString("id"), c.getString("type"),
                        c.getInt("x"), c.getInt("y"), c.getInt("w"), c.getInt("h"),
                        c.optDouble("scale", 1.0).toFloat()
                    )
                }
                list.add(Page(slot, o.optString("name", slot.where), o.optBoolean("enabled", true), cells))
            }
            // Chybějící plochy doplníme z výchozího rozložení.
            val merged = defaults().map { d -> list.firstOrNull { it.slot == d.slot } ?: d }
            _pages.value = merged.map { if (it.slot == Slot.CENTER) it.copy(enabled = true) else it }
            migrateDefaults()
            migrateRemoved()
        } catch (e: Exception) {
            // Poškozené rozložení: aplikace se ukáže s výchozím, původní text zůstane uložený stranou.
            cz.kuba.dash407.data.Diag.log("rozložení ploch nejde načíst", e)
            _pages.value = defaults()
            try { Prefs.shared().edit().putString(KEY + "_poskozene", raw).apply() } catch (e: Exception) { }
        }
    }

    fun page(slot: Slot): Page = _pages.value.first { it.slot == slot }

    /**
     * 3.0.4: odstraněné widgety (Stav vozu, Napětí, Navigace, GPS, Počasí, Palubní počítač, stará Jízda)
     * se na plochách nahradí novými nebo podobnými (WidgetType.replaced). Velikost a místo zůstanou.
     * Běží při každém startu, ale ukládá jen při změně.
     */
    private fun migrateRemoved() {
        var changed = false
        _pages.value = _pages.value.map { p ->
            // Napětí na ploše, kde už je Stav vozu, by dalo dvakrát Peugeot 407SW – dostane Počítač.
            val hasCar = p.cells.any { it.type == "DOORS" || it.type == WidgetType.PEUGEOT_407SW.name }
            p.copy(cells = p.cells.map { c ->
                val to = if (c.type == "VOLTAGE" && hasCar) WidgetType.COMPUTER else WidgetType.replaced[c.type]
                if (to != null) { changed = true; c.copy(type = to.name) } else c
            })
        }
        if (changed) save()
    }

    /** 6.0.1: jednorázově všech pět ploch podle Kubova Sandboxu (19. 12. 2026); názvy a zapnutí ploch zůstanou. */
    private fun migrateDefaults() {
        if (Prefs.shared().getBoolean(DEFAULTS_FLAG, false)) return
        val d = defaults()
        _pages.value = _pages.value.map { p -> d.firstOrNull { it.slot == p.slot }?.let { p.copy(cells = it.cells) } ?: p }
        save()
        Prefs.shared().edit().putBoolean(DEFAULTS_FLAG, true).apply()
    }

    private fun edge(v: Int, from: Int, to: Int): Int = (v * to + from / 2) / from

    private fun scaleRows(c: Cell, from: Int, to: Int): Cell {
        val y = edge(c.y, from, to)
        return c.copy(y = y, h = (edge(c.y + c.h, from, to) - y).coerceAtLeast(1))
    }

    /**
     * Nový počet řádků podle tvaru plochy: všechny plochy se přepočítají (hrany úměrně),
     * takže widgety zůstanou na stejném místě a ve stejné velikosti, jen buňky jsou čtverce.
     */
    fun setRows(rows: Int) {
        val old = ROWS
        if (rows == old || rows < 8) return
        ROWS = rows
        _pages.value = _pages.value.map { p -> p.copy(cells = p.cells.map { scaleRows(it, old, rows) }) }
        save()
        try { Prefs.shared().edit().putInt(ROWS_KEY, rows).apply() } catch (e: Exception) { }
    }

    private fun save() {
        val a = JSONArray()
        for (p in _pages.value) {
            val cs = JSONArray()
            for (c in p.cells) {
                cs.put(
                    JSONObject().put("id", c.id).put("type", c.type)
                        .put("x", c.x).put("y", c.y).put("w", c.w).put("h", c.h)
                        .put("scale", c.scale.toDouble())
                )
            }
            a.put(JSONObject().put("slot", p.slot.name).put("name", p.name).put("enabled", p.enabled).put("cells", cs))
        }
        try {
            Prefs.shared().edit().putString(KEY, a.toString()).apply()
        } catch (e: Exception) {
            // Neuloženo.
        }
    }

    private fun change(slot: Slot, f: (Page) -> Page) {
        _pages.value = _pages.value.map { if (it.slot == slot) f(it) else it }
        save()
    }

    fun setCells(slot: Slot, cells: List<Cell>) = change(slot) { it.copy(cells = cells) }
    fun rename(slot: Slot, name: String) = change(slot) { it.copy(name = name.ifBlank { it.name }) }
    fun setEnabled(slot: Slot, enabled: Boolean) = change(slot) { it.copy(enabled = enabled || slot == Slot.CENTER) }

    fun resetAll() {
        _pages.value = defaults()
        save()
    }

    /** 3.0.4: widgety „v pozadí“ (Rychlá volba): leží pod ostatními, ostatní se přes ně smí položit. */
    val BACK_TYPES = setOf("PHONE_DIAL", "PHONE_DIAL_METAL")
    fun isBack(c: Cell) = c.type in BACK_TYPES
    /** 6.0 (Kuba 19. 12.): widgety „navrch“ (Počítač): průhledné, smí ležet přes jiné widgety a kreslí se nad nimi. */
    val OVER_TYPES = setOf("COMPUTER")
    fun isOver(c: Cell) = c.type in OVER_TYPES
    /** Překážejí si dva widgety? Widget v pozadí nepřekáží nikomu a nikdo nepřekáží jemu. */
    private fun blocks(a: Cell, b: Cell) = !isBack(a) && !isBack(b) && isOver(a) == isOver(b) && a.overlaps(b)

    /** Volné místo pro widget dané velikosti, nebo null. Nejdřív úplně volné, pak i přes widgety v pozadí. */
    fun findSpace(cells: List<Cell>, w: Int, h: Int, type: String = "_"): Pair<Int, Int>? {
        val tests: List<(Cell, Cell) -> Boolean> = listOf(
            { a, b -> a.overlaps(b) },
            { a, b -> if (b.type in BACK_TYPES) isBack(a) && a.overlaps(b) else blocks(a, b) }
        )
        for (test in tests) for (y in 0..ROWS - h) for (x in 0..COLS - w) {
            val probe = Cell("_", type, x, y, w, h)
            if (cells.none { test(it, probe) }) return x to y
        }
        return null
    }

    fun fits(cells: List<Cell>, c: Cell): Boolean =
        c.x >= 0 && c.y >= 0 && c.w >= 1 && c.h >= 1 && c.x + c.w <= COLS && c.y + c.h <= ROWS &&
            cells.none { it.id != c.id && blocks(it, c) }

    private var counter = 0
    fun newId(): String = "w" + System.currentTimeMillis().toString(36) + (counter++)

    // Widget zapsaný v mřížce 24 × 21 (tvar plochy rádia s lištami); řádky se přepočítají na aktuální.
    private fun f(type: WidgetType, x: Int, y: Int, w: Int, h: Int) = scaleRows(Cell(newId(), type.name, x, y, w, h), 21, ROWS)

    // 6.0.1: rozložení všech ploch podle Kubova Sandboxu (19. 12. 2026 19:58), mřížka 24 × 21.
    fun defaults(): List<Page> = listOf(
        Page(
            Slot.CENTER, "Domů", true, listOf(
                f(WidgetType.PHONE_DIAL_METAL, 0, 0, 3, 21),
                f(WidgetType.MEDIA, 11, 13, 13, 8),
                f(WidgetType.PEUGEOT_407SW, 0, 13, 11, 8),
                f(WidgetType.CLOCK, 3, 0, 7, 4),
                f(WidgetType.COMPUTER, 5, 3, 13, 10)
            )
        ),
        Page(
            Slot.UP, "Mapa", true, listOf(
                f(WidgetType.MAP, 0, 0, 24, 18),
                f(WidgetType.PHONE_DIAL_METAL, 0, 0, 3, 21),
                f(WidgetType.NAV_QUICK, 0, 18, 24, 3)
            )
        ),
        Page(
            Slot.LEFT, "Auto", true, listOf(
                f(WidgetType.M_RPM, 0, 0, 8, 4),
                f(WidgetType.M_COOLANT, 0, 4, 8, 4),
                f(WidgetType.M_BATTERY, 16, 0, 8, 4),
                f(WidgetType.M_INTAKE, 8, 4, 8, 4),
                f(WidgetType.M_MAP, 16, 4, 8, 4),
                f(WidgetType.M_LOAD, 0, 8, 8, 4),
                f(WidgetType.M_MAF, 8, 0, 8, 4),
                f(WidgetType.M_RAIL, 8, 8, 8, 4),
                f(WidgetType.M_BOOST, 16, 8, 8, 4),
                f(WidgetType.DTC, 14, 12, 10, 9),
                f(WidgetType.CAR_CHECK, 0, 12, 14, 9)
            )
        ),
        Page(
            Slot.RIGHT, "Hudba", true, listOf(
                f(WidgetType.MEDIA, 0, 0, 24, 17),
                f(WidgetType.CLOCK, 8, 17, 8, 4),
                f(WidgetType.PHONE_DIAL_METAL, 0, 0, 3, 21)
            )
        ),
        Page(
            Slot.DOWN, "Jízda", true, listOf(
                f(WidgetType.CAR_BOOK, 0, 0, 24, 21),
                f(WidgetType.PHONE_DIAL_METAL, 0, 0, 3, 21)
            )
        )
    )
}

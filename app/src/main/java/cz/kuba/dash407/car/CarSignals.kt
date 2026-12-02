package cz.kuba.dash407.car

import cz.kuba.dash407.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Odkud se čte stav světel a ruční brzdy. [key] = druh zprávy z jednotky („MCU 34“, „CAN 38“…),
 * [index] = bajt zprávy, [mask] = sledované bity, [on] = hodnota bitů, když je světlo zapnuté
 * (brzda zatažená). [invert] obrátí výsledek, [hidden] = údaj nezobrazovat.
 */
data class SignalMap(
    val key: String, val index: Int, val mask: Int, val on: Int,
    val invert: Boolean = false, val hidden: Boolean = false, val learned: Boolean = false,
) {
    fun read(m: ByteArray): Boolean? {
        if (index >= m.size) return null
        val hit = (m[index].toInt() and mask) == on
        return hit != invert
    }

    fun describe(): String = "$key, bajt $index" + (if (mask != 0xFF) ", bit 0x%02X".format(mask) else "") +
        (if (invert) ", obráceně" else "")
}

enum class CarSignal(val title: String, val onText: String, val offText: String, val default: SignalMap, val prefKey: String) {
    LIGHTS("Světla", "zapnutá", "vypnutá", SignalMap("MCU 34", 1, 0xFF, 0x00), "signal_lights_v1"),
    HANDBRAKE("Ruční brzda", "zatažená", "uvolněná", SignalMap("MCU 35", 1, 0xFF, 0x01), "signal_handbrake_v1"),
}

/**
 * Světla a ruční brzda. Rádio hlásí oba stavy zprávami MCU 34 a 35 (z vodičů ILL a BRAKE),
 * jenže u montáže v autě bývá vodič ruční brzdy natrvalo na kostře (kvůli videu za jízdy)
 * a ILL zapojený obráceně nebo vůbec – údaje pak lžou. Proto jde každý signál:
 *  - obrátit, skrýt, nebo
 *  - naučit: zachytí se všechna data z jednotky a CAN boxu ve dvou stavech (zapnuto / vypnuto)
 *    a hledá se bit, který se změnil a v každém stavu zůstal stejný.
 */
object CarSignals {
    private val maps = HashMap<CarSignal, SignalMap>()
    private val _version = MutableStateFlow(0)
    /** Mění se po každé změně nastavení (překreslení obrazovky). */
    val version: StateFlow<Int> = _version
    private var loaded = false

    /** Poslední zprávy podle druhu (pro učení a zobrazení surové hodnoty). */
    private val latest = HashMap<String, ByteArray>()

    // Zachytávání při učení: druh zprávy → (AND, OR) přes všechny zprávy v okně.
    private var capture: HashMap<String, Pair<IntArray, IntArray>>? = null

    @Synchronized
    private fun load() {
        if (loaded) return
        loaded = true
        for (s in CarSignal.entries) {
            val raw = try { Prefs.shared().getString(s.prefKey, null) } catch (e: Exception) { null }
            maps[s] = raw?.let {
                try {
                    val o = JSONObject(it)
                    SignalMap(
                        o.getString("key"), o.getInt("index"), o.getInt("mask"), o.getInt("on"),
                        o.optBoolean("invert"), o.optBoolean("hidden"), o.optBoolean("learned")
                    )
                } catch (e: Exception) { null }
            } ?: s.default
        }
    }

    fun map(s: CarSignal): SignalMap { load(); return maps[s] ?: s.default }

    @Synchronized
    private fun save(s: CarSignal, m: SignalMap) {
        maps[s] = m
        try {
            Prefs.shared().edit().putString(
                s.prefKey,
                JSONObject().put("key", m.key).put("index", m.index).put("mask", m.mask).put("on", m.on)
                    .put("invert", m.invert).put("hidden", m.hidden).put("learned", m.learned).toString()
            ).apply()
        } catch (e: Exception) { }
        _version.value++
        // Hned přepočítat ze známých dat.
        refresh(s)
    }

    fun setInverted(s: CarSignal, v: Boolean) = save(s, map(s).copy(invert = v))
    fun setHidden(s: CarSignal, v: Boolean) = save(s, map(s).copy(hidden = v))
    fun reset(s: CarSignal) = save(s, s.default)

    /** Surová hodnota bajtu, ze kterého se signál čte (pro kontrolu v Nastavení). */
    @Synchronized
    fun rawValue(s: CarSignal): String? {
        val m = map(s)
        val b = latest[m.key] ?: return null
        if (m.index >= b.size) return null
        return "%02X".format(b[m.index].toInt() and 0xFF)
    }

    /** Každá zpráva z jednotky (volá McuLink). */
    fun onMessage(key: String, m: ByteArray) {
        load()
        synchronized(this) {
            latest[key] = m.copyOf()
            capture?.let { cap ->
                val pair = cap[key]
                if (pair == null) {
                    cap[key] = IntArray(m.size) { m[it].toInt() and 0xFF } to IntArray(m.size) { m[it].toInt() and 0xFF }
                } else {
                    val (and, or) = pair
                    for (i in 0 until minOf(and.size, m.size)) {
                        val v = m[i].toInt() and 0xFF
                        and[i] = and[i] and v
                        or[i] = or[i] or v
                    }
                }
            }
        }
        for (s in CarSignal.entries) {
            val map = maps[s] ?: continue
            if (map.key == key) apply(s, map, m)
        }
    }

    private fun refresh(s: CarSignal) {
        val m = map(s)
        val b = synchronized(this) { latest[m.key] }
        if (b != null) apply(s, m, b) else apply(s, m, null)
    }

    private fun apply(s: CarSignal, map: SignalMap, m: ByteArray?) {
        val v = if (map.hidden || m == null) null else map.read(m)
        CarRepo.update {
            when (s) {
                CarSignal.LIGHTS -> it.copy(headlights = v)
                CarSignal.HANDBRAKE -> it.copy(handbrake = v)
            }
        }
    }

    // ---- Učení ----

    /** Stabilní bity jedné zprávy v jednom stavu: hodnota a maska bitů, které se během okna neměnily. */
    class Snapshot(val values: Map<String, Pair<IntArray, IntArray>>)

    @Synchronized
    fun startCapture() {
        // Výchozí bod = poslední známé zprávy (některé chodí jen při změně).
        capture = HashMap<String, Pair<IntArray, IntArray>>().also { cap ->
            for ((k, b) in latest) cap[k] = IntArray(b.size) { b[it].toInt() and 0xFF } to IntArray(b.size) { b[it].toInt() and 0xFF }
        }
        // Požádat CAN box o všechny stránky, ať jsou v okně čerstvá data.
        McuLink.askAllPages()
    }

    @Synchronized
    fun stopCapture(): Snapshot {
        val c = capture ?: HashMap()
        capture = null
        return Snapshot(c)
    }

    /** Bajty, které se k učení nehodí: číslo příkazu, hlavička a součet rámce CAN boxu. */
    private fun usable(key: String, i: Int, size: Int): Boolean = when {
        key.startsWith("CAN ") -> i >= 4 && i < size - 1
        key == "MCU 41" -> false // napětí
        else -> i >= 1
    }

    /**
     * Porovná stav „zapnuto“ a „vypnuto“ a uloží nalezený bit. Vrací text pro uživatele.
     * Přednost má vyhrazená zpráva rádia (MCU 34/35), pak jiné zprávy MCU, nakonec CAN box.
     */
    fun learn(s: CarSignal, on: Snapshot, off: Snapshot): String {
        data class Cand(val key: String, val index: Int, val bit: Int, val onSet: Boolean)
        val found = ArrayList<Cand>()
        for ((key, a) in on.values) {
            val b = off.values[key] ?: continue
            val size = minOf(a.first.size, b.first.size)
            for (i in 0 until size) {
                if (!usable(key, i, size)) continue
                val stableA = (a.first[i] xor a.second[i]).inv() and 0xFF
                val stableB = (b.first[i] xor b.second[i]).inv() and 0xFF
                val diff = (a.first[i] xor b.first[i]) and stableA and stableB
                if (diff == 0) continue
                for (bit in 0 until 8) {
                    val mask = 1 shl bit
                    if (diff and mask != 0) found.add(Cand(key, i, mask, a.first[i] and mask != 0))
                }
            }
        }
        if (found.isEmpty()) {
            return "Mezi oběma stavy se v datech z rádia ani CAN boxu nic nezměnilo. " +
                "${s.title} zřejmě rádio ani CAN box nehlásí – můžeš údaj skrýt."
        }
        val dedicated = s.default.key
        val best = found.minWithOrNull(compareBy<Cand>(
            { if (it.key == dedicated) 0 else if (it.key.startsWith("MCU")) 1 else 2 },
            { it.key }, { it.index }
        ))!!
        // Vyhrazená zpráva rádia: celý bajt (hodnoty bývají 0/1), jinak jen nalezený bit.
        val map = if (best.key.startsWith("MCU")) {
            val a = on.values[best.key]!!.first[best.index]
            SignalMap(best.key, best.index, 0xFF, a, learned = true)
        } else {
            SignalMap(best.key, best.index, best.bit, if (best.onSet) best.bit else 0, learned = true)
        }
        save(s, map)
        val more = if (found.size > 1) " (změnilo se ${found.size} míst, vybral jsem nejpravděpodobnější – zkus to přepnout ještě jednou a zkontroluj údaj)" else ""
        return "${s.title}: naučeno – ${map.describe()}.$more"
    }
}

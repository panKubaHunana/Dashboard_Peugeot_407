package cz.kuba.dash407.car

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Stav jednoho monitoru emisí: NONE = auto ho nemá, OK = test dokončen, WAIT = ještě nedokončen. */
enum class MonState { NONE, OK, WAIT }

data class DtcState(
    /** null = zatím nenačteno */
    val codes: List<String>? = null,
    val at: Long = 0L,
    val busy: String? = null,
    val mil: Boolean? = null,
    val monitors: List<Pair<String, MonState>> = emptyList(),
    val message: String? = null
)

/**
 * 4.0: chybové kódy motoru přes OBD (režim 03 čtení, 04 mazání) a monitory emisí (režim 01, PID 01).
 * Popisy jsou obecné kódy podle SAE J2012 / ISO 15031-6; kódy výrobce (P1xxx) popisuje jen diagnostika PSA.
 */
object Dtc {
    private val _state = MutableStateFlow(DtcState())
    val state: StateFlow<DtcState> = _state

    fun busy(what: String) { _state.value = _state.value.copy(busy = what, message = null) }

    fun cleared(ok: Boolean) {
        _state.value = _state.value.copy(busy = null, message = if (ok) "Kódy vymazány" else "Řídicí jednotka mazání odmítla (vypni motor, nech zapnuté zapalování)")
    }

    /** Požadavek nejde provést (auto neodpovídá nebo se adaptér odpojil). */
    fun failed(message: String) { if (_state.value.busy != null) _state.value = _state.value.copy(busy = null, message = message) }

    /**
     * 6.0.12: „Bez závad“ jen když to řídicí jednotka opravdu potvrdila. Odpověď NO DATA nebo prázdný seznam
     * se porovná s počtem kódů z PID 01 (bajt A, bity 0–6); když nesedí nebo počet chybí, načtení se nepovedlo.
     */
    fun codes(raw: String, can: Boolean, mon: IntArray?): List<String>? {
        val found = parseMode03(raw, can)
        if (!found.isNullOrEmpty()) return found
        val count = mon?.let { it[0] and 0x7F }
        return if (count == 0 && found != null || count == null && found != null && !noData(raw)) emptyList() else null
    }

    private fun noData(raw: String) = raw.contains("NO DATA")

    fun result(codes: List<String>?, mon: IntArray?) {
        val old = _state.value
        _state.value = DtcState(
            // Dříve nalezené kódy po nepovedeném čtení zůstanou, staré „bez závad“ ne.
            codes = codes ?: old.codes?.takeIf { it.isNotEmpty() },
            at = if (codes != null) System.currentTimeMillis() else old.at,
            busy = null,
            mil = mon?.let { (it[0] and 0x80) != 0 },
            monitors = mon?.let { monitors(it) } ?: _state.value.monitors,
            message = if (codes == null) "Kódy se nepodařilo načíst, zkus to znovu" else null
        )
    }

    /**
     * Monitory z PID 01 (bajty A B C D). Diesel (B bit 3): C = podporované, D = nedokončené
     * (bit 0 katalyzátor NMHC, 3 plnicí tlak, 5 výfuková čidla, 6 filtr pevných částic, 7 EGR).
     */
    fun monitors(m: IntArray): List<Pair<String, MonState>> {
        val b = m[1]; val c = m[2]; val d = m[3]
        fun st(sup: Boolean, inc: Boolean) = if (!sup) MonState.NONE else if (inc) MonState.WAIT else MonState.OK
        val list = mutableListOf(
            "Vynechávání" to st((b and 0x01) != 0, (b and 0x10) != 0),
            "Palivo" to st((b and 0x02) != 0, (b and 0x20) != 0),
            "Komponenty" to st((b and 0x04) != 0, (b and 0x40) != 0)
        )
        if ((b and 0x08) != 0) {
            list += "Katalyzátor" to st((c and 0x01) != 0, (d and 0x01) != 0)
            list += "Plnicí tlak" to st((c and 0x08) != 0, (d and 0x08) != 0)
            list += "Výfuk. čidla" to st((c and 0x20) != 0, (d and 0x20) != 0)
            list += "Filtr FAP" to st((c and 0x40) != 0, (d and 0x40) != 0)
            list += "EGR" to st((c and 0x80) != 0, (d and 0x80) != 0)
        } else {
            list += "Katalyzátor" to st((c and 0x01) != 0, (d and 0x01) != 0)
            list += "Lambda sondy" to st((c and 0x20) != 0, (d and 0x20) != 0)
            list += "EGR" to st((c and 0x80) != 0, (d and 0x80) != 0)
        }
        return list
    }

    /** Odpověď režimu 03 → seznam kódů; null = bez odpovědi. */
    fun parseMode03(raw: String, can: Boolean): List<String>? {
        val lines = raw.replace(">", "").split('\r', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (noData(raw)) return emptyList()
        val hex = lines.filterNot { it.contains("SEARCHING") || it.matches(Regex("^[0-9A-Fa-f]{3}$")) }
            .map { it.substringAfter(':').replace(" ", "").uppercase() }
            .filter { it.matches(Regex("^[0-9A-F]+$")) }
        if (hex.isEmpty()) return null
        val bytes = mutableListOf<Int>()
        if (can) {
            val all = hex.joinToString("")
            val i = all.indexOf("43")
            if (i < 0) return null
            var j = i + 2
            val n = all.substring(j, (j + 2).coerceAtMost(all.length)).toIntOrNull(16) ?: return emptyList()
            j += 2
            for (k in 0 until n * 2) {
                if (j + 2 > all.length) break
                bytes += all.substring(j, j + 2).toInt(16); j += 2
            }
        } else {
            for (l in hex) {
                if (!l.startsWith("43")) continue
                var j = 2
                while (j + 2 <= l.length) { bytes += l.substring(j, j + 2).toInt(16); j += 2 }
            }
        }
        val out = mutableListOf<String>()
        var k = 0
        while (k + 1 < bytes.size) {
            val a = bytes[k]; val b = bytes[k + 1]; k += 2
            if (a == 0 && b == 0) continue
            out += decode(a, b)
        }
        return out.distinct()
    }

    fun decode(a: Int, b: Int): String {
        val letter = "PCBU"[(a shr 6) and 3]
        return "$letter${(a shr 4) and 3}" + "%X%02X".format(a and 0x0F, b)
    }

    fun text(code: String): String = DB[code]
        ?: if (code.length == 5 && code[0] == 'P' && code[1] != '0' && code[1] != '2') "Kód výrobce (PSA) – popis není v databázi"
        else "Popis není v databázi"

    fun search(q: String): List<Pair<String, String>> {
        val t = q.trim().uppercase()
        return DB.entries.filter { t.isEmpty() || it.key.contains(t) || it.value.uppercase().contains(t) }.map { it.key to it.value }.take(40)
    }

    val DB: Map<String, String> = linkedMapOf(
        "P0100" to "Okruh snímače průtoku vzduchu (MAF)", "P0101" to "Snímač průtoku vzduchu – rozsah/výkon",
        "P0102" to "Snímač průtoku vzduchu – nízký signál", "P0103" to "Snímač průtoku vzduchu – vysoký signál",
        "P0105" to "Okruh snímače tlaku v sání (MAP)", "P0106" to "Snímač tlaku v sání – rozsah/výkon",
        "P0107" to "Snímač tlaku v sání – nízký signál", "P0108" to "Snímač tlaku v sání – vysoký signál",
        "P0110" to "Okruh snímače teploty nasávaného vzduchu", "P0115" to "Okruh snímače teploty chladicí kapaliny",
        "P0116" to "Snímač teploty chladicí kapaliny – rozsah/výkon", "P0117" to "Snímač teploty chladicí kapaliny – nízký signál",
        "P0118" to "Snímač teploty chladicí kapaliny – vysoký signál", "P0128" to "Termostat – teplota chladicí kapaliny pod regulační teplotou",
        "P0180" to "Okruh snímače teploty paliva", "P0190" to "Okruh snímače tlaku paliva v railu",
        "P0191" to "Snímač tlaku paliva v railu – rozsah/výkon", "P0192" to "Snímač tlaku paliva v railu – nízký signál",
        "P0193" to "Snímač tlaku paliva v railu – vysoký signál", "P0200" to "Okruh vstřikovačů",
        "P0201" to "Vstřikovač válce 1 – okruh", "P0202" to "Vstřikovač válce 2 – okruh", "P0203" to "Vstřikovač válce 3 – okruh", "P0204" to "Vstřikovač válce 4 – okruh",
        "P0230" to "Okruh palivového čerpadla", "P0234" to "Přeplňování motoru – překročen plnicí tlak",
        "P0235" to "Okruh snímače plnicího tlaku turba", "P0299" to "Turbodmychadlo – nízký plnicí tlak",
        "P0300" to "Zjištěno náhodné vynechávání zapalování", "P0301" to "Vynechávání – válec 1", "P0302" to "Vynechávání – válec 2",
        "P0303" to "Vynechávání – válec 3", "P0304" to "Vynechávání – válec 4",
        "P0335" to "Okruh snímače polohy klikového hřídele", "P0340" to "Okruh snímače polohy vačkového hřídele",
        "P0380" to "Okruh žhavicích svíček", "P0381" to "Okruh kontrolky žhavení",
        "P0400" to "Recirkulace výfukových plynů (EGR) – průtok", "P0401" to "Recirkulace výfukových plynů – nedostatečný průtok",
        "P0402" to "Recirkulace výfukových plynů – nadměrný průtok", "P0403" to "Okruh ventilu EGR",
        "P0420" to "Účinnost katalyzátoru pod mezí", "P0470" to "Snímač tlaku výfukových plynů", "P0480" to "Okruh ventilátoru chlazení 1",
        "P0500" to "Snímač rychlosti vozidla", "P0560" to "Systémové napětí", "P0561" to "Systémové napětí nestabilní",
        "P0562" to "Systémové napětí nízké", "P0563" to "Systémové napětí vysoké",
        "P0600" to "Sériová komunikační linka", "P0603" to "Chyba paměti KAM řídicí jednotky", "P0606" to "Procesor řídicí jednotky",
        "P0670" to "Okruh řídicí jednotky žhavení", "P0704" to "Spínač spojky – okruh",
        "P2002" to "Filtr pevných částic (FAP) – účinnost pod mezí", "P2031" to "Snímač teploty výfukových plynů 2 – okruh",
        "P2135" to "Snímače polohy plynu A/B – nesouhlas", "P2263" to "Systém přeplňování – výkon",
        "P242F" to "Filtr pevných částic – zanesení popelem", "P2452" to "Snímač tlaku filtru pevných částic – okruh",
        "P2453" to "Snímač tlaku filtru pevných částic – rozsah/výkon",
        "U0001" to "Komunikace CAN – vysoká rychlost", "U0100" to "Ztráta komunikace s řídicí jednotkou motoru",
        "U0121" to "Ztráta komunikace s ABS", "U0155" to "Ztráta komunikace s přístrojovou deskou"
    )
}

/** Historie hodnot z OBD pro čáry ve widgetech (posledních 40 vzorků, nejvýš jeden za 0,9 s). */
object ObdHistory {
    private const val N = 40
    private val _data = MutableStateFlow<Map<String, List<Float>>>(emptyMap())
    val data: StateFlow<Map<String, List<Float>>> = _data
    private var last = 0L

    fun add(l: ObdLive) {
        val now = System.currentTimeMillis()
        if (now - last < 900) return
        last = now
        val m = _data.value.toMutableMap()
        fun put(k: String, v: Number?) { if (v != null) m[k] = ((m[k] ?: emptyList()) + v.toFloat()).takeLast(N) }
        put("rpm", l.rpm); put("speed", l.speedKmh); put("map", l.mapKpa); put("maf", l.mafGs); put("rail", l.railBar); put("intake", l.intakeC)
        _data.value = m
    }
}

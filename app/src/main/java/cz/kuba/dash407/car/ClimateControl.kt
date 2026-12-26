package cz.kuba.dash407.car

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Kam fouká vzduch: hlava = horní výdechy k čelnímu sklu, tělo = střední výdechy, nohy = dolní. */
data class Air(val head: Boolean, val body: Boolean, val feet: Boolean) {
    val label: String
        get() = if (head && body && feet) "ze všech výdechů" else buildList {
            if (body) add("tělo")
            if (head) add("hlava")
            if (feet) add("nohy")
        }.joinToString(" + ").ifEmpty { "vypnuto" }

    companion object {
        val ALL = Air(head = true, body = true, feet = true)
        val NONE = Air(head = false, body = false, feet = false)
    }
}

/**
 * 6.6: ovládání klimatizace z velkých tlačítek spodní lišty. CAN boxu Raise se posílá rámec
 * FD 05 8A funkce hodnota suma; stav se čte dál z [ClimateLink]. Jestli CAN box Peugeotu 407 příkazy
 * do auta opravdu předá, ukáže až test v autě, proto se po každém příkazu kontroluje, zda se stav změnil.
 */
object ClimateControl {
    enum class Key { LEFT_TEMP, LEFT_AIR, FAN, RIGHT_AIR, RIGHT_TEMP }

    private const val FN_LEFT_TEMP = 4
    private const val FN_RIGHT_TEMP = 5
    private const val FN_BODY = 6
    private const val FN_HEAD = 7
    private const val FN_FEET = 8
    private const val FN_FAN = 10
    private const val UP = 1
    private const val DOWN = 2
    /** Výchozí stupeň ventilátoru: z vypnutého stavu se první „víc“ dostane rovnou sem. */
    private const val DEFAULT_FAN = 2
    /** Jak dlouho čekat, než se příkaz projeví ve stavu z auta. */
    private const val REACTION_MS = 2_000L

    private val main = Handler(Looper.getMainLooper())
    private val _last = MutableStateFlow("")
    /** Poslední příkaz a reakce auta (pro Nastavení › Lišty). */
    val last: StateFlow<String> = _last

    private var wanted: Air? = null
    private var waiting: Waiting? = null

    private class Waiting(val key: Key, val before: Climate?, val run: Runnable)

    fun isAir(key: Key) = key == Key.LEFT_AIR || key == Key.RIGHT_AIR

    /** Levá polovina střídá tělo + nohy → nohy → všechny výdechy, pravá tělo + hlava → hlava → všechny. */
    fun nextAir(now: Air, leftHalf: Boolean): Air {
        val both = Air(head = !leftHalf, body = true, feet = leftHalf)
        val single = both.copy(body = false)
        return when (now) {
            both -> single
            single -> Air.ALL
            else -> both
        }
    }

    /** Příkazy [funkce, hodnota] jen pro výdechy, které se mají změnit. */
    fun airSteps(now: Air, target: Air): List<Pair<Int, Int>> = buildList {
        // Nejdřív zapnout, potom vypnout, ať proudění není ani na chvíli celé zavřené.
        for (on in listOf(true, false)) {
            if (now.body != target.body && target.body == on) add(FN_BODY to on.bit())
            if (now.head != target.head && target.head == on) add(FN_HEAD to on.bit())
            if (now.feet != target.feet && target.feet == on) add(FN_FEET to on.bit())
        }
    }

    private fun Boolean.bit() = if (this) 1 else 0

    private fun Climate.air() = Air(head = airUp, body = airFace, feet = airDown)

    /** Část stavu, kterou má tlačítko měnit (při společné teplotě se mění obě strany). */
    private fun watched(key: Key, c: Climate?): Any? = when (key) {
        Key.LEFT_TEMP, Key.RIGHT_TEMP -> c?.left to c?.right
        Key.FAN -> c?.fan
        Key.LEFT_AIR, Key.RIGHT_AIR -> c?.air()
    }

    /** Krajní hodnota: další krok už nic nezmění, chybějící reakce tedy není chyba. */
    private fun atLimit(key: Key, more: Boolean, c: Climate?): Boolean = when (key) {
        Key.LEFT_TEMP -> c?.left == if (more) "HI" else "LO"
        Key.RIGHT_TEMP -> c?.right == if (more) "HI" else "LO"
        Key.FAN -> !more && c?.fan == 0
        else -> false
    }

    /**
     * Klepnutí na tlačítko. [first] = horní polovina (teplota a ventilátor), u směru vzduchu levá polovina.
     * [tell] dostane větu pro uživatele, když je co říct. Volá se z hlavního vlákna.
     */
    fun press(key: Key, first: Boolean, tell: (String) -> Unit) {
        val c = ClimateLink.state.value
        val step = if (first) UP else DOWN
        var target: Air? = null
        val steps: List<Pair<Int, Int>>
        val name: String
        when (key) {
            Key.LEFT_TEMP -> { steps = listOf(FN_LEFT_TEMP to step); name = "teplota vlevo " + sign(first) }
            Key.RIGHT_TEMP -> { steps = listOf(FN_RIGHT_TEMP to step); name = "teplota vpravo " + sign(first) }
            Key.FAN -> {
                val times = if (first && c?.fan == 0) DEFAULT_FAN else 1
                steps = List(times) { FN_FAN to step }; name = "ventilátor " + sign(first)
            }
            // CAN box má příkaz pro směr vzduchu jen jeden, obě tlačítka proto řídí celé auto.
            Key.LEFT_AIR, Key.RIGHT_AIR -> {
                // Když auto směr nehlásí nebo žádný nesvítí (automatika), bere se výchozí „ze všech výdechů“.
                val real = wanted ?: c?.air() ?: Air.ALL
                val next = nextAir(if (real == Air.NONE) Air.ALL else real, first)
                target = next; wanted = next
                steps = airSteps(real, next); name = "vzduch " + next.label
            }
        }
        val before = waiting?.takeIf { it.key == key }?.before ?: c
        waiting?.let { main.removeCallbacks(it.run) }
        waiting = null
        McuLink.sendClimate(steps.map { (fn, value) -> Rzc.climate(fn, value) }) { sent ->
            main.post { sent(key, first, name, target, before, sent, tell) }
        }
    }

    private fun sign(more: Boolean) = if (more) "+" else "−"

    private fun sent(key: Key, first: Boolean, name: String, target: Air?, before: Climate?, ok: Boolean, tell: (String) -> Unit) {
        if (!ok) {
            wanted = null
            _last.value = "$name · NEODESLÁNO (ukázkový režim, nebo rádio nemá spojení s řídicí jednotkou)"
            tell("Klimatizace: příkaz se nepodařilo odeslat")
            return
        }
        _last.value = "$name · odesláno"
        waiting?.let { main.removeCallbacks(it.run) }
        val run = Runnable {
            waiting = null
            val now = ClimateLink.state.value
            if (now != null) wanted = null // dál platí skutečný stav z auta
            val reacted = now != null && watched(key, now) != watched(key, before)
            _last.value = name + when {
                now == null -> " · odesláno, auto stav klimatizace neposílá"
                reacted -> " · auto zareagovalo"
                atLimit(key, first, before) -> " · na krajní hodnotě"
                else -> " · BEZ REAKCE auta"
            }
            when {
                now == null || (!reacted && !atLimit(key, first, before)) -> tell("Klimatizace: auto na příkaz nereagovalo")
                target != null && reacted -> tell("Vzduch: " + now.air().label)
            }
        }
        waiting = Waiting(key, before, run)
        main.postDelayed(run, REACTION_MS)
    }
}

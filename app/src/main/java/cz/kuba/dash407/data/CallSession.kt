package cz.kuba.dash407.data

/** Fáze hovoru, jak ji hlásí Bluetooth telefon rádia. */
enum class CallPhase { IDLE, DIALING, RINGING, ACTIVE }

/** Hovor pro okno hovoru. Časy jsou SystemClock.elapsedRealtime (nevadí jim změna hodin). */
data class CallInfo(
    val phase: CallPhase = CallPhase.IDLE,
    val name: String? = null,
    val number: String? = null,
    /** Kdy se hovor spojil (0 = zatím nespojen). */
    val connectedAt: Long = 0L,
    /** Rádio hovor samo potvrdilo; false = víme jen o vytočení z Rychlé volby. */
    val confirmed: Boolean = false,
    /** Uživatel okno pro tento hovor schoval křížkem. */
    val hidden: Boolean = false,
    /** Odeslán příkaz zavěsit nebo přijmout, čeká se na potvrzení od rádia. */
    val pending: Boolean = false,
    /** Rádio na příkaz nezareagovalo. */
    val failed: Boolean = false,
    /** Zvoní druhý hovor a první dál běží: kdy se první spojil (0 = jiný hovor není). */
    val otherAt: Long = 0L,
    /** Rádio vytočení dlouho nepotvrdilo: hovor možná běží, možná ne. Zavěsit jde pořád. */
    val unknown: Boolean = false,
) {
    val active: Boolean get() = phase != CallPhase.IDLE
    val visible: Boolean get() = active && !hidden
    val title: String get() = name ?: number ?: "Neznámé číslo"
}

/** Přechody stavu hovoru bez závislosti na Androidu (jdou samostatně testovat). */
object CallSession {
    // Hodnoty „callState“ ve zprávě Bluetooth telefonu rádia (firmware QF).
    const val RADIO_INCOMING = 1
    const val RADIO_OUTGOING = 2
    const val RADIO_ACTIVE = 3
    const val RADIO_ENDED = 4

    /** Vytočeno z Rychlé volby. Hovor, který už rádio hlásí, se nepřepisuje. */
    fun dialed(old: CallInfo, name: String?, number: String): CallInfo =
        if (old.confirmed && old.active) old.copy(name = old.name ?: name, number = old.number ?: number)
        else CallInfo(CallPhase.DIALING, name, number)

    /** Jde teď vytočit další hovor? Ne během hovoru ani dokud se předchozí vytáčí. */
    fun canDial(c: CallInfo): Boolean = !c.active || c.unknown

    /** Zpráva rádia. Neznámá hodnota stav nemění. */
    fun radio(old: CallInfo, state: Int, name: String?, number: String?, now: Long): CallInfo {
        val phase = when (state) {
            RADIO_INCOMING -> CallPhase.RINGING
            RADIO_OUTGOING -> CallPhase.DIALING
            RADIO_ACTIVE -> CallPhase.ACTIVE
            RADIO_ENDED -> return CallInfo()
            else -> return old
        }
        val same = phase == old.phase
        // Při dalším příchozím se pamatuje první hovor; když rádio ohlásí jiné číslo, než zvonilo, vrátil se on.
        val otherAt = if (old.phase == CallPhase.ACTIVE) old.connectedAt else old.otherAt
        val back = old.otherAt > 0L && number != null && !sameNumber(number, old.number)
        return CallInfo(
            phase = phase,
            name = name ?: old.name.takeIf { number == null || sameNumber(number, old.number) },
            number = number ?: old.number,
            // Spojený hovor počítá čas dál i při opakovaných zprávách.
            connectedAt = if (phase != CallPhase.ACTIVE) 0L else if (same && old.connectedAt > 0L) old.connectedAt else if (back) old.otherAt else now,
            confirmed = true,
            hidden = old.hidden && old.active,
            pending = old.pending && same,
            failed = old.failed && same,
            otherAt = if (phase == CallPhase.RINGING) otherAt else 0L,
        )
    }

    /** Stejné číslo i při různém zápisu (+420, mezery): porovnává posledních 9 číslic. */
    fun sameNumber(a: String?, b: String?): Boolean {
        val x = a.orEmpty().filter { it.isDigit() }.takeLast(9)
        return x.isNotEmpty() && x == b.orEmpty().filter { it.isDigit() }.takeLast(9)
    }

    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    fun status(c: CallInfo, now: Long): String = when {
        c.failed -> "Rádio nereaguje, zkus to v telefonu rádia"
        c.pending -> if (c.phase == CallPhase.RINGING) "Čekám na rádio…" else "Ukončuji hovor…"
        c.unknown -> "Stav neznámý, rádio hovor nepotvrdilo"
        c.phase == CallPhase.RINGING -> "Příchozí hovor"
        c.phase == CallPhase.DIALING -> "Vytáčím…"
        c.phase == CallPhase.ACTIVE -> "Hovor  " + duration(now - c.connectedAt)
        else -> ""
    }
}

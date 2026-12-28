package cz.kuba.dash407.data

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import cz.kuba.dash407.car.radioProp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 6.0.4: probíhající hovor přes Bluetooth telefon rádia (firmware QF, aplikace com.qf.bluetooth).
 *
 * Android o těchto hovorech neví: rádio je vede vlastní aplikací, nevytváří pro ně oznámení a okno
 * hovoru ze 4.7.1 proto zůstávalo na „Stav hovoru nepotvrzen“. Aplikace rádia ale každou změnu hovoru
 * rozesílá jako zprávu (broadcast) a její služba umí hovor přijmout, odmítnout a ukončit.
 * Rozhraní není veřejně zdokumentované; na jiném zařízení zprávy nechodí a okno se samo schová.
 *
 * Vše běží na hlavním vlákně, jen volání služby rádia na vlastním.
 */
@SuppressLint("StaticFieldLeak") // drží se jen applicationContext
object CallState {
    private const val TAG = "Dash407Call"
    const val PHONE_PACKAGE = "com.qf.bluetooth"
    const val ACTION_STATE = "com.qf.action.bt.call.state"
    const val ACTION_SCREEN_END = "com.qf.action.PHONE_CALL_END"
    private const val SERVICE = "com.qf.bluetooth.TechBTService"
    private const val DESCRIPTOR = "com.qf.bluetoothsdk.aidl.BluetoothBinder"
    private const val CMD_REJECT = 1
    private const val CMD_ACCEPT = 2
    private const val CMD_HANG_UP = 3
    /** dialing(jméno, číslo): vytočí přes mobil spárovaný s rádiem. Zdroj stejný jako u [CMD_CANCEL]. */
    private const val CMD_DIAL = 4
    /** getBluetoothState(): je k rádiu připojený mobil pro hovory? */
    private const val CMD_CONNECTED = 6
    /** Jak dlouho při vytáčení čekat na připojení služby telefonu rádia. */
    private const val SERVICE_MS = 5_000L
    /**
     * 6.0.10: ukončí hovor vždy. Příkazy 1–3 rádio provede, jen když je vidět jeho vlastní obrazovka hovoru,
     * jinak je bez chyby zahodí; proto Zavěsit z Dashe nic nedělalo.
     * Zdroj: https://github.com/ril3y/cart-dash (docs/research/k706-qf-bluetooth-sms.md), rozbor stejné aplikace rádia.
     */
    private const val CMD_CANCEL = 5
    /** Za jak dlouho zkusit další příkaz, když rádio předchozí nepotvrdí. */
    private const val NEXT_MS = 1_200L

    /** Jak dlouho ukazovat „Vytáčím…“, když rádio hovor nepotvrdí. */
    const val UNCONFIRMED_MS = 30_000L
    /** Jak dlouho pak nechat okno „Stav neznámý“ s tlačítkem Zavěsit. */
    private const val UNKNOWN_MS = 5 * 60_000L
    /** Jak dlouho čekat, než rádio potvrdí zavěšení nebo přijetí. */
    const val COMMAND_MS = 4_000L

    private val _state = MutableStateFlow(CallInfo())
    val state: StateFlow<CallInfo> = _state
    private val _canControl = MutableStateFlow(false)
    /** Služba telefonu rádia je připojená: tlačítka Zavěsit a Přijmout fungují přímo z Dashe. */
    val canControl: StateFlow<Boolean> = _canControl

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var binder: IBinder? = null
    private var bound = false
    private var lastMessage = "zatím žádná"

    private val dialTimeout: Runnable = Runnable { dialUnconfirmed() }

    /**
     * Rádio o hovoru nic neposlalo. Hovor ale může běžet, proto okno s tlačítkem Zavěsit zůstane a stav
     * přizná jako neznámý; samo zmizí až po [UNKNOWN_MS]. Bez telefonu rádia se zavře hned (není čím zavěsit).
     */
    private fun dialUnconfirmed() {
        val c = _state.value
        if (!c.active || c.confirmed) return
        if (c.unknown || app?.let { hasRadioPhone(it) } != true) { set(CallInfo()); return }
        CallLog.add("rádio vytočení nepotvrdilo")
        set(c.copy(unknown = true))
        main.postDelayed(dialTimeout, UNKNOWN_MS)
    }

    /** Číslo čekající na připojení služby telefonu rádia. */
    private var waiting: Pair<String, String>? = null
    private val serviceTimeout = Runnable {
        if (waiting != null) dialFailed("služba telefonu rádia neodpověděla", "Telefon rádia neodpovídá, hovor se nevytočil")
    }
    private val commandTimeout = Runnable {
        val c = _state.value
        if (c.active && c.pending) {
            CallLog.add("rádio příkaz nepotvrdilo")
            // Nepotvrzený hovor po odeslaném zavěšení už neukazujeme, u potvrzeného přiznáme neúspěch.
            set(if (c.confirmed) c.copy(pending = false, failed = true) else CallInfo())
        }
    }

    fun init(context: Context) {
        if (app != null) return
        val a = context.applicationContext
        app = a
        try {
            val f = IntentFilter().apply { addAction(ACTION_STATE); addAction(ACTION_SCREEN_END) }
            ContextCompat.registerReceiver(a, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
            Log.w(TAG, "zprávy o hovoru nejde přijímat", e)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Zprávu smí poslat jakákoli aplikace; bez telefonu rádia hovor hlásit nemá kdo.
            if (!hasRadioPhone(context)) return
            val time = SimpleDateFormat("H:mm:ss", Locale("cs")).format(Date())
            if (intent.action == ACTION_SCREEN_END) {
                lastMessage = "$time konec hovoru"
                set(CallInfo())
                return
            }
            val code = intent.getIntExtra("callState", -1)
            lastMessage = "$time stav $code"
            val number = intent.getStringExtra("callNumber")?.trim()?.takeIf { it.isNotEmpty() }
            val name = intent.getStringExtra("callName")?.trim()?.takeIf { it.isNotEmpty() && it != number }
                ?: number?.let { QuickDial.nameFor(it) }
            val next = CallSession.radio(_state.value, code, name, number, SystemClock.elapsedRealtime())
            if (next.active) connect()
            set(next)
        }
    }

    private fun set(next: CallInfo) {
        if (next.confirmed || !next.active) main.removeCallbacks(dialTimeout)
        if (!next.pending) main.removeCallbacks(commandTimeout)
        _state.value = next
    }

    /** Vytočeno z Rychlé volby (systém příkaz k volání přijal). */
    fun dialed(name: String?, number: String) {
        set(CallSession.dialed(_state.value, name, number))
        connect()
        if (!_state.value.confirmed) {
            main.removeCallbacks(dialTimeout)
            main.postDelayed(dialTimeout, UNCONFIRMED_MS)
        }
    }

    /** Má rádio vlastní Bluetooth telefon? */
    fun hasRadioPhone(context: Context): Boolean =
        try { context.packageManager.getPackageInfo(PHONE_PACKAGE, 0); true } catch (e: Exception) { false }

    /**
     * 6.5.1: vytočí přes mobil spárovaný s rádiem. Běžné volání Androidu šlo ze SIM vložené v rádiu
     * a po takovém hovoru zůstal displej zhasnutý (Kuba 26. 12. 2026). Na SIM se proto nepřechází ani při chybě.
     */
    fun dial(context: Context, name: String?, number: String) {
        init(context)
        waiting = name.orEmpty() to number.filter { it.isDigit() || it in "+*#" }
        dialed(name, number)
        main.removeCallbacks(serviceTimeout)
        if (binder != null) sendDial() else main.postDelayed(serviceTimeout, if (bound) SERVICE_MS else 0L)
    }

    private fun sendDial() {
        val (name, number) = waiting ?: return
        val b = binder ?: return
        waiting = null
        main.removeCallbacks(serviceTimeout)
        thread(name = "dash407-dial") {
            val result = try {
                val phone = transact(b, CMD_CONNECTED) { it.readInt() != 0 }
                // Druhý zdroj, kdyby služba po startu stav ještě neznala.
                val linked = phone || radioProp("sys.qf.bt.is.connect") in listOf("1", "true")
                if (linked) transact(b, CMD_DIAL, name, number) { }
                linked
            } catch (e: Exception) {
                Log.w(TAG, "vytočení přes telefon rádia selhalo", e)
                null
            }
            main.post {
                when (result) {
                    true -> CallLog.add("vytočeno přes Bluetooth telefon")
                    false -> dialFailed("žádný mobil není připojený", "K rádiu není přes Bluetooth připojený telefon, hovor se nevytočil")
                    null -> dialFailed("příkaz selhal", "Telefon rádia neodpovídá, hovor se nevytočil")
                }
            }
        }
    }

    private fun dialFailed(log: String, message: String) {
        waiting = null
        CallLog.add("vytočení: $log")
        if (!_state.value.confirmed) set(CallInfo())
        app?.let { Toast.makeText(it, message, Toast.LENGTH_LONG).show() }
    }

    /** Schová okno jen pro tento hovor, hovor běží dál. */
    fun hide() { set(_state.value.copy(hidden = true)) }

    /**
     * 6.0.12: příkaz 2 rádio zahodí, když není vidět jeho vlastní telefon. Když první pokus nic neudělá,
     * telefon rádia se proto otevře a příkaz se pošle znovu.
     */
    fun answer(context: Context) = command("přijmout", CMD_ACCEPT, CMD_ACCEPT, CMD_ACCEPT) {
        CallLog.add("přijmout: otevírám telefon rádia" + if (launchPhone(context)) "" else " (nejde otevřít)")
    }

    /** Ukončí hovor; vyzvánějící odmítne. Při dvou hovorech ne příkazem 5, ten by mohl ukončit ten první. */
    fun hangUp() = when {
        _state.value.phase != CallPhase.RINGING -> command("zavěsit", CMD_CANCEL, CMD_HANG_UP)
        _state.value.otherAt > 0L -> command("odmítnout", CMD_REJECT, CMD_REJECT)
        else -> command("odmítnout", CMD_REJECT, CMD_CANCEL)
    }

    /** Otevře telefon rádia (když ho Dash neumí ovládat přímo). */
    fun openPhone(context: Context) {
        if (!launchPhone(context)) QuickDial.openContacts(context)
    }

    private fun launchPhone(context: Context): Boolean {
        val launch = try { context.packageManager.getLaunchIntentForPackage(PHONE_PACKAGE) } catch (e: Exception) { null }
        if (launch != null) try {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        } catch (e: Exception) {
            Log.w(TAG, "telefon rádia nejde otevřít", e)
        }
        return false
    }

    // ---- Služba telefonu rádia ----

    /**
     * Připojí se až při prvním hovoru a zůstane připojená: odpojením by Android mohl službu
     * telefonu rádia ukončit i s hovorem.
     */
    private fun connect() {
        val a = app ?: return
        if (bound) return
        bound = try {
            a.bindService(Intent(SERVICE).setPackage(PHONE_PACKAGE), connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            Log.w(TAG, "služba telefonu rádia nejde připojit", e)
            false
        }
        // Po neúspěšném pokusu chce Android vazbu výslovně uvolnit.
        if (!bound) try { a.unbindService(connection) } catch (e: Exception) { }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            binder = service
            _canControl.value = service != null
            sendDial()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Android ji po obnovení připojí sám.
            binder = null
            _canControl.value = false
        }

        override fun onBindingDied(name: ComponentName?) {
            // Po aktualizaci nebo pádu telefonu rádia: připojit znovu při dalším hovoru.
            binder = null
            _canControl.value = false
            bound = false
            try { app?.unbindService(this) } catch (e: Exception) { }
        }
    }

    /**
     * Pošle příkazy po řadě, dokud rádio změnu hovoru nepotvrdí. Každý další jde až po [NEXT_MS],
     * kdyby předchozí neudělal nic; před druhým se provede [beforeSecond].
     */
    private fun command(what: String, vararg codes: Int, beforeSecond: () -> Unit = {}) {
        val c = _state.value
        if (!c.active || c.pending || binder == null) return
        set(c.copy(pending = true, failed = false))
        main.removeCallbacks(commandTimeout)
        main.postDelayed(commandTimeout, COMMAND_MS)
        send(what, codes.toList(), c.phase, beforeSecond)
    }

    private fun send(what: String, codes: List<Int>, phase: CallPhase, beforeNext: () -> Unit = {}) {
        val b = binder ?: return
        val code = codes.firstOrNull() ?: return
        thread(name = "dash407-call") {
            val error = try {
                transact(b, code) { }
                null
            } catch (e: Exception) {
                // Výsledek pozná až zpráva o hovoru; když nepřijde, okno po chvíli ohlásí neúspěch.
                Log.w(TAG, "příkaz $code pro telefon rádia selhal", e)
                e
            }
            main.post { CallLog.add("$what: příkaz $code " + (error?.let { "selhal (${it.javaClass.simpleName})" } ?: "odeslán")) }
        }
        main.postDelayed({
            val now = _state.value
            if (codes.size > 1 && now.active && now.pending && now.phase == phase) {
                beforeNext()
                send(what, codes.drop(1), phase)
            }
        }, NEXT_MS)
    }

    private fun <T> transact(b: IBinder, code: Int, vararg args: String, read: (Parcel) -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            args.forEach(data::writeString)
            if (!b.transact(code, data, reply, 0)) throw IllegalStateException("telefon rádia příkaz $code nezná")
            reply.readException()
            return read(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** Pro Nastavení › Telefon a kontakty › Zkontrolovat (bez jmen a čísel). */
    fun diagnostics(context: Context): String {
        val installed = hasRadioPhone(context)
        return "Rychlá volba volá přes " + (if (installed) "mobil spárovaný s rádiem (Bluetooth)" else "Android") + "\nOkno hovoru: telefon rádia " + (if (installed) "nalezen" else "nenalezen") +
            " · ovládání " + (if (_canControl.value) "připojeno" else "nepřipojeno (připojí se při hovoru)") +
            " · poslední zpráva o hovoru: " + lastMessage
    }
}

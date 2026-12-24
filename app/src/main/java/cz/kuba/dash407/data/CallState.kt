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
import androidx.core.content.ContextCompat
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

    /** Jak dlouho ukazovat „Vytáčím…“, když rádio hovor nepotvrdí. */
    const val UNCONFIRMED_MS = 30_000L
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

    private val dialTimeout = Runnable {
        // Rádio o hovoru nic neposlalo: okno nesmí viset s neověřeným stavem.
        if (_state.value.active && !_state.value.confirmed) set(CallInfo())
    }
    private val commandTimeout = Runnable {
        val c = _state.value
        if (c.active && c.pending) {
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

    /** Schová okno jen pro tento hovor, hovor běží dál. */
    fun hide() { set(_state.value.copy(hidden = true)) }

    fun answer() = command(CMD_ACCEPT)

    /** Ukončí hovor; vyzvánějící odmítne. */
    fun hangUp() = command(if (_state.value.phase == CallPhase.RINGING) CMD_REJECT else CMD_HANG_UP)

    /** Otevře telefon rádia (když ho Dash neumí ovládat přímo). */
    fun openPhone(context: Context) {
        val launch = try { context.packageManager.getLaunchIntentForPackage(PHONE_PACKAGE) } catch (e: Exception) { null }
        if (launch != null) try {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
            Log.w(TAG, "telefon rádia nejde otevřít", e)
        }
        QuickDial.openContacts(context)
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

    private fun command(code: Int) {
        val c = _state.value
        val b = binder
        if (!c.active || c.pending || b == null) return
        set(c.copy(pending = true, failed = false))
        main.removeCallbacks(commandTimeout)
        main.postDelayed(commandTimeout, COMMAND_MS)
        thread(name = "dash407-call") {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(DESCRIPTOR)
                b.transact(code, data, reply, 0)
                reply.readException()
            } catch (e: Exception) {
                // Výsledek pozná až zpráva o hovoru; když nepřijde, okno po chvíli ohlásí neúspěch.
                Log.w(TAG, "příkaz $code pro telefon rádia selhal", e)
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }

    /** Pro Nastavení › Telefon a kontakty › Zkontrolovat (bez jmen a čísel). */
    fun diagnostics(context: Context): String {
        val installed = try { context.packageManager.getPackageInfo(PHONE_PACKAGE, 0); true } catch (e: Exception) { false }
        return "Okno hovoru: telefon rádia " + (if (installed) "nalezen" else "nenalezen") +
            " · ovládání " + (if (_canControl.value) "připojeno" else "nepřipojeno (připojí se při hovoru)") +
            " · poslední zpráva o hovoru: " + lastMessage
    }
}

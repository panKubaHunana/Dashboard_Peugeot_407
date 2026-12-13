package cz.kuba.dash407.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Probíhající hovor (pro lištu s červeným sluchátkem a délkou hovoru).
 * [connectedAt] = kdy se hovor spojil (podle zvukového režimu jednotky), do té doby „Volám…“.
 */
data class CallInfo(
    val active: Boolean = false,
    val name: String? = null,
    val number: String? = null,
    val startedAt: Long = 0L,
    val connectedAt: Long = 0L,
    val incoming: Boolean = false,
)

/**
 * Hovor přes Bluetooth obsluhuje aplikace výrobce rádia, Dash 407 do ní nevidí. Stav se proto skládá
 * ze tří zdrojů: 1) vytočení z rychlé volby, 2) zvukový režim Androidu (při hovoru „IN_CALL“),
 * 3) oznámení o hovoru (kategorie CALL) od aplikace telefonu – z něj se bere i tlačítko Zavěsit.
 *
 * Zavěšení zkouší postupně: tlačítko v oznámení → systémové ukončení hovoru (oprávnění
 * „Spravovat hovory“) → klávesa sluchátka → otevření aplikace telefonu.
 */
object CallState {
    private val _state = MutableStateFlow(CallInfo())
    val state: StateFlow<CallInfo> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watch: Job? = null
    private var app: Context? = null

    @Volatile private var notifKey: String? = null
    @Volatile private var hangupAction: PendingIntent? = null
    @Volatile private var answerAction: PendingIntent? = null
    private var sawCallAudio = false

    private val HANGUP_WORDS = listOf("zavěs", "zaves", "ukonč", "ukonc", "odmít", "odmit", "hang", "end", "decline", "reject")
    private val ANSWER_WORDS = listOf("přijmout", "prijmout", "přijmi", "prijmi", "odpově", "odpove", "answer", "accept")
    private val PHONE_HINTS = listOf("bt", "bluetooth", "phone", "dialer", "incall", "telecom", "telefon", "call", "hands")

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        watch = scope.launch {
            while (isActive) {
                tick()
                delay(if (_state.value.active) 1_000 else 2_500)
            }
        }
    }

    /** Vytočeno z rychlé volby: lišta se ukáže hned („Volám…“). */
    fun dialed(name: String?, number: String) {
        sawCallAudio = false
        _state.value = CallInfo(true, name, number, SystemClock.elapsedRealtime(), 0L, false)
    }

    private fun audioInCall(): Int {
        val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return AudioManager.MODE_NORMAL
        return try { am.mode } catch (e: Exception) { AudioManager.MODE_NORMAL }
    }

    private fun tick() {
        val mode = audioInCall()
        val s = _state.value
        // IN_COMMUNICATION (VoIP, hlasový asistent) se počítá jen u hovoru, o kterém už víme.
        val inCall = mode == AudioManager.MODE_IN_CALL || (s.active && mode == AudioManager.MODE_IN_COMMUNICATION)
        val ringing = mode == AudioManager.MODE_RINGTONE
        val now = SystemClock.elapsedRealtime()
        val notif = notifKey != null
        when {
            inCall || ringing || notif -> {
                if (inCall) sawCallAudio = true
                val started = if (s.active) s.startedAt else now
                val connected = when {
                    s.connectedAt != 0L -> s.connectedAt
                    inCall -> now
                    else -> 0L
                }
                _state.value = s.copy(active = true, startedAt = started, connectedAt = connected, incoming = if (connected != 0L) false else if (s.active) s.incoming else ringing)
            }
            s.active -> {
                // Hovor skončil: zvuk už není v režimu hovoru (a nebyl tu 60 s po vytočení bez spojení).
                val stale = !sawCallAudio && now - s.startedAt > 60_000
                if (sawCallAudio || stale) clear()
            }
        }
    }

    private fun clear() {
        sawCallAudio = false
        hangupAction = null
        answerAction = null
        _state.value = CallInfo()
    }

    // ---- Oznámení (volá MediaListener) ----

    fun onNotification(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val isCall = n.category == Notification.CATEGORY_CALL ||
            (n.flags and Notification.FLAG_ONGOING_EVENT != 0 && looksLikePhone(sbn.packageName) && hasHangup(n) != null)
        if (!isCall) return
        notifKey = sbn.key
        hangupAction = hasHangup(n)
        answerAction = hasAnswer(n)
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
        val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
        val numTitle = title?.takeIf { isNumber(it) }
        val num = numTitle ?: text?.takeIf { isNumber(it) } ?: title?.let { numberIn(it) } ?: text?.let { numberIn(it) }
        val name = title?.takeIf { !isNumber(it) }
        val ringing = answerAction != null
        val s = _state.value
        scope.launch {
            _state.value = if (s.active) s.copy(name = s.name ?: name, number = s.number ?: num ?: numTitle,
                incoming = if (s.connectedAt != 0L) false else (s.incoming || ringing))
            else CallInfo(true, name, num ?: numTitle, SystemClock.elapsedRealtime(), 0L, ringing)
        }
    }

    private fun isNumber(t: String) = t.count { it.isDigit() } >= 5 && t.all { it.isDigit() || it in "+ -()" }
    private fun numberIn(t: String): String? = Regex("\\+?[0-9][0-9 ]{6,}[0-9]").find(t)?.value

    fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == notifKey) {
            notifKey = null
            hangupAction = null
            scope.launch { if (audioInCall() == AudioManager.MODE_NORMAL) clear() }
        }
    }

    private fun looksLikePhone(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p == QuickDial.phoneApp() || PHONE_HINTS.any { p.contains(it) }
    }

    private fun hasAnswer(n: Notification): PendingIntent? =
        n.actions?.firstOrNull { a ->
            val t = a.title?.toString()?.lowercase() ?: return@firstOrNull false
            ANSWER_WORDS.any { t.contains(it) }
        }?.actionIntent

    private fun hasHangup(n: Notification): PendingIntent? =
        n.actions?.firstOrNull { a ->
            val t = a.title?.toString()?.lowercase() ?: return@firstOrNull false
            HANGUP_WORDS.any { t.contains(it) }
        }?.actionIntent

    // ---- Zavěšení ----

    fun canManageCalls(context: Context) =
        context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    private fun stillInCall(): Boolean {
        val m = audioInCall()
        return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE
    }

    /** Hovor prokazatelně skončil (rádio hlásilo režim hovoru a už ho nehlásí). */
    private fun ended() = sawCallAudio && !stillInCall()

    /** Zavěsí. Každý další způsob se zkusí, jen když hovor po předchozím pořád trvá. */
    @SuppressLint("MissingPermission")
    fun hangUp(context: Context) {
        val ctx = context.applicationContext
        scope.launch {
            hangupAction?.let {
                try { it.send() } catch (e: Exception) { hangupAction = null }
                delay(900)
                if (ended()) { clear(); return@launch }
            }
            if (canManageCalls(ctx)) {
                try {
                    val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    @Suppress("DEPRECATION")
                    tm.endCall()
                } catch (e: Exception) {
                    // Jednotka hovor přes Telecom nevede.
                }
                delay(900)
                if (ended()) { clear(); return@launch }
            }
            // Klávesa sluchátka – aplikace Bluetooth telefonu na ni často reaguje.
            try {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK))
            } catch (e: Exception) {
                // Nic.
            }
            delay(1_200)
            if (ended()) { clear(); return@launch }
            // Pojistka: otevřít aplikaci telefonu, kde jde hovor ukončit ručně.
            QuickDial.openContacts(ctx)
            if (!sawCallAudio) clear()
        }
    }

    /** Přijme příchozí hovor: tlačítko v oznámení → systém (oprávnění „Spravovat hovory“) → klávesa sluchátka. */
    @SuppressLint("MissingPermission")
    fun answer(context: Context) {
        val ctx = context.applicationContext
        scope.launch {
            answerAction?.let {
                try { it.send() } catch (e: Exception) { answerAction = null }
                delay(900)
                if (audioInCall() == AudioManager.MODE_IN_CALL) return@launch
            }
            if (canManageCalls(ctx)) {
                try {
                    val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    tm.acceptRingingCall()
                } catch (e: Exception) {
                    // Jednotka hovor přes Telecom nevede.
                }
                delay(900)
                if (audioInCall() == AudioManager.MODE_IN_CALL) return@launch
            }
            try {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK))
                am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK))
            } catch (e: Exception) {
                // Nic.
            }
        }
    }

    /** Hovor bez spojení (jen „Volám…“, rádio nehlásí režim hovoru): lištu jde zavřít ručně. */
    fun dismiss() = clear()
}

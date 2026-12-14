package cz.kuba.dash407.data

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Bluetooth phone bridge. Never controls Telecom, audio routing, headset media keys or the SIM.
 * All public events are called on the main thread (UI / NotificationListenerService, minSdk 29).
 * Only a selected phone app or the resolved handler of our own request is trusted.
 * No audio-mode polling: missing call evidence is explicitly shown as unknown.
 */
object CallState {
    private const val TAG = "Dash407Call"
    private val _state = MutableStateFlow(CallInfo())
    val state: StateFlow<CallInfo> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var dialHandler: String? = null
    private var key: String? = null
    private var hangup: PendingIntent? = null
    private var answer: PendingIntent? = null
    private var content: PendingIntent? = null
    private var timeout: Job? = null
    private var removal: Job? = null
    private var command: Job? = null

    private val answerLabels = setOf("prijmout", "prijmout hovor", "prijmi", "odpovedet", "answer", "answer call", "accept", "accept call")
    private val endLabels = setOf("zavesit", "zaves", "ukoncit", "ukoncit hovor", "end", "end call", "hang up", "hangup", "disconnect")
    private val rejectLabels = setOf("odmitnout", "odmitnout hovor", "odmitni", "decline", "decline call", "reject", "reject call")

    fun canDial(): Boolean = !_state.value.active

    /** Call only after startActivity accepted the direct call intent. It is not proof of connection. */
    fun dialed(name: String?, number: String, handler: String?) {
        reset()
        dialHandler = handler?.takeUnless { it == "android" }
        _state.value = CallSession.dialed(name, number, dialHandler, SystemClock.elapsedRealtime())
        Log.i(TAG, "Dial intent accepted; handler=$dialHandler")
        timeout = scope.launch {
            delay(20_000)
            _state.value = CallSession.requestedTimeout(_state.value)
        }
    }

    private fun trusted(pkg: String): Boolean {
        val selected = QuickDial.phoneApp()
        return pkg.isNotBlank() && ((selected.isNotBlank() && pkg == selected) ||
            (_state.value.active && pkg == dialHandler))
    }

    private fun normalize(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim().lowercase(Locale.ROOT)
        .replace(Regex("\\s+"), " ")

    private fun action(n: Notification, pkg: String, labels: Set<String>): PendingIntent? =
        n.actions?.firstOrNull { a ->
            normalize(a.title?.toString().orEmpty()) in labels && a.actionIntent?.creatorPackage == pkg
        }?.actionIntent

    fun onNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (!trusted(pkg)) return
        val n = sbn.notification ?: return
        val callType = n.extras?.getInt(NotificationCompat.EXTRA_CALL_TYPE, 0) ?: 0
        val a = action(n, pkg, answerLabels)
        val incoming = callType == NotificationCompat.CallStyle.CALL_TYPE_INCOMING || a != null
        val h = action(n, pkg, if (incoming) rejectLabels + endLabels else endLabels)
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val typed = callType == NotificationCompat.CallStyle.CALL_TYPE_INCOMING ||
            callType == NotificationCompat.CallStyle.CALL_TYPE_ONGOING
        // Ignore missed calls, arbitrary notification categories and unrelated media notifications.
        if (n.category == Notification.CATEGORY_MISSED_CALL ||
            !(typed || (n.category == Notification.CATEGORY_CALL && (ongoing || a != null || h != null)) ||
                (ongoing && (a != null || h != null)))) {
            if (sbn.key == key) onNotificationRemoved(sbn)
            return
        }
        val old = _state.value
        val same = key == sbn.key && old.source == pkg
        val ownDial = key == null && (old.phase == CallPhase.REQUESTED || old.phase == CallPhase.UNCONFIRMED) &&
            !incoming && (pkg == dialHandler || pkg == QuickDial.phoneApp())
        // Do not assume a generic ongoing notification means that the recipient picked up.
        val now = SystemClock.elapsedRealtime()
        val age = System.currentTimeMillis() - n.`when`
        val connectedAt = if (callType == NotificationCompat.CallStyle.CALL_TYPE_ONGOING && !incoming && n.extras?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) == true &&
            n.`when` > 0 && age >= 0L && age < now) now - age else 0L
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val number = listOfNotNull(title, text).firstOrNull { s -> s.count { it.isDigit() } >= 5 && s.all { it.isDigit() || it in "+ -()" } }
        val name = title?.takeUnless { it == number }
        val next = CallSession.reported(old, pkg, name, number, incoming, connectedAt,
            h != null, a != null, now, same || ownDial)
        val pending = same && old.commandPending && old.phase == next.phase
        if (!pending) { command?.cancel(); command = null }
        timeout?.cancel(); timeout = null
        removal?.cancel(); removal = null
        key = sbn.key
        answer = a.takeIf { incoming }
        hangup = h
        content = n.contentIntent?.takeIf { it.creatorPackage == pkg }
        _state.value = next.copy(commandPending = pending)
        if (!same || old.phase != next.phase) Log.i(TAG, "Notification state=${next.phase}; source=$pkg")
    }

    fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key != key) return
        // Invalidate controls immediately; allow a replacement notification before clearing the UI.
        val removedKey = key
        clearActions()
        _state.value = CallSession.unconfirmed(_state.value)
        removal?.cancel()
        removal = scope.launch {
            delay(700)
            if (key == removedKey) {
                Log.i(TAG, "Call notification removed")
                reset()
            }
        }
    }

    fun onListenerDisconnected() {
        removal?.cancel(); removal = null
        key = null
        clearActions()
        _state.value = CallSession.unconfirmed(_state.value)
        Log.i(TAG, "Notification listener disconnected")
    }

    private fun clearActions() {
        command?.cancel(); command = null
        hangup = null; answer = null; content = null
    }

    private fun reset() {
        timeout?.cancel(); timeout = null
        removal?.cancel(); removal = null
        clearActions()
        key = null; dialHandler = null
        _state.value = CallSession.finished()
    }

    /** An unconfirmed request can be hidden, not ended. */
    fun dismiss() {
        if (_state.value.phase == CallPhase.UNCONFIRMED || _state.value.phase == CallPhase.REQUESTED) reset()
    }

    fun openPhone(context: Context) {
        val src = _state.value.source
        val pi = content
        if (pi != null && src != null && trusted(src) && pi.creatorPackage == src) {
            try { pi.send(); return } catch (e: Exception) { Log.w(TAG, "Cannot open call notification: ${e.javaClass.simpleName}") }
        }
        if (!QuickDial.openPhone(context, src ?: dialHandler)) {
            Toast.makeText(context, "Otevři Bluetooth telefon rádia nebo jej vyber v Nastavení › Telefon", Toast.LENGTH_LONG).show()
        }
    }

    fun hangUp(context: Context) = sendCommand(context, false)
    fun answer(context: Context) = sendCommand(context, true)

    private fun sendCommand(context: Context, accept: Boolean) {
        val s = _state.value
        if (!s.active || s.commandPending || (accept && !s.incoming)) return
        val pi = if (accept) answer else hangup
        val source = s.source
        if (key == null || pi == null || source == null || !trusted(source) || pi.creatorPackage != source ||
            (if (accept) !s.canAnswer else !s.canHangUp)) {
            openPhone(context)
            return
        }
        // Exactly ONE verified user-triggered command. Never try Telecom/media keys afterward.
        _state.value = CallSession.commandStarted(s)
        val expected = key
        try {
            pi.send()
            Log.i(TAG, "Phone notification command sent; accept=$accept")
        } catch (e: Exception) {
            Log.w(TAG, "Phone notification command failed: ${e.javaClass.simpleName}")
            hangup = null; answer = null
            _state.value = CallSession.commandTimeout(_state.value)
            openPhone(context)
            return
        }
        command?.cancel()
        command = scope.launch {
            delay(2_500)
            if (key == expected && _state.value.commandPending) {
                hangup = null; answer = null
                _state.value = CallSession.commandTimeout(_state.value)
                Log.i(TAG, "Command not confirmed; native phone remains available")
            }
        }
    }
}

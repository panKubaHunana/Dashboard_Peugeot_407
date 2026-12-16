package cz.kuba.dash407.data

/** UI state only. The radio's phone application remains the authority for Bluetooth calls. */
enum class CallPhase { IDLE, REQUESTED, UNCONFIRMED, INCOMING, REPORTED, CONNECTED }

data class CallInfo(
    val phase: CallPhase = CallPhase.IDLE,
    val name: String? = null,
    val number: String? = null,
    val startedAt: Long = 0L,
    val connectedAt: Long = 0L,
    val source: String? = null,
    val canHangUp: Boolean = false,
    val canAnswer: Boolean = false,
    val commandPending: Boolean = false,
) {
    val active: Boolean get() = phase != CallPhase.IDLE
    val incoming: Boolean get() = phase == CallPhase.INCOMING
}

/** Pure state transitions, independent of Android; timestamps use elapsedRealtime. */
internal object CallSession {
    fun dialed(name: String?, number: String, source: String?, now: Long) =
        CallInfo(CallPhase.REQUESTED, name, number, now, source = source)

    fun reported(old: CallInfo, source: String, name: String?, number: String?,
                 incoming: Boolean, connectedAt: Long, canHangUp: Boolean, canAnswer: Boolean,
                 now: Long, sameSession: Boolean, pending: Boolean = false): CallInfo {
        val phase = when {
            incoming -> CallPhase.INCOMING
            connectedAt > 0L -> CallPhase.CONNECTED
            else -> CallPhase.REPORTED
        }
        val keep = sameSession && old.active && !incoming
        return CallInfo(phase, if (keep) old.name ?: name else name, if (keep) old.number ?: number else number,
            if (keep && old.startedAt > 0) old.startedAt else now,
            if (incoming) 0L else connectedAt, source, canHangUp, canAnswer && incoming, pending)
    }

    fun unconfirmed(old: CallInfo) = if (!old.active) old else old.copy(
        phase = CallPhase.UNCONFIRMED, connectedAt = 0L,
        canHangUp = false, canAnswer = false, commandPending = false)

    fun requestedTimeout(old: CallInfo) = if (old.phase == CallPhase.REQUESTED) finished() else old
    fun shouldPassDial(lastAt: Long, now: Long) = lastAt < 0L || now - lastAt >= 1000L
    fun commandStarted(old: CallInfo) = if (!old.active) old else old.copy(commandPending = true)
    fun commandTimeout(old: CallInfo) = if (!old.active) old else old.copy(
        canHangUp = false, canAnswer = false, commandPending = false)
    fun finished() = CallInfo()
}

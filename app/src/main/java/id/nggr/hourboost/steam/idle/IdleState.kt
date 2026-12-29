package id.nggr.hourboost.steam.idle

enum class IdlePhase {
    /** The user has not asked for any game to be idled. */
    STOPPED,

    /** Steam has been told that the games are being played. */
    RUNNING,

    /** Idling was requested but Steam is not reachable at the moment. */
    RECOVERING,

    /** The account is playing on another device, so HourBoost stays out of the way. */
    BLOCKED,
}

/**
 * The idle session. The duration counts only time spent in [IdlePhase.RUNNING]. It is a local
 * measurement and never a claim about the playtime that Steam records.
 */
data class IdleState(
    val phase: IdlePhase = IdlePhase.STOPPED,
    val appIds: List<Int> = emptyList(),
    val accumulatedMillis: Long = 0L,
    /** Monotonic time at which the current running stretch began. */
    val runningSince: Long? = null,
) {
    val isRequested: Boolean get() = phase != IdlePhase.STOPPED

    fun elapsedMillis(now: Long): Long =
        accumulatedMillis + (runningSince?.let { (now - it).coerceAtLeast(0L) } ?: 0L)

    /** Moves to [newPhase], starting or pausing the timer as needed. */
    fun moveTo(newPhase: IdlePhase, now: Long): IdleState {
        if (newPhase == phase) return this
        return copy(
            phase = newPhase,
            accumulatedMillis = elapsedMillis(now),
            runningSince = if (newPhase == IdlePhase.RUNNING) now else null,
        )
    }
}

package id.nggr.hourboost.steam.session

import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.idle.IdleState

enum class ConnectionStatus {
    /** The stored session has not been read yet. */
    LOADING,
    SIGNED_OUT,
    SIGNING_IN,
    OFFLINE,
    WAITING_FOR_NETWORK,
    CONNECTING,
    RECONNECTING,

    /** Steam asked the app to wait before signing in again. */
    COOLING_DOWN,
    ONLINE,
}

/** Something the user should know about, shown until dismissed. */
enum class Notice {
    IDLE_LIMIT_REACHED,

    /** Every idled game has the playtime that the user wanted. */
    TARGET_REACHED,
    SESSION_EXPIRED,
    SESSION_REPLACED,
    CONNECTION_LOST,
    ACCOUNT_DISABLED,
    LIBRARY_FAILED,

    /** Steam kept refusing the logon for a reason that waiting does not fix. */
    LOGON_REFUSED,
}

data class Account(val name: String, val displayName: String?)

data class SteamState(
    val status: ConnectionStatus = ConnectionStatus.LOADING,
    val account: Account? = null,
    val guard: GuardChallenge? = null,
    /** The address to show as a QR code during a sign-in. Steam replaces it now and then. */
    val qrUrl: String? = null,
    val signInError: SignInError? = null,
    val idle: IdleState = IdleState(),
    val libraryLoading: Boolean = false,
    val libraryUpdatedAt: Long = 0L,
    val notice: Notice? = null,
    /** Why the last connection ended, in technical words. Null while everything works. */
    val problem: String? = null,
) {
    /** The process has to stay alive in the background: to idle, or while a sign-in is approved. */
    val needsService: Boolean
        get() = idle.isRequested || status == ConnectionStatus.SIGNING_IN
}

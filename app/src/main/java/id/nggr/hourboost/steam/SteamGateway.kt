package id.nggr.hourboost.steam

import id.nggr.hourboost.data.model.Game
import kotlinx.coroutines.flow.Flow

/**
 * Everything the app needs from the Steam network. The session logic depends on this interface
 * only, which keeps the protocol library in one place and lets tests replace it.
 *
 * Every connection has an attempt number, and events carry the number of the connection that
 * produced them. That lets the caller ignore late events from a connection it has given up on.
 */
interface SteamGateway {
    val events: Flow<SteamEvent>

    /** Begins connecting. The outcome arrives as an event. Any older connection is dropped. */
    fun connect(attempt: Int)

    /** Drops the connection. No further events are produced for it. */
    fun disconnect()

    /** Runs a password sign-in on the current connection. Throws [SignInException] on failure. */
    suspend fun signIn(request: SignInRequest, guard: GuardPrompt): SignInTokens

    /**
     * Runs a sign-in that is approved in the Steam app. [show] gets the address for the QR code, and
     * a new one whenever Steam replaces it. Throws [SignInException] on failure.
     */
    suspend fun signInWithQr(show: (url: String) -> Unit): SignInTokens

    fun logOn(accountName: String, refreshToken: String)

    /** Tells Steam that the session is over, then drops the connection. */
    fun logOff()

    suspend fun fetchLibrary(): List<Game>

    /** Titles by App ID. Games that Steam does not know are left out. */
    suspend fun fetchTitles(appIds: Collection<Int>): Map<Int, String>

    /** Reports these games as being played. An empty list reports that nothing is. */
    fun setGamesPlayed(appIds: List<Int>)

    /** Appears online to friends, or offline. Steam shows the game being played only while online. */
    fun setOnline(online: Boolean)

    /** Asks Steam for a newer refresh token. Returns null when Steam keeps the current one. */
    suspend fun renewRefreshToken(refreshToken: String): String?
}

sealed interface SteamEvent {
    val attempt: Int

    data class Connected(override val attempt: Int) : SteamEvent

    /** [detail] is a short technical reason for people, such as an exception name. */
    data class Disconnected(override val attempt: Int, val detail: String? = null) : SteamEvent
    data class LoggedOn(override val attempt: Int, val steamId: Long) : SteamEvent
    data class LogOnFailed(
        override val attempt: Int,
        val reason: LogOnFailure,
        val detail: String? = null,
    ) : SteamEvent

    data class LoggedOff(
        override val attempt: Int,
        val reason: LogOffReason,
        val detail: String? = null,
    ) : SteamEvent

    data class DisplayName(override val attempt: Int, val name: String) : SteamEvent

    /** Sent when another device starts or stops playing on this account. */
    data class PlayingElsewhere(override val attempt: Int, val blocked: Boolean) : SteamEvent
}

enum class LogOnFailure {
    SESSION_INVALID,
    RATE_LIMITED,
    ACCOUNT_DISABLED,

    /** Steam or one of its servers is busy, so trying again helps. */
    TEMPORARY,

    /** An answer that trying again is not known to change. */
    UNEXPECTED,
}

enum class LogOffReason { PLAYING_ELSEWHERE, SESSION_REPLACED, OTHER }

/** The password lives only as long as the sign-in call and is never stored. */
class SignInRequest(
    val username: String,
    val password: String,
    val guardData: String?,
    val rememberSession: Boolean,
) {
    override fun toString() = "SignInRequest(redacted)"
}

class SignInTokens(
    val accountName: String,
    val refreshToken: String,
    val guardData: String?,
) {
    override fun toString() = "SignInTokens(redacted)"
}

enum class SignInError {
    WRONG_CREDENTIALS,
    RATE_LIMITED,
    GUARD_EXPIRED,
    GUARD_UNSUPPORTED,
    ACCOUNT_DISABLED,
    CONNECTION,
    STEAM_UNAVAILABLE,
    CANCELLED,
    UNKNOWN,
}

class SignInException(val error: SignInError, cause: Throwable? = null) :
    Exception(error.name, cause)

/** What Steam Guard is asking for. */
data class GuardChallenge(
    val codeType: CodeType?,
    /** Domain of the mailbox that received the code, when Steam reveals it. */
    val emailHint: String? = null,
    /** The sign-in can also be approved in the Steam mobile app. */
    val canApproveInApp: Boolean = false,
    val lastCodeWasWrong: Boolean = false,
    val checkingCode: Boolean = false,
) {
    enum class CodeType { EMAIL, AUTHENTICATOR }
}

/** Connects a running sign-in to whoever can answer a Steam Guard question. */
interface GuardPrompt {
    fun show(challenge: GuardChallenge)

    /** Suspends until the user submits a code. */
    suspend fun awaitCode(): String
}

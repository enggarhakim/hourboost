package id.nggr.hourboost

import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.GuardPrompt
import id.nggr.hourboost.steam.SignInException
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.SignInRequest
import id.nggr.hourboost.steam.SignInTokens
import id.nggr.hourboost.steam.SteamEvent
import id.nggr.hourboost.steam.SteamGateway
import id.nggr.hourboost.steam.session.IdleCheckpoint
import id.nggr.hourboost.steam.session.LibraryStorage
import id.nggr.hourboost.steam.session.SessionStorage
import id.nggr.hourboost.steam.session.SettingsSource
import id.nggr.hourboost.steam.session.StoredSession
import id.nggr.hourboost.util.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Stands in for the Steam network. Tests decide when each server reply arrives. */
class FakeGateway : SteamGateway {
    private val channel = Channel<SteamEvent>(Channel.UNLIMITED)
    override val events = channel.receiveAsFlow()

    val attempts = mutableListOf<Int>()
    val played = mutableListOf<List<Int>>()
    val logOns = mutableListOf<Pair<String, String>>()
    var logOffs = 0
    var libraryCalls = 0
    var games = listOf(Game(10, "Counter-Strike", 600), Game(570, "Dota 2", 90))
    var libraryFailure: Exception? = null
    var renewedToken: String? = null

    /** Codes that Steam accepts. Null means that Steam Guard is off. */
    var guardCode: String? = null
    var signInFailure: SignInError? = null

    val attempt get() = attempts.last()

    fun emit(event: SteamEvent) = check(channel.trySend(event).isSuccess)

    override fun connect(attempt: Int) { attempts += attempt }
    override fun disconnect() = Unit

    override suspend fun signIn(request: SignInRequest, guard: GuardPrompt): SignInTokens {
        signInFailure?.let { throw SignInException(it) }
        val expected = guardCode
        if (expected != null) {
            var wrong = false
            while (true) {
                guard.show(
                    GuardChallenge(GuardChallenge.CodeType.AUTHENTICATOR, canApproveInApp = true, lastCodeWasWrong = wrong),
                )
                if (guard.awaitCode() == expected) break
                wrong = true
            }
        }
        return SignInTokens(request.username, "refresh-token", "guard-data")
    }

    /** Each new address is shown in turn. The sign-in is approved when [qrApproved] completes. */
    val qrUrls = Channel<String>(Channel.UNLIMITED)
    var qrApproved = CompletableDeferred<String>()

    override suspend fun signInWithQr(show: (url: String) -> Unit): SignInTokens = coroutineScope {
        val shown = launch { for (url in qrUrls) show(url) }
        val name = qrApproved.await()
        shown.cancel()
        signInFailure?.let { throw SignInException(it) }
        SignInTokens(name, "refresh-token", null)
    }

    override fun logOn(accountName: String, refreshToken: String) {
        logOns += accountName to refreshToken
    }

    override fun logOff() { logOffs++ }

    override suspend fun fetchLibrary(): List<Game> {
        libraryCalls++
        libraryFailure?.let { throw it }
        return games
    }

    val online = mutableListOf<Boolean>()
    override fun setOnline(online: Boolean) { this.online += online }
    override suspend fun fetchTitles(appIds: Collection<Int>) = appIds.associateWith { "Title $it" }
    override fun setGamesPlayed(appIds: List<Int>) { played += appIds }
    override suspend fun renewRefreshToken(refreshToken: String): String? = renewedToken
}

class FakeSessions(var stored: StoredSession? = null) : SessionStorage {
    var failOnSave = false
    override fun load() = stored
    override fun save(session: StoredSession) {
        if (failOnSave) throw IllegalStateException("keystore unavailable")
        stored = session
    }
    override fun clear() { stored = null }
}

class FakeLibraries(var stored: LibraryCodec.Snapshot? = null) : LibraryStorage {
    override fun load() = stored
    override fun save(snapshot: LibraryCodec.Snapshot) { stored = snapshot }
    override fun clear() { stored = null }
}

class FakeSettings(initial: AppSettings = AppSettings()) : SettingsSource {
    override val settings = MutableStateFlow(initial)
    var checkpoint: IdleCheckpoint? = null
    override suspend fun loadCheckpoint() = checkpoint
    override suspend fun saveCheckpoint(checkpoint: IdleCheckpoint?) { this.checkpoint = checkpoint }
    override suspend fun clearAccountData() { checkpoint = null }
}

class FakeClock(private val now: () -> Long) : Clock {
    override fun monotonicMillis() = now()
    override fun wallMillis() = WALL_START + now()

    companion object { const val WALL_START = 1_800_000_000_000L }
}

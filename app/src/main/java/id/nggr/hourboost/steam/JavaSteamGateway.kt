package id.nggr.hourboost.steam

import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.steam.authentication.SteamSignIn
import id.nggr.hourboost.steam.connection.OkHttpSteamConnection
import id.nggr.hourboost.steam.connection.PlayingReports
import id.nggr.hourboost.steam.connection.SteamResults
import id.nggr.hourboost.steam.library.LibraryRequest
import id.nggr.hourboost.steam.library.Ownership
import id.nggr.hourboost.steam.library.PackageRequest
import id.nggr.hourboost.steam.library.fetchTitles
import id.nggr.hourboost.util.DiagnosticLog
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EOSType
import `in`.dragonbra.javasteam.enums.EPersonaState
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.networking.steam3.IConnectionFactory
import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientGamesPlayed
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverFriends.CMsgClientChangeStatus
import `in`.dragonbra.javasteam.steam.handlers.steamapps.License
import `in`.dragonbra.javasteam.steam.handlers.steamapps.callback.LicenseListCallback
import `in`.dragonbra.javasteam.steam.handlers.steamauthticket.SteamAuthTicket
import `in`.dragonbra.javasteam.steam.handlers.steamcloud.SteamCloud
import `in`.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent
import `in`.dragonbra.javasteam.steam.handlers.steamfriends.SteamFriends
import `in`.dragonbra.javasteam.steam.handlers.steamgamecoordinator.SteamGameCoordinator
import `in`.dragonbra.javasteam.steam.handlers.steamgameserver.SteamGameServer
import `in`.dragonbra.javasteam.steam.handlers.steammasterserver.SteamMasterServer
import `in`.dragonbra.javasteam.steam.handlers.steammatchmaking.SteamMatchmaking
import `in`.dragonbra.javasteam.steam.handlers.steamnetworking.SteamNetworking
import `in`.dragonbra.javasteam.steam.handlers.steamnotifications.SteamNotifications
import `in`.dragonbra.javasteam.steam.handlers.steamscreenshots.SteamScreenshots
import `in`.dragonbra.javasteam.steam.handlers.steamuser.ChatMode
import `in`.dragonbra.javasteam.steam.handlers.steamuser.LogOnDetails
import `in`.dragonbra.javasteam.steam.handlers.steamuser.SteamUser
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.AccountInfoCallback
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOffCallback
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.PlayingSessionStateCallback
import `in`.dragonbra.javasteam.steam.handlers.steamuserstats.SteamUserStats
import `in`.dragonbra.javasteam.steam.handlers.steamworkshop.SteamWorkshop
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.steam.steamclient.callbackmgr.CallbackMsg
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.configuration.SteamConfiguration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.future.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient

/**
 * Talks to Steam through JavaSteam.
 *
 * Every connection attempt gets a client of its own. JavaSteam 1.8.0 keeps connection state in
 * fields that a late event of a previous connection can still change, and a fresh client rules
 * that out. The configuration is shared, so the list of Steam servers is fetched only once.
 */
class JavaSteamGateway(
    httpClient: OkHttpClient,
    private val log: DiagnosticLog,
) : SteamGateway {

    private class Link(val attempt: Int, val client: SteamClient, val scope: CoroutineScope) {
        @Volatile var lastTraffic = System.nanoTime()

        @Volatile var problem: String? = null

        /** Steam sends these on its own shortly after the logon. */
        val licenses = CompletableDeferred<List<License>>()
    }

    private val channel = Channel<SteamEvent>(Channel.UNLIMITED)
    override val events = channel.receiveAsFlow()

    @Volatile private var link: Link? = null

    private val packages = PackageRequest()

    /** The region that Steam assigned to this device, which saves it the lookup next time. */
    @Volatile private var cellId: Int? = null

    private val configuration: SteamConfiguration = SteamConfiguration.create { builder ->
        builder.withProtocolTypes(ProtocolTypes.WEB_SOCKET)
        builder.withHttpClient(httpClient)
        builder.withConnectionTimeout(CONNECT_TIMEOUT_MILLIS)
        builder.withConnectionFactory(
            IConnectionFactory { _, _ ->
                val owner = link
                OkHttpSteamConnection(
                    httpClient,
                    onTraffic = { owner?.lastTraffic = System.nanoTime() },
                    onProblem = { problem ->
                        log.add(TAG, problem)
                        owner?.problem = problem
                    },
                )
            },
        )
    }

    private val errors = CoroutineExceptionHandler { _, error ->
        log.add(TAG, "Unhandled ${error.javaClass.simpleName}")
    }

    override fun connect(attempt: Int) {
        close()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + errors)
        val current = Link(attempt, createClient(scope), scope)
        link = current
        scope.launch {
            while (isActive) translate(current, current.client.waitForCallbackAsync())
        }
        // Fetches the server list on first use, which blocks.
        scope.launch {
            try {
                if (link === current) current.client.connect()
                if (link !== current) current.client.disconnect()
            } catch (e: Exception) {
                log.add(TAG, "Connecting failed: ${e.javaClass.simpleName}")
                channel.trySend(SteamEvent.Disconnected(attempt, e.javaClass.simpleName))
            }
        }
    }

    /**
     * A client that only reads the messages HourBoost needs, as ArchiSteamFarm does with its own
     * protocol library. JavaSteam drops the connection when any handler fails, so every handler
     * is a risk: in version 1.0.0 the friends list alone ended each connection right after the
     * logon. Leaving the others out also saves the traffic of asking for every friend's details.
     */
    private fun createClient(scope: CoroutineScope) = SteamClient(configuration, scope).apply {
        UNUSED_HANDLERS.forEach { removeHandler(it) }
        addHandler(PlayingReports())
    }

    override fun disconnect() = close()

    private fun close(logOff: Boolean = false) {
        val current = link ?: return
        link = null
        val cleanup = CoroutineScope(Dispatchers.IO + errors)
        cleanup.launch {
            try {
                if (logOff && current.client.isConnected) {
                    current.client.getHandler(SteamUser::class.java)?.logOff()
                } else {
                    current.client.disconnect()
                }
            } finally {
                current.scope.cancel()
            }
        }
    }

    override fun logOff() = close(logOff = true)

    private fun translate(source: Link, message: CallbackMsg) {
        val attempt = source.attempt
        val event = when (message) {
            is ConnectedCallback -> SteamEvent.Connected(attempt)
            is DisconnectedCallback -> SteamEvent.Disconnected(attempt, source.problem)
            is LoggedOnCallback -> {
                if (message.result == EResult.OK) {
                    watchHeartbeat(source)
                    cellId = message.cellID
                    SteamEvent.LoggedOn(attempt, message.clientSteamID?.convertToUInt64() ?: 0L)
                } else {
                    log.add(TAG, "Logon result ${message.result}, ${message.extendedResult}")
                    SteamEvent.LogOnFailed(
                        attempt,
                        SteamResults.logOnFailure(message.result),
                        message.result.name,
                    )
                }
            }

            is LoggedOffCallback -> {
                log.add(TAG, "Logoff result ${message.result}")
                SteamEvent.LoggedOff(attempt, SteamResults.logOffReason(message.result), message.result.name)
            }

            is AccountInfoCallback -> SteamEvent.DisplayName(attempt, message.personaName)
            is PlayingSessionStateCallback ->
                SteamEvent.PlayingElsewhere(attempt, message.isPlayingBlocked)

            is LicenseListCallback -> {
                source.licenses.complete(message.licenseList)
                return
            }

            else -> return
        }
        channel.trySend(event)
    }

    /**
     * Steam answers every heartbeat, so a long silence means that the connection is dead even if
     * the socket has not noticed, which is common after a phone changes networks.
     */
    private fun watchHeartbeat(source: Link) {
        source.lastTraffic = System.nanoTime()
        source.scope.launch {
            while (isActive) {
                delay(WATCHDOG_INTERVAL_MILLIS)
                val silence = (System.nanoTime() - source.lastTraffic) / 1_000_000
                if (silence > MAX_SILENCE_MILLIS) {
                    log.add(TAG, "No traffic for ${silence / 1000} s, giving the connection up")
                    channel.trySend(SteamEvent.Disconnected(source.attempt, "No answer from Steam"))
                    return@launch
                }
            }
        }
    }

    override suspend fun signIn(request: SignInRequest, guard: GuardPrompt): SignInTokens {
        val client = link?.client ?: throw SignInException(SignInError.CONNECTION)
        return SteamSignIn(client).run(request, guard)
    }

    override suspend fun signInWithQr(show: (url: String) -> Unit): SignInTokens {
        val client = link?.client ?: throw SignInException(SignInError.CONNECTION)
        return SteamSignIn(client).runWithQr(show)
    }

    override fun logOn(accountName: String, refreshToken: String) {
        val current = link ?: return
        val details = LogOnDetails(
            username = accountName,
            accessToken = refreshToken, // JavaSteam's name for the field, but Steam wants this one.
            shouldRememberPassword = true,
            loginID = LOGIN_ID,
            cellID = cellId,
            machineName = MACHINE_NAME,
            chatMode = ChatMode.NEW_STEAM_CHAT, // The old mode makes Steam send more than needed.
        )
        send(current) { getHandler(SteamUser::class.java)?.logOn(details) }
    }

    override suspend fun fetchLibrary(): List<Game> {
        val current = link ?: throw IllegalStateException("Not connected")
        val games = LibraryRequest(current.client).run()
        return try {
            val licenses = withTimeout(LICENSE_TIMEOUT_MILLIS) { current.licenses.await() }
            Ownership.apply(games, packages.run(current.client, licenses))
        } catch (e: Exception) {
            // The list is useful without this. Only a cancelled caller may stop here.
            currentCoroutineContext().ensureActive()
            log.add(TAG, "License details are missing: ${e.javaClass.simpleName}")
            games
        }
    }

    override suspend fun fetchTitles(appIds: Collection<Int>): Map<Int, String> =
        link?.client?.fetchTitles(appIds).orEmpty()

    override fun setGamesPlayed(appIds: List<Int>) {
        val current = link ?: return
        val message = ClientMsgProtobuf<CMsgClientGamesPlayed.Builder>(
            CMsgClientGamesPlayed::class.java,
            EMsg.ClientGamesPlayedWithDataBlob,
        )
        message.body.clientOsType = EOSType.AndroidUnknown.code()
        for (appId in appIds) {
            message.body.addGamesPlayedBuilder().gameId = appId.toLong()
        }
        send(current) { send(message) }
    }

    override fun setOnline(online: Boolean) {
        val current = link ?: return
        val message = ClientMsgProtobuf<CMsgClientChangeStatus.Builder>(
            CMsgClientChangeStatus::class.java,
            EMsg.ClientChangeStatus,
        )
        message.body.personaState = (if (online) EPersonaState.Online else EPersonaState.Offline).code()
        message.body.personaSetByUser = true
        send(current) { send(message) }
    }

    /** Messages are only queued here, so this does not block and keeps their order. */
    private inline fun send(target: Link, block: SteamClient.() -> Unit) {
        try {
            target.client.block()
        } catch (e: Exception) {
            log.add(TAG, "Message not sent: ${e.javaClass.simpleName}")
            channel.trySend(SteamEvent.Disconnected(target.attempt, e.javaClass.simpleName))
        }
    }

    override suspend fun renewRefreshToken(refreshToken: String): String? {
        val client = link?.client ?: return null
        val steamId = client.steamID ?: return null
        val result = client.authentication
            .generateAccessTokenForApp(steamId, refreshToken, allowRenewal = true)
            .await()
        return result.refreshToken.ifEmpty { null }
    }

    private companion object {
        const val TAG = "steam"
        const val MACHINE_NAME = "HourBoost"
        const val CONNECT_TIMEOUT_MILLIS = 10_000L
        const val LICENSE_TIMEOUT_MILLIS = 15_000L
        const val WATCHDOG_INTERVAL_MILLIS = 60_000L
        const val MAX_SILENCE_MILLIS = 120_000L

        /**
         * Steam ends an older session with the same number from the same public address. A number
         * of our own keeps HourBoost from ending the session of another client at home.
         */
        const val LOGIN_ID = 0x48425354

        /** Everything except SteamUser, SteamApps and SteamUnifiedMessages. */
        val UNUSED_HANDLERS = listOf(
            SteamFriends::class.java,
            SteamGameCoordinator::class.java,
            SteamGameServer::class.java,
            SteamUserStats::class.java,
            SteamMasterServer::class.java,
            SteamCloud::class.java,
            SteamWorkshop::class.java,
            SteamScreenshots::class.java,
            SteamMatchmaking::class.java,
            SteamNetworking::class.java,
            SteamContent::class.java,
            SteamAuthTicket::class.java,
            SteamNotifications::class.java,
        )
    }
}

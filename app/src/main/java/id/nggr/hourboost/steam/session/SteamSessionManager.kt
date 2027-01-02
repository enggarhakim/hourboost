package id.nggr.hourboost.steam.session

import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.GuardPrompt
import id.nggr.hourboost.steam.LogOffReason
import id.nggr.hourboost.steam.LogOnFailure
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.SignInException
import id.nggr.hourboost.steam.SignInRequest
import id.nggr.hourboost.steam.SignInTokens
import id.nggr.hourboost.steam.SteamEvent
import id.nggr.hourboost.steam.SteamGateway
import id.nggr.hourboost.steam.authentication.RefreshToken
import id.nggr.hourboost.steam.connection.ReconnectPolicy
import id.nggr.hourboost.steam.idle.IdleLimits
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.idle.IdleState
import id.nggr.hourboost.util.Clock
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Redactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The single source of truth for the Steam connection and the idle session.
 *
 * All mutable fields are confined to [scope], which must run on one thread at a time. Public
 * functions may be called from anywhere because they only post work to that scope.
 *
 * A connection is kept only while something needs it: the app is on screen, a sign-in is in
 * progress, or games are being idled.
 */
class SteamSessionManager(
    private val gateway: SteamGateway,
    private val sessions: SessionStorage,
    private val libraries: LibraryStorage,
    private val settings: SettingsSource,
    /** Identifies the current default network, or null while the device is offline. */
    private val network: StateFlow<Long?>,
    private val clock: Clock,
    private val log: DiagnosticLog,
    private val redactor: Redactor,
    private val scope: CoroutineScope,
    private val policy: ReconnectPolicy = ReconnectPolicy(),
) {
    private val _state = MutableStateFlow(SteamState())
    val state: StateFlow<SteamState> = _state.asStateFlow()

    private val _library = MutableStateFlow<List<Game>>(emptyList())
    val library: StateFlow<List<Game>> = _library.asStateFlow()

    private val ready = CompletableDeferred<Unit>()
    private var session: StoredSession? = null
    private var rememberSession = true

    private var attempt = 0
    private var failures = 0
    private var refusals = 0
    private var connectedNetwork: Long? = null
    private var pendingSignIn: PendingSignIn? = null
    private var guardCodes: Channel<String>? = null
    private var uiVisible = false

    private var playingElsewhere = false

    /** Whether Steam has said on this connection if another device is playing. */
    private var occupancyKnown = false
    private var cooldownUntil = 0L
    private var lastReplacedAt: Long? = null
    private var lastLibraryFetchAt: Long? = null

    private var signInJob: Job? = null
    private var reconnectJob: Job? = null
    private var attemptTimeoutJob: Job? = null
    private var stableJob: Job? = null
    private var backgroundJob: Job? = null
    private var resumeJob: Job? = null
    private var limitJob: Job? = null
    private var targetJob: Job? = null
    private var checkpointJob: Job? = null
    private var libraryJob: Job? = null

    /** Time idled per game in this session that the playtime from Steam does not contain yet. */
    private val uncounted = mutableMapOf<Int, Long>()
    private var creditedUntil = 0L

    private val prefs: AppSettings get() = settings.settings.value

    // region Public commands

    fun start() {
        scope.launch {
            val stored = sessions.load()
            if (stored == null) {
                _state.update { it.copy(status = ConnectionStatus.SIGNED_OUT) }
            } else {
                protect(stored)
                session = stored
                libraries.load()?.takeIf { it.steamId == stored.steamId }?.let { cached ->
                    _library.value = cached.games
                    _state.update { it.copy(libraryUpdatedAt = cached.savedAt) }
                }
                _state.update {
                    it.copy(
                        status = ConnectionStatus.OFFLINE,
                        account = Account(stored.accountName, stored.displayName),
                    )
                }
            }
            log.add(TAG, "Started, stored session: ${stored != null}")
            ready.complete(Unit)
            launch { gateway.events.collect(::onEvent) }
            launch { network.collect(::onNetworkChanged) }
            launch {
                settings.settings.map { it.idleLimitMinutes }.distinctUntilChanged()
                    .collect { scheduleLimit() }
            }
            launch {
                settings.settings.map { it.targetHours }.distinctUntilChanged().collect { applyTargets() }
            }
            launch {
                settings.settings.map { it.showOnSteam }.distinctUntilChanged().drop(1).collect { show ->
                    if (_state.value.status == ConnectionStatus.ONLINE) gateway.setOnline(show)
                }
            }
        }
    }

    fun signIn(username: String, password: String, remember: Boolean) = command {
        if (session != null || signInJob?.isActive == true || pendingSignIn != null) return@command
        val name = username.trim()
        if (name.isEmpty() || password.isEmpty()) {
            _state.update { it.copy(signInError = SignInError.WRONG_CREDENTIALS) }
            return@command
        }
        redactor.protect(name)
        rememberSession = remember
        beginSignIn(
            PendingSignIn.Password(SignInRequest(name, password, guardData = null, rememberSession = remember)),
        )
    }

    /** Signs in with a QR code that the user scans or opens in the Steam app. */
    fun signInWithQr(remember: Boolean) = command {
        if (session != null || signInJob?.isActive == true || pendingSignIn != null) return@command
        rememberSession = remember
        beginSignIn(PendingSignIn.Qr)
    }

    private fun beginSignIn(request: PendingSignIn) {
        pendingSignIn = request
        failures = 0
        cooldownUntil = 0L
        _state.update {
            it.copy(status = ConnectionStatus.SIGNING_IN, signInError = null, notice = null, problem = null)
        }
        if (network.value == null) failSignIn(SignInError.CONNECTION) else openConnection()
    }

    fun submitGuardCode(code: String) = command {
        val text = code.trim().uppercase()
        if (text.isNotEmpty()) guardCodes?.trySend(text)
    }

    fun cancelSignIn() = command {
        if (_state.value.status == ConnectionStatus.SIGNING_IN) failSignIn(null)
    }

    /** Signs out and removes every trace of the account from the device. */
    fun signOut() = command {
        log.add(TAG, "Signing out")
        clearAccount(notice = null)
    }

    fun startIdle(appIds: Collection<Int>) = command {
        val games = IdleLimits.sanitize(appIds)
        if (games.isEmpty() || session == null) return@command
        val idle = _state.value.idle
        if (idle.isRequested) {
            // Changing the games keeps the timer running.
            setIdle(idle.copy(appIds = games))
            log.add(TAG, "Idle games changed, now ${games.size}")
            if (idle.phase == IdlePhase.RUNNING) playNow()
            saveCheckpoint()
        } else {
            log.add(TAG, "Idle requested for ${games.size} games")
            beginIdle(games, elapsed = 0L)
        }
    }

    fun stopIdle() = command { endIdle(notice = null) }

    /**
     * Continues an idle session that was cut short because Android ended the process.
     * Calls [onDone] with whether there was anything to resume.
     */
    fun resumeInterruptedIdle(onDone: (Boolean) -> Unit = {}) = command {
        if (!_state.value.idle.isRequested && session != null) {
            val checkpoint = settings.loadCheckpoint()
            val games = IdleLimits.sanitize(checkpoint?.appIds.orEmpty())
            if (checkpoint != null && games.isNotEmpty()) {
                if (prefs.restoreIdle) {
                    log.add(TAG, "Resuming an interrupted idle session")
                    beginIdle(games, checkpoint.elapsedMillis)
                } else {
                    settings.saveCheckpoint(null)
                }
            }
        }
        onDone(_state.value.idle.isRequested)
    }

    fun refreshLibrary() = command { loadLibrary() }

    /** Titles of games that are not in the library. Empty when Steam cannot be asked right now. */
    suspend fun titlesOf(appIds: Collection<Int>): Map<Int, String> = try {
        gateway.fetchTitles(appIds)
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        log.add(TAG, "Titles could not be loaded: ${e.javaClass.simpleName}")
        emptyMap()
    }

    /** Connects now instead of waiting for the next automatic attempt. */
    fun reconnectNow() = command {
        if (session == null || _state.value.status !in RETRYABLE) return@command
        failures = 0
        openConnection()
    }

    fun setUiVisible(visible: Boolean) = command {
        uiVisible = visible
        backgroundJob?.cancel()
        if (visible) {
            if (session != null && _state.value.status == ConnectionStatus.OFFLINE) openConnection()
        } else {
            backgroundJob = scope.launch {
                delay(BACKGROUND_GRACE_MILLIS)
                if (!connectionWanted()) closeConnection(ConnectionStatus.OFFLINE)
            }
        }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun dismissSignInError() = _state.update { it.copy(signInError = null) }

    private fun command(block: suspend () -> Unit) {
        scope.launch {
            ready.await()
            block()
        }
    }

    // endregion

    // region Connection

    private fun connectionWanted(): Boolean =
        uiVisible || _state.value.idle.isRequested || pendingSignIn != null || signInJob?.isActive == true

    private fun openConnection() {
        reconnectJob?.cancel()
        attemptTimeoutJob?.cancel()
        stableJob?.cancel()
        gateway.disconnect()

        val currentNetwork = network.value
        if (currentNetwork == null) {
            setStatus(ConnectionStatus.WAITING_FOR_NETWORK)
            return
        }
        val cooldown = cooldownUntil - clock.monotonicMillis()
        if (cooldown > 0) {
            setStatus(ConnectionStatus.COOLING_DOWN)
            retryAfter(cooldown)
            return
        }
        val stored = session
        if (stored != null && RefreshToken.isExpired(stored.refreshToken, clock.wallMillis() / 1000)) {
            log.add(TAG, "Stored session has expired")
            clearAccount(Notice.SESSION_EXPIRED)
            return
        }

        attempt++
        occupancyKnown = false
        connectedNetwork = currentNetwork
        if (_state.value.status != ConnectionStatus.SIGNING_IN) {
            setStatus(
                if (failures > 0 || _state.value.idle.isRequested) {
                    ConnectionStatus.RECONNECTING
                } else {
                    ConnectionStatus.CONNECTING
                },
            )
        }
        val thisAttempt = attempt
        attemptTimeoutJob = scope.launch {
            delay(ATTEMPT_TIMEOUT_MILLIS)
            log.add(TAG, "Connection attempt timed out")
            onDisconnected(thisAttempt, "No answer from Steam")
        }
        gateway.connect(thisAttempt)
    }

    private fun closeConnection(status: ConnectionStatus) {
        cancelConnectionJobs()
        attempt++ // Any event that is still queued now belongs to the past.
        gateway.logOff()
        setStatus(status)
    }

    private fun cancelConnectionJobs() {
        reconnectJob?.cancel()
        attemptTimeoutJob?.cancel()
        stableJob?.cancel()
        resumeJob?.cancel()
        libraryJob?.cancel()
        _state.update { it.copy(libraryLoading = false) }
    }

    private fun retryAfter(millis: Long) {
        reconnectJob = scope.launch {
            delay(millis)
            if (connectionWanted()) openConnection() else setStatus(ConnectionStatus.OFFLINE)
        }
    }

    private fun onNetworkChanged(current: Long?) {
        if (session == null && _state.value.status != ConnectionStatus.SIGNING_IN) return
        when {
            current == null -> {
                if (_state.value.status in setOf(ConnectionStatus.OFFLINE, ConnectionStatus.COOLING_DOWN)) return
                log.add(TAG, "Network lost")
                cancelConnectionJobs()
                attempt++
                gateway.disconnect()
                if (_state.value.status == ConnectionStatus.SIGNING_IN) {
                    failSignIn(SignInError.CONNECTION)
                } else {
                    connectionLost(ConnectionStatus.WAITING_FOR_NETWORK)
                }
            }

            _state.value.status == ConnectionStatus.WAITING_FOR_NETWORK -> {
                log.add(TAG, "Network available")
                failures = 0
                if (connectionWanted()) openConnection() else setStatus(ConnectionStatus.OFFLINE)
            }

            // The old socket belongs to a network the device has left, so replace it right away.
            current != connectedNetwork && _state.value.status in ON_NETWORK -> {
                log.add(TAG, "Network changed")
                failures = 0
                pauseIdle(IdlePhase.RECOVERING)
                if (connectionWanted()) openConnection() else closeConnection(ConnectionStatus.OFFLINE)
            }
        }
    }

    private fun onEvent(event: SteamEvent) {
        if (event.attempt != attempt) return
        when (event) {
            is SteamEvent.Connected -> onConnected()
            is SteamEvent.Disconnected -> onDisconnected(event.attempt, event.detail)
            is SteamEvent.LoggedOn -> onLoggedOn(event.steamId)
            is SteamEvent.LogOnFailed -> onLogOnFailed(event.reason, event.detail)
            is SteamEvent.LoggedOff -> onLoggedOff(event.reason, event.detail)
            is SteamEvent.DisplayName -> onDisplayName(event.name)
            is SteamEvent.PlayingElsewhere -> onPlayingElsewhere(event.blocked)
        }
    }

    private fun onConnected() {
        val request = pendingSignIn
        val stored = session
        when {
            request != null -> runSignIn(request)
            stored != null -> gateway.logOn(stored.accountName, stored.refreshToken)
        }
    }

    private fun onDisconnected(fromAttempt: Int, detail: String?) {
        if (fromAttempt != attempt) return
        _state.update { it.copy(problem = detail) }
        cancelConnectionJobs()
        attempt++
        gateway.disconnect()
        if (_state.value.status == ConnectionStatus.SIGNING_IN) {
            failSignIn(SignInError.CONNECTION)
            return
        }
        log.add(TAG, "Disconnected (${detail ?: "no reason given"}), failures so far: $failures")
        connectionLost(ConnectionStatus.RECONNECTING)
    }

    /** Decides what happens after an established or attempted connection is gone. */
    private fun connectionLost(next: ConnectionStatus) {
        pauseIdle(IdlePhase.RECOVERING)
        when {
            !connectionWanted() -> setStatus(ConnectionStatus.OFFLINE)

            !prefs.autoReconnect -> {
                setStatus(ConnectionStatus.OFFLINE)
                if (_state.value.idle.isRequested) endIdle(Notice.CONNECTION_LOST)
            }

            next == ConnectionStatus.WAITING_FOR_NETWORK -> setStatus(next)

            else -> {
                setStatus(ConnectionStatus.RECONNECTING)
                retryAfter(policy.delayFor(failures++))
            }
        }
    }

    private fun onLoggedOn(steamId: Long) {
        attemptTimeoutJob?.cancel()
        val stored = session?.copy(steamId = steamId) ?: return
        redactor.protect(steamId.toString())
        updateSession(stored)
        refusals = 0
        _state.update { it.copy(status = ConnectionStatus.ONLINE, problem = null) }
        log.add(TAG, "Signed in to Steam")
        // Steam treats every new connection as offline until told otherwise.
        if (prefs.showOnSteam) gateway.setOnline(true)

        stableJob = scope.launch {
            delay(STABLE_AFTER_MILLIS)
            failures = 0
        }
        // Steam reports right after the logon whether another device is playing. Waiting for that
        // keeps HourBoost from interrupting a game the user is really playing.
        if (playingElsewhere) {
            pauseIdle(IdlePhase.BLOCKED)
            resumeWhenFree(BLOCK_RELEASE_MILLIS)
        } else if (_state.value.idle.isRequested) {
            playWhenKnownFree()
        }
        val age = clock.wallMillis() - _state.value.libraryUpdatedAt
        if (_library.value.isEmpty() || age !in 0..LIBRARY_MAX_AGE_MILLIS) loadLibrary()
        renewTokenIfNeeded(stored)
    }

    private fun onLogOnFailed(reason: LogOnFailure, detail: String?) {
        log.add(TAG, "Logon failed: $reason ($detail)")
        when (reason) {
            LogOnFailure.SESSION_INVALID -> clearAccount(Notice.SESSION_EXPIRED)

            LogOnFailure.ACCOUNT_DISABLED -> clearAccount(Notice.ACCOUNT_DISABLED)

            LogOnFailure.RATE_LIMITED -> {
                cooldownUntil = clock.monotonicMillis() + ReconnectPolicy.RATE_LIMIT_COOLDOWN_MILLIS
                pauseIdle(IdlePhase.RECOVERING)
                openConnection() // Notices the cooldown and waits for it.
            }

            LogOnFailure.TEMPORARY -> onDisconnected(attempt, detail)

            // Trying for ever would only hide the reason, so say it after a few attempts.
            LogOnFailure.UNEXPECTED -> if (++refusals < MAX_REFUSALS) {
                onDisconnected(attempt, detail)
            } else {
                refusals = 0
                closeConnection(ConnectionStatus.OFFLINE)
                endIdle(null)
                _state.update { it.copy(problem = detail, notice = Notice.LOGON_REFUSED) }
            }
        }
    }

    private fun onLoggedOff(reason: LogOffReason, detail: String?) {
        log.add(TAG, "Logged off by Steam: $reason ($detail)")
        when (reason) {
            LogOffReason.PLAYING_ELSEWHERE -> {
                playingElsewhere = true
                onDisconnected(attempt, detail)
            }

            LogOffReason.SESSION_REPLACED -> {
                val now = clock.monotonicMillis()
                val previous = lastReplacedAt
                lastReplacedAt = now
                if (previous != null && now - previous < REPLACED_WINDOW_MILLIS) {
                    // Two clients taking the session from each other would never end.
                    closeConnection(ConnectionStatus.OFFLINE)
                    endIdle(Notice.SESSION_REPLACED)
                } else {
                    onDisconnected(attempt, detail)
                }
            }

            LogOffReason.OTHER -> onDisconnected(attempt, detail)
        }
    }

    private fun onDisplayName(name: String) {
        val stored = session ?: return
        if (name.isBlank() || name == stored.displayName) return
        redactor.protect(name)
        updateSession(stored.copy(displayName = name))
    }

    // endregion

    // region Sign-in

    private fun runSignIn(request: PendingSignIn) {
        attemptTimeoutJob?.cancel()
        pendingSignIn = null
        val codes = Channel<String>(Channel.CONFLATED)
        guardCodes = codes
        val prompt = object : GuardPrompt {
            override fun show(challenge: GuardChallenge) {
                if (guardCodes === codes) _state.update { it.copy(guard = challenge) }
            }

            override suspend fun awaitCode(): String = codes.receive()
        }
        signInJob = scope.launch {
            try {
                val tokens = when (request) {
                    is PendingSignIn.Password -> gateway.signIn(request.details, prompt)
                    PendingSignIn.Qr -> gateway.signInWithQr { url ->
                        if (guardCodes === codes) _state.update { it.copy(qrUrl = url) }
                    }
                }
                val stored = StoredSession(
                    accountName = nameOf(request, tokens),
                    refreshToken = tokens.refreshToken,
                    guardData = tokens.guardData,
                )
                protect(stored)
                session = stored
                guardCodes = null
                _library.value = emptyList()
                _state.update {
                    it.copy(
                        status = ConnectionStatus.CONNECTING,
                        account = Account(stored.accountName, null),
                        guard = null,
                        qrUrl = null,
                        libraryUpdatedAt = 0L,
                    )
                }
                log.add(TAG, "Sign-in accepted")
                gateway.logOn(stored.accountName, stored.refreshToken)
                val thisAttempt = attempt
                attemptTimeoutJob = scope.launch {
                    delay(ATTEMPT_TIMEOUT_MILLIS)
                    onDisconnected(thisAttempt, "No answer from Steam")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SignInException) {
                failSignIn(e.error)
            } catch (e: Exception) {
                log.add(TAG, "Unexpected sign-in failure: ${e.javaClass.simpleName}")
                failSignIn(SignInError.UNKNOWN)
            }
        }
    }

    /** The logon needs the account name, and with a QR code only Steam can tell it. */
    private fun nameOf(request: PendingSignIn, tokens: SignInTokens): String = tokens.accountName.ifEmpty {
        (request as? PendingSignIn.Password)?.details?.username ?: throw SignInException(SignInError.UNKNOWN)
    }

    /** Ends a sign-in. A null [error] means that the user cancelled it. */
    private fun failSignIn(error: SignInError?) {
        log.add(TAG, "Sign-in ended: ${error ?: "cancelled"}")
        val job = signInJob
        signInJob = null
        pendingSignIn = null
        guardCodes = null
        cancelConnectionJobs()
        attempt++
        gateway.disconnect()
        _state.update {
            it.copy(status = ConnectionStatus.SIGNED_OUT, guard = null, qrUrl = null, signInError = error)
        }
        job?.cancel() // Last, because this function may be running inside that job.
    }

    private fun clearAccount(notice: Notice?) {
        signInJob?.cancel()
        signInJob = null
        pendingSignIn = null
        guardCodes = null
        cancelConnectionJobs()
        limitJob?.cancel()
        checkpointJob?.cancel()
        targetJob?.cancel()
        uncounted.clear()
        attempt++
        gateway.logOff()
        session = null
        playingElsewhere = false
        cooldownUntil = 0L
        failures = 0
        lastReplacedAt = null
        lastLibraryFetchAt = null
        sessions.clear()
        libraries.clear()
        _library.value = emptyList()
        _state.value = SteamState(status = ConnectionStatus.SIGNED_OUT, notice = notice)
        scope.launch { settings.clearAccountData() }
    }

    private fun protect(stored: StoredSession) {
        redactor.protect(stored.accountName)
        redactor.protect(stored.refreshToken)
        redactor.protect(stored.guardData)
        redactor.protect(stored.displayName)
        if (stored.steamId != 0L) redactor.protect(stored.steamId.toString())
    }

    private fun updateSession(stored: StoredSession) {
        session = stored
        _state.update { it.copy(account = Account(stored.accountName, stored.displayName)) }
        if (rememberSession) {
            try {
                sessions.save(stored)
            } catch (e: Exception) {
                // The session keeps working in memory. It is never written unencrypted instead.
                log.add(TAG, "Session could not be stored: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun renewTokenIfNeeded(stored: StoredSession) {
        if (!RefreshToken.shouldRenew(stored.refreshToken, clock.wallMillis() / 1000)) return
        scope.launch {
            try {
                val renewed = gateway.renewRefreshToken(stored.refreshToken) ?: return@launch
                redactor.protect(renewed)
                session?.let { updateSession(it.copy(refreshToken = renewed)) }
                log.add(TAG, "Refresh token renewed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add(TAG, "Refresh token not renewed: ${e.javaClass.simpleName}")
            }
        }
    }

    // endregion

    // region Idling

    private fun beginIdle(games: List<Int>, elapsed: Long) {
        uncounted.clear() // Steam has counted the last session by now.
        setIdle(IdleState(IdlePhase.RECOVERING, games, accumulatedMillis = elapsed))
        _state.update { it.copy(notice = null) }
        saveCheckpoint()
        when (_state.value.status) {
            ConnectionStatus.ONLINE -> if (playingElsewhere) {
                // Not pauseIdle, which would cancel a resume that is already scheduled.
                setIdle(_state.value.idle.moveTo(IdlePhase.BLOCKED, clock.monotonicMillis()))
            } else {
                playWhenKnownFree()
            }

            ConnectionStatus.OFFLINE -> openConnection()
            else -> Unit // A connection is on its way and picks the games up.
        }
    }

    /**
     * Steam reports after each logon whether another device is playing. Nothing is sent before that
     * report, however slow it is, because it would interrupt the other device. The wait has an end
     * in case Steam ever stops sending the report.
     */
    private fun playWhenKnownFree() {
        if (occupancyKnown) playNow() else resumeWhenFree(REPORT_TIMEOUT_MILLIS)
    }

    private fun playNow() {
        val idle = _state.value.idle
        if (!idle.isRequested || _state.value.status != ConnectionStatus.ONLINE) return
        val games = idle.appIds.filterNot(::isTargetReached)
        if (games.isEmpty()) {
            endIdle(Notice.TARGET_REACHED)
            return
        }
        gateway.setGamesPlayed(games)
        setIdle(idle.copy(appIds = games).moveTo(IdlePhase.RUNNING, clock.monotonicMillis()))
        log.add(TAG, "Idling ${games.size} games")
        scheduleLimit()
        scheduleTargets()
        // Targets are measured from the playtime that Steam knows, so it should be a recent one.
        if (games.any { it in prefs.targetHours }) loadLibrary()
        checkpointJob?.cancel()
        checkpointJob = scope.launch {
            while (true) {
                delay(CHECKPOINT_MILLIS)
                saveCheckpoint()
            }
        }
    }

    /** Stops the timer without giving up on the session. */
    private fun pauseIdle(phase: IdlePhase) {
        resumeJob?.cancel()
        val idle = _state.value.idle
        if (!idle.isRequested || idle.phase == phase) return
        limitJob?.cancel()
        targetJob?.cancel()
        checkpointJob?.cancel()
        setIdle(idle.moveTo(phase, clock.monotonicMillis()))
        saveCheckpoint()
    }

    private fun endIdle(notice: Notice?) {
        limitJob?.cancel()
        targetJob?.cancel()
        checkpointJob?.cancel()
        val idle = _state.value.idle
        if (idle.isRequested) {
            if (idle.phase == IdlePhase.RUNNING) gateway.setGamesPlayed(emptyList())
            log.add(TAG, "Idling ended${notice?.let { ": $it" }.orEmpty()}")
            setIdle(IdleState())
            saveCheckpoint()
            if (_state.value.status == ConnectionStatus.ONLINE) {
                scope.launch {
                    delay(PLAYTIME_UPDATE_MILLIS)
                    loadLibrary()
                    if (!connectionWanted()) {
                        libraryJob?.join()
                        if (!connectionWanted()) closeConnection(ConnectionStatus.OFFLINE)
                    }
                }
            } else if (!connectionWanted()) {
                closeConnection(ConnectionStatus.OFFLINE)
            }
        }
        if (notice != null) _state.update { it.copy(notice = notice) }
    }

    private fun onPlayingElsewhere(blocked: Boolean) {
        val firstReport = !occupancyKnown
        occupancyKnown = true
        if (blocked) {
            if (playingElsewhere && resumeJob?.isActive != true) return // Steam repeats itself.
            playingElsewhere = true
            log.add(TAG, "The account is playing on another device")
            pauseIdle(IdlePhase.BLOCKED)
        } else if (playingElsewhere) {
            log.add(TAG, "The other device stopped playing")
            resumeWhenFree(BLOCK_RELEASE_MILLIS)
        } else if (firstReport && _state.value.idle.phase == IdlePhase.RECOVERING) {
            resumeJob?.cancel()
            playNow()
        }
    }

    /** Waits a moment, so that switching between two games elsewhere is not disturbed. */
    private fun resumeWhenFree(delayMillis: Long) {
        resumeJob?.cancel()
        resumeJob = scope.launch {
            delay(delayMillis)
            playingElsewhere = false
            occupancyKnown = true
            playNow()
        }
    }

    private fun scheduleLimit() {
        limitJob?.cancel()
        val idle = _state.value.idle
        val limit = prefs.idleLimitMinutes * 60_000L
        if (limit <= 0 || idle.phase != IdlePhase.RUNNING) return
        limitJob = scope.launch {
            delay((limit - idle.elapsedMillis(clock.monotonicMillis())).coerceAtLeast(0L))
            limitJob = null // This job is about to finish, so ending the session must not cancel it.
            endIdle(Notice.IDLE_LIMIT_REACHED)
        }
    }

    /** Time left until [appId] has the playtime the user wants, or null without a target. */
    private fun untilTarget(appId: Int): Long? {
        val hours = prefs.targetHours[appId] ?: return null
        val game = _library.value.firstOrNull { it.appId == appId } ?: return null
        return hours * 3_600_000L - game.playtimeMinutes * 60_000L - (uncounted[appId] ?: 0L)
    }

    private fun isTargetReached(appId: Int): Boolean {
        creditIdledTime()
        return untilTarget(appId)?.let { it <= 0 } ?: false
    }

    private fun scheduleTargets() {
        targetJob?.cancel()
        val idle = _state.value.idle
        if (idle.phase != IdlePhase.RUNNING) return
        creditIdledTime()
        val next = idle.appIds.mapNotNull(::untilTarget).minOrNull() ?: return
        targetJob = scope.launch {
            delay(next.coerceAtLeast(0L))
            targetJob = null // This job is about to finish, so ending the session must not cancel it.
            applyTargets()
        }
    }

    /** Takes out the games that have reached their target and goes on with the others. */
    private fun applyTargets() {
        val idle = _state.value.idle
        if (idle.phase != IdlePhase.RUNNING) return
        val games = idle.appIds.filterNot(::isTargetReached)
        when {
            games.isEmpty() -> endIdle(Notice.TARGET_REACHED)
            games.size == idle.appIds.size -> scheduleTargets()
            else -> {
                log.add(TAG, "Target reached by ${idle.appIds.size - games.size} games")
                setIdle(idle.copy(appIds = games))
                gateway.setGamesPlayed(games)
                saveCheckpoint()
                scheduleTargets()
            }
        }
    }

    /** Adds the time since the last call to every game that was idled during it. */
    private fun creditIdledTime() {
        val now = clock.monotonicMillis()
        val idle = _state.value.idle
        if (idle.phase == IdlePhase.RUNNING) {
            for (appId in idle.appIds) uncounted.merge(appId, now - creditedUntil, Long::plus)
        }
        creditedUntil = now
    }

    /** Steam counts a running session with a delay, so only what it has added by now is taken off. */
    private fun settleUncounted(before: List<Game>, after: List<Game>) {
        creditIdledTime()
        val old = before.associate { it.appId to it.playtimeMinutes }
        for (game in after) {
            val idled = uncounted[game.appId] ?: continue
            val counted = (game.playtimeMinutes - (old[game.appId] ?: 0)) * 60_000L
            uncounted[game.appId] = (idled - counted).coerceAtLeast(0L)
        }
    }

    private fun setIdle(idle: IdleState) {
        creditIdledTime()
        _state.update { it.copy(idle = idle) }
    }

    private fun saveCheckpoint() {
        val idle = _state.value.idle
        val checkpoint = if (idle.isRequested) {
            IdleCheckpoint(idle.appIds, idle.elapsedMillis(clock.monotonicMillis()))
        } else {
            null
        }
        scope.launch { settings.saveCheckpoint(checkpoint) }
    }

    // endregion

    // region Library

    private fun loadLibrary() {
        if (_state.value.status != ConnectionStatus.ONLINE || libraryJob?.isActive == true) return
        val now = clock.monotonicMillis()
        if (lastLibraryFetchAt?.let { now - it < LIBRARY_MIN_INTERVAL_MILLIS } == true) return
        lastLibraryFetchAt = now
        _state.update { it.copy(libraryLoading = true) }
        libraryJob = scope.launch {
            try {
                val games = withKnownOwnership(gateway.fetchLibrary())
                val savedAt = clock.wallMillis()
                settleUncounted(before = _library.value, after = games)
                _library.value = games
                _state.update { it.copy(libraryUpdatedAt = savedAt) }
                applyTargets()
                log.add(TAG, "Library loaded, ${games.size} games")
                val stored = session
                if (stored != null && rememberSession) {
                    libraries.save(LibraryCodec.Snapshot(stored.steamId, savedAt, games))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add(TAG, "Library could not be loaded: ${e.javaClass.simpleName}")
                _state.update { it.copy(notice = Notice.LIBRARY_FAILED) }
            } finally {
                _state.update { it.copy(libraryLoading = false) }
            }
        }
    }

    /** License data can be missing from an answer. What was learned earlier is still right then. */
    private fun withKnownOwnership(games: List<Game>): List<Game> {
        if (games.any { it.free != null }) return games
        val known = _library.value.associateBy { it.appId }
        return games.map { game ->
            known[game.appId]?.let { game.copy(addedAt = it.addedAt, free = it.free) } ?: game
        }
    }

    // endregion

    private fun setStatus(status: ConnectionStatus) = _state.update { it.copy(status = status) }

    private sealed interface PendingSignIn {
        class Password(val details: SignInRequest) : PendingSignIn
        data object Qr : PendingSignIn
    }

    private companion object {
        const val TAG = "session"
        const val ATTEMPT_TIMEOUT_MILLIS = 45_000L
        const val MAX_REFUSALS = 3
        const val STABLE_AFTER_MILLIS = 60_000L
        const val BACKGROUND_GRACE_MILLIS = 60_000L
        const val REPORT_TIMEOUT_MILLIS = 15_000L
        const val BLOCK_RELEASE_MILLIS = 60_000L
        const val REPLACED_WINDOW_MILLIS = 60 * 60_000L
        const val CHECKPOINT_MILLIS = 5 * 60_000L
        const val PLAYTIME_UPDATE_MILLIS = 10_000L
        const val LIBRARY_MIN_INTERVAL_MILLIS = 5_000L
        const val LIBRARY_MAX_AGE_MILLIS = 6 * 60 * 60_000L
        val RETRYABLE = setOf(
            ConnectionStatus.OFFLINE,
            ConnectionStatus.RECONNECTING,
            ConnectionStatus.WAITING_FOR_NETWORK,
        )
        val ON_NETWORK = setOf(
            ConnectionStatus.ONLINE,
            ConnectionStatus.CONNECTING,
            ConnectionStatus.RECONNECTING,
        )
    }
}

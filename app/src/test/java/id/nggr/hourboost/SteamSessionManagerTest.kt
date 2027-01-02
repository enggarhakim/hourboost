package id.nggr.hourboost

import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.steam.LogOffReason
import id.nggr.hourboost.steam.LogOnFailure
import id.nggr.hourboost.steam.SignInError
import id.nggr.hourboost.steam.SteamEvent
import id.nggr.hourboost.steam.connection.ReconnectPolicy
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.IdleCheckpoint
import id.nggr.hourboost.steam.session.Notice
import id.nggr.hourboost.steam.session.SteamSessionManager
import id.nggr.hourboost.steam.session.StoredSession
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Redactor
import java.util.Base64
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SteamSessionManagerTest {

    private class Rig(
        val test: TestScope,
        stored: StoredSession? = StoredSession("gaben_test", "refresh-token", 76561190000000001L),
        settings: AppSettings = AppSettings(),
        checkpoint: IdleCheckpoint? = null,
    ) {
        val gateway = FakeGateway()
        val sessions = FakeSessions(stored)
        val libraries = FakeLibraries()
        val settings = FakeSettings(settings).also { it.checkpoint = checkpoint }
        val network = MutableStateFlow<Long?>(1L)
        val clock = FakeClock { test.currentTime }
        val redactor = Redactor()
        val log = DiagnosticLog(redactor, clock)
        val manager = SteamSessionManager(
            gateway, sessions, libraries, this.settings, network, clock, log, redactor,
            test.backgroundScope, ReconnectPolicy(jitter = 0.0),
        )
        val state get() = manager.state.value

        fun start(visible: Boolean = true) {
            manager.start()
            if (visible) manager.setUiVisible(true)
            test.runCurrent()
        }

        fun pass(millis: Long) {
            test.advanceTimeBy(millis)
            test.runCurrent()
        }

        fun send(event: SteamEvent) {
            gateway.emit(event)
            test.runCurrent()
        }

        fun logOn() {
            send(SteamEvent.Connected(gateway.attempt))
            send(SteamEvent.LoggedOn(gateway.attempt, 76561190000000001L))
        }

        /** Steam reports after every logon whether another device is playing. */
        fun comeOnline() {
            logOn()
            send(SteamEvent.PlayingElsewhere(gateway.attempt, blocked = false))
        }

        fun idle(vararg ids: Int) {
            manager.startIdle(ids.toList())
            test.runCurrent()
        }
    }

    // Sign-in

    @Test fun `first start without a session asks for a sign-in and does not connect`() = runTest {
        val rig = Rig(this, stored = null)
        rig.start()
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertTrue(rig.gateway.attempts.isEmpty())
    }

    @Test fun `password sign-in with a wrong and then a right guard code`() = runTest {
        val rig = Rig(this, stored = null)
        rig.gateway.guardCode = "ABC12"
        rig.start()
        rig.manager.signIn(" newuser ", "secret-password", remember = true)
        runCurrent()
        assertEquals(ConnectionStatus.SIGNING_IN, rig.state.status)
        assertTrue(rig.state.needsService)

        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        assertNotNull(rig.state.guard)
        rig.manager.submitGuardCode("wrong")
        runCurrent()
        assertTrue(rig.state.guard!!.lastCodeWasWrong)
        rig.manager.submitGuardCode("abc12")
        runCurrent()

        assertNull(rig.state.guard)
        assertEquals(listOf("newuser" to "refresh-token"), rig.gateway.logOns)
        assertNull("Nothing is stored before Steam accepts the token", rig.sessions.stored)
        rig.send(SteamEvent.LoggedOn(rig.gateway.attempt, 76561190000000002L))
        assertEquals(ConnectionStatus.ONLINE, rig.state.status)
        assertEquals("newuser", rig.sessions.stored!!.accountName)
        assertEquals(76561190000000002L, rig.sessions.stored!!.steamId)
    }

    @Test fun `sign-in with a QR code shows each new address and then logs on`() = runTest {
        val rig = Rig(this, stored = null)
        rig.start()
        rig.manager.signInWithQr(remember = true)
        runCurrent()
        assertTrue("The app stays alive while the code is approved", rig.state.needsService)
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.gateway.qrUrls.send("https://s.team/q/1/1")
        runCurrent()
        assertEquals("https://s.team/q/1/1", rig.state.qrUrl)
        rig.gateway.qrUrls.send("https://s.team/q/1/2")
        rig.pass(60_000)
        assertEquals("https://s.team/q/1/2", rig.state.qrUrl)

        rig.gateway.qrApproved.complete("newuser")
        runCurrent()
        assertNull(rig.state.qrUrl)
        assertEquals(listOf("newuser" to "refresh-token"), rig.gateway.logOns)
        rig.send(SteamEvent.LoggedOn(rig.gateway.attempt, 76561190000000002L))
        assertEquals("newuser", rig.sessions.stored!!.accountName)
    }

    @Test fun `a QR sign-in can be cancelled or can expire, and then started again`() = runTest {
        val rig = Rig(this, stored = null)
        rig.start()
        rig.manager.signInWithQr(remember = true)
        runCurrent()
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.gateway.qrUrls.send("https://s.team/q/1/1")
        runCurrent()
        rig.manager.cancelSignIn()
        runCurrent()
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertNull(rig.state.qrUrl)
        assertNull(rig.state.signInError)

        rig.gateway.signInFailure = SignInError.GUARD_EXPIRED
        rig.manager.signInWithQr(remember = true)
        runCurrent()
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.gateway.qrApproved.complete("")
        runCurrent()
        assertEquals(SignInError.GUARD_EXPIRED, rig.state.signInError)
        assertNull(rig.state.qrUrl)
    }

    @Test fun `session is kept in memory only when the user does not want it remembered`() = runTest {
        val rig = Rig(this, stored = null)
        rig.start()
        rig.manager.signIn("newuser", "secret-password", remember = false)
        runCurrent()
        rig.comeOnline()
        assertEquals(ConnectionStatus.ONLINE, rig.state.status)
        assertNull(rig.sessions.stored)
        assertNull(rig.libraries.stored)
    }

    @Test fun `failing key store never breaks the running session`() = runTest {
        val rig = Rig(this, stored = null)
        rig.sessions.failOnSave = true
        rig.start()
        rig.manager.signIn("newuser", "secret-password", remember = true)
        runCurrent()
        rig.comeOnline()
        assertEquals(ConnectionStatus.ONLINE, rig.state.status)
        assertNull(rig.sessions.stored)
    }

    @Test fun `wrong password returns to the login screen with the reason`() = runTest {
        val rig = Rig(this, stored = null)
        rig.gateway.signInFailure = SignInError.WRONG_CREDENTIALS
        rig.start()
        rig.manager.signIn("newuser", "bad", remember = true)
        runCurrent()
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertEquals(SignInError.WRONG_CREDENTIALS, rig.state.signInError)
        assertFalse(rig.state.needsService)
    }

    @Test fun `sign-in without network fails at once`() = runTest {
        val rig = Rig(this, stored = null)
        rig.network.value = null
        rig.start()
        rig.manager.signIn("newuser", "secret-password", remember = true)
        runCurrent()
        assertEquals(SignInError.CONNECTION, rig.state.signInError)
        assertTrue(rig.gateway.attempts.isEmpty())
    }

    @Test fun `cancelling a guard prompt ends the sign-in without an error`() = runTest {
        val rig = Rig(this, stored = null)
        rig.gateway.guardCode = "ABC12"
        rig.start()
        rig.manager.signIn("newuser", "secret-password", remember = true)
        runCurrent()
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.manager.cancelSignIn()
        runCurrent()
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertNull(rig.state.signInError)
        assertNull(rig.state.guard)
        rig.manager.signIn("newuser", "secret-password", remember = true)
        runCurrent()
        assertEquals(ConnectionStatus.SIGNING_IN, rig.state.status)
    }

    @Test fun `rejected token signs out and removes all account data`() = runTest {
        val rig = Rig(this)
        rig.libraries.stored = LibraryCodec.Snapshot(76561190000000001L, 1L, listOf(Game(1, "A", 1)))
        rig.start()
        assertEquals(1, rig.manager.library.value.size)
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.send(SteamEvent.LogOnFailed(rig.gateway.attempt, LogOnFailure.SESSION_INVALID))
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertEquals(Notice.SESSION_EXPIRED, rig.state.notice)
        assertNull(rig.sessions.stored)
        assertNull(rig.libraries.stored)
        assertTrue(rig.manager.library.value.isEmpty())
    }

    @Test fun `expired token is noticed without contacting Steam`() = runTest {
        val rig = Rig(this, stored = StoredSession("gaben_test", token(expiresInSeconds = -60)))
        rig.start()
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertEquals(Notice.SESSION_EXPIRED, rig.state.notice)
        assertTrue(rig.gateway.attempts.isEmpty())
    }

    @Test fun `token close to its expiry is renewed and stored`() = runTest {
        val rig = Rig(this, stored = StoredSession("gaben_test", token(expiresInSeconds = 3600)))
        val renewed = token(expiresInSeconds = 200L * 24 * 3600)
        rig.gateway.renewedToken = renewed
        rig.start()
        rig.comeOnline()
        assertEquals(renewed, rig.sessions.stored!!.refreshToken)
    }

    @Test fun `sign-out clears everything`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(10)
        rig.manager.signOut()
        runCurrent()
        assertEquals(ConnectionStatus.SIGNED_OUT, rig.state.status)
        assertNull(rig.state.account)
        assertFalse(rig.state.idle.isRequested)
        assertNull(rig.sessions.stored)
        assertNull(rig.libraries.stored)
        assertNull(rig.settings.checkpoint)
        assertTrue(rig.gateway.logOffs > 0)
    }

    // Idling

    @Test fun `idles one game, then several, then stops`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        rig.pass(10_000)
        rig.idle(570, 10, 570)
        assertEquals("The timer keeps running", 10_000L, rig.state.idle.elapsedMillis(currentTime))
        rig.manager.stopIdle()
        runCurrent()
        assertEquals(listOf(listOf(570), listOf(570, 10), emptyList()), rig.gateway.played)
        assertEquals(IdlePhase.STOPPED, rig.state.idle.phase)
        assertFalse(rig.state.needsService)
    }

    @Test fun `never reports more games than Steam accepts`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(*(1..100).toList().toIntArray())
        assertEquals(32, rig.gateway.played.single().size)
    }

    @Test fun `empty selection does nothing`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle()
        rig.idle(0, -5)
        assertFalse(rig.state.idle.isRequested)
    }

    @Test fun `starting while offline connects and plays once Steam says the account is free`() = runTest {
        val rig = Rig(this)
        rig.start(visible = false)
        assertTrue(rig.gateway.attempts.isEmpty())
        rig.idle(570)
        assertEquals(IdlePhase.RECOVERING, rig.state.idle.phase)
        rig.logOn()
        rig.pass(8_000)
        assertTrue("A slow report is waited for", rig.gateway.played.isEmpty())
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = false))
        assertEquals(listOf(listOf(570)), rig.gateway.played)
        rig.pass(60_000)
        assertEquals("And played only once", 1, rig.gateway.played.size)
    }

    @Test fun `a start right after the logon waits for the report as well`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.logOn()
        rig.idle(570)
        assertTrue(rig.gateway.played.isEmpty())
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = true))
        assertEquals(IdlePhase.BLOCKED, rig.state.idle.phase)
        rig.pass(600_000)
        assertTrue("The game on the other device is never disturbed", rig.gateway.played.isEmpty())
    }

    @Test fun `plays after a while when Steam sends no report`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.logOn()
        rig.idle(570)
        rig.pass(15_000)
        assertEquals(listOf(listOf(570)), rig.gateway.played)
    }

    @Test fun `every new connection waits for its own report`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.Disconnected(rig.gateway.attempt))
        rig.pass(2_000)
        rig.logOn()
        rig.pass(8_000)
        assertEquals(1, rig.gateway.played.size)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = false))
        assertEquals(2, rig.gateway.played.size)
    }

    @Test fun `stops by itself when the limit is reached`() = runTest {
        val rig = Rig(this, settings = AppSettings(idleLimitMinutes = 60))
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.pass(59 * 60_000L)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        rig.pass(60_000L)
        assertEquals(IdlePhase.STOPPED, rig.state.idle.phase)
        assertEquals(Notice.IDLE_LIMIT_REACHED, rig.state.notice)
        assertEquals(emptyList<Int>(), rig.gateway.played.last())
    }

    // Dota 2 starts at 90 minutes and Counter-Strike at 600, see FakeGateway.

    @Test fun `a game stops at its target and the others go on`() = runTest {
        val rig = Rig(this, settings = AppSettings(targetHours = mapOf(570 to 2)))
        rig.start()
        rig.comeOnline()
        rig.idle(570, 10)
        rig.pass(29 * 60_000L)
        assertEquals(listOf(570, 10), rig.state.idle.appIds)
        rig.pass(60_000L)
        assertEquals(listOf(10), rig.gateway.played.last())
        assertEquals(listOf(10), rig.state.idle.appIds)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        assertEquals(listOf(10), rig.settings.checkpoint!!.appIds)
    }

    @Test fun `idling ends when the last target is reached`() = runTest {
        val rig = Rig(this, settings = AppSettings(targetHours = mapOf(570 to 2, 10 to 11)))
        rig.start()
        rig.comeOnline()
        rig.idle(570, 10)
        rig.pass(60 * 60_000L)
        assertEquals(IdlePhase.STOPPED, rig.state.idle.phase)
        assertEquals(Notice.TARGET_REACHED, rig.state.notice)
        assertEquals(emptyList<Int>(), rig.gateway.played.last())
    }

    @Test fun `a game already at its target is never started`() = runTest {
        val rig = Rig(this, settings = AppSettings(targetHours = mapOf(570 to 1)))
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        assertTrue(rig.gateway.played.isEmpty())
        assertEquals(Notice.TARGET_REACHED, rig.state.notice)
    }

    @Test fun `only time spent idling counts towards a target`() = runTest {
        val rig = Rig(this, settings = AppSettings(targetHours = mapOf(570 to 2)))
        rig.start()
        rig.comeOnline()
        rig.idle(10)
        rig.pass(20 * 60_000L)
        rig.idle(570)
        rig.pass(20 * 60_000L)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = true))
        rig.pass(3_600_000L)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = false))
        rig.pass(60_000L)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        rig.pass(9 * 60_000L)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        rig.pass(60_000L)
        assertEquals(Notice.TARGET_REACHED, rig.state.notice)
    }

    @Test fun `refreshing the games neither loses nor doubles idled time`() = runTest {
        val rig = Rig(this, settings = AppSettings(targetHours = mapOf(570 to 2)))
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.pass(10 * 60_000L)
        rig.manager.refreshLibrary() // Steam has not counted anything yet.
        rig.pass(10 * 60_000L)
        rig.gateway.games = listOf(Game(570, "Dota 2", 105)) // 15 of the 20 minutes.
        rig.manager.refreshLibrary()
        rig.pass(9 * 60_000L)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        rig.pass(60_000L)
        assertEquals(Notice.TARGET_REACHED, rig.state.notice)
    }

    @Test fun `a target set while idling applies at once`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570, 10)
        rig.pass(10 * 60_000L)
        rig.settings.settings.value = AppSettings(targetHours = mapOf(570 to 1))
        runCurrent()
        assertEquals(listOf(10), rig.gateway.played.last())
        rig.settings.settings.value = AppSettings()
        runCurrent()
        assertEquals(listOf(10), rig.state.idle.appIds)
    }

    @Test fun `appearing online follows the setting`() = runTest {
        val shown = Rig(this)
        shown.start()
        shown.comeOnline()
        assertEquals(listOf(true), shown.gateway.online)
        shown.settings.settings.value = AppSettings(showOnSteam = false)
        runCurrent()
        assertEquals("Hides at once", listOf(true, false), shown.gateway.online)

        val hidden = Rig(this, settings = AppSettings(showOnSteam = false))
        hidden.start()
        hidden.comeOnline()
        assertEquals("Says nothing, so Steam keeps the account offline", emptyList<Boolean>(), hidden.gateway.online)
    }

    @Test fun `changing the limit applies to the running session`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.pass(30 * 60_000L)
        rig.settings.settings.value = AppSettings(idleLimitMinutes = 45)
        runCurrent()
        rig.pass(15 * 60_000L)
        assertEquals(Notice.IDLE_LIMIT_REACHED, rig.state.notice)
    }

    @Test fun `playtime is refreshed after idling`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        assertEquals(1, rig.gateway.libraryCalls)
        rig.idle(570)
        rig.pass(60_000)
        rig.manager.stopIdle()
        rig.pass(10_000)
        assertEquals(2, rig.gateway.libraryCalls)
    }

    // Another device

    @Test fun `steps aside while the user plays elsewhere and resumes later`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.pass(5_000)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = true))
        assertEquals(IdlePhase.BLOCKED, rig.state.idle.phase)
        rig.pass(3_600_000)
        assertEquals("Nothing is sent while blocked", 1, rig.gateway.played.size)
        assertEquals("Blocked time does not count", 5_000L, rig.state.idle.elapsedMillis(currentTime))

        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = false))
        rig.pass(30_000)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = true))
        rig.pass(120_000)
        assertEquals("Switching games elsewhere does not trigger a resume", 1, rig.gateway.played.size)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = false))
        rig.pass(60_000)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
        assertEquals(2, rig.gateway.played.size)
    }

    @Test fun `logged off by a game elsewhere reconnects but does not play at once`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.LoggedOff(rig.gateway.attempt, LogOffReason.PLAYING_ELSEWHERE))
        rig.pass(2_000)
        assertEquals(2, rig.gateway.attempts.size)
        rig.comeOnline()
        assertEquals(IdlePhase.BLOCKED, rig.state.idle.phase)
        rig.send(SteamEvent.PlayingElsewhere(rig.gateway.attempt, blocked = true))
        rig.pass(600_000)
        assertEquals(1, rig.gateway.played.size)
    }

    @Test fun `a stale conflict does not block the next session`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.LoggedOff(rig.gateway.attempt, LogOffReason.PLAYING_ELSEWHERE))
        rig.manager.stopIdle()
        rig.pass(2_000)
        rig.comeOnline()
        rig.idle(570)
        assertEquals(IdlePhase.BLOCKED, rig.state.idle.phase)
        rig.pass(60_000)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
    }

    @Test fun `gives up when another client keeps replacing the session`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.LoggedOff(rig.gateway.attempt, LogOffReason.SESSION_REPLACED))
        rig.pass(2_000)
        rig.comeOnline()
        rig.send(SteamEvent.LoggedOff(rig.gateway.attempt, LogOffReason.SESSION_REPLACED))
        rig.pass(3_600_000)
        assertEquals(2, rig.gateway.attempts.size)
        assertEquals(Notice.SESSION_REPLACED, rig.state.notice)
        assertFalse(rig.state.idle.isRequested)
    }

    // Recovery

    @Test fun `lost connection backs off exponentially and resumes the same games`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570, 10)
        rig.pass(7_000)
        rig.send(SteamEvent.Disconnected(rig.gateway.attempt))
        assertEquals(IdlePhase.RECOVERING, rig.state.idle.phase)
        assertEquals(ConnectionStatus.RECONNECTING, rig.state.status)

        for (delay in listOf(2_000L, 4_000L, 8_000L)) {
            val before = rig.gateway.attempts.size
            rig.pass(delay - 1)
            assertEquals(before, rig.gateway.attempts.size)
            rig.pass(1)
            assertEquals(before + 1, rig.gateway.attempts.size)
            rig.send(SteamEvent.Disconnected(rig.gateway.attempt))
        }
        rig.pass(16_000)
        rig.comeOnline()
        assertEquals(listOf(570, 10), rig.gateway.played.last())
        assertEquals("Time offline does not count", 7_000L, rig.state.idle.elapsedMillis(currentTime))
    }

    @Test fun `a logon that Steam keeps refusing stops with the reason`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.idle(570)
        repeat(3) {
            rig.send(SteamEvent.Connected(rig.gateway.attempt))
            rig.send(SteamEvent.LogOnFailed(rig.gateway.attempt, LogOnFailure.UNEXPECTED, "InvalidParam"))
            assertEquals("InvalidParam", rig.state.problem)
            rig.pass(20_000)
        }
        assertEquals(Notice.LOGON_REFUSED, rig.state.notice)
        assertEquals(ConnectionStatus.OFFLINE, rig.state.status)
        assertFalse(rig.state.idle.isRequested)
        assertNotNull("The account stays signed in", rig.state.account)
        rig.pass(60 * 60_000L)
        assertEquals(3, rig.gateway.attempts.size)
    }

    @Test fun `the reason of a lost connection is shown until it works again`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.send(SteamEvent.Disconnected(rig.gateway.attempt, "SocketTimeoutException"))
        assertEquals("SocketTimeoutException", rig.state.problem)
        rig.pass(2_000)
        rig.comeOnline()
        assertNull(rig.state.problem)
    }

    @Test fun `attempt without an answer times out and is retried`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.pass(45_000)
        assertEquals(ConnectionStatus.RECONNECTING, rig.state.status)
        rig.pass(2_000)
        assertEquals(2, rig.gateway.attempts.size)
    }

    @Test fun `events from an abandoned connection are ignored`() = runTest {
        val rig = Rig(this)
        rig.start()
        val old = rig.gateway.attempt
        rig.send(SteamEvent.Disconnected(old))
        rig.pass(2_000)
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.Disconnected(old))
        assertEquals(ConnectionStatus.ONLINE, rig.state.status)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
    }

    @Test fun `waits without retrying while there is no network`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.network.value = null
        runCurrent()
        assertEquals(ConnectionStatus.WAITING_FOR_NETWORK, rig.state.status)
        rig.pass(3_600_000)
        assertEquals(1, rig.gateway.attempts.size)
        rig.network.value = 2L
        runCurrent()
        assertEquals(2, rig.gateway.attempts.size)
        rig.comeOnline()
        rig.pass(3_000)
        assertEquals(IdlePhase.RUNNING, rig.state.idle.phase)
    }

    @Test fun `switching from Wi-Fi to mobile data reconnects at once`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.network.value = 2L
        runCurrent()
        assertEquals(2, rig.gateway.attempts.size)
        assertEquals(IdlePhase.RECOVERING, rig.state.idle.phase)
    }

    @Test fun `rate limit is respected even when the network changes`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.send(SteamEvent.Connected(rig.gateway.attempt))
        rig.send(SteamEvent.LogOnFailed(rig.gateway.attempt, LogOnFailure.RATE_LIMITED))
        assertEquals(ConnectionStatus.COOLING_DOWN, rig.state.status)
        rig.network.value = 2L
        rig.manager.reconnectNow()
        rig.pass(24 * 60_000L)
        assertEquals(1, rig.gateway.attempts.size)
        rig.pass(60_000L)
        assertEquals(2, rig.gateway.attempts.size)
    }

    @Test fun `without automatic reconnection a lost connection ends the session`() = runTest {
        val rig = Rig(this, settings = AppSettings(autoReconnect = false))
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        rig.send(SteamEvent.Disconnected(rig.gateway.attempt))
        assertEquals(ConnectionStatus.OFFLINE, rig.state.status)
        assertEquals(Notice.CONNECTION_LOST, rig.state.notice)
        rig.pass(3_600_000)
        assertEquals(1, rig.gateway.attempts.size)
        rig.manager.reconnectNow()
        runCurrent()
        assertEquals(2, rig.gateway.attempts.size)
    }

    // Lifecycle

    @Test fun `resumes after the process was killed`() = runTest {
        val rig = Rig(this, checkpoint = IdleCheckpoint(listOf(570), 90_000))
        rig.start(visible = false)
        var resumed: Boolean? = null
        rig.manager.resumeInterruptedIdle { resumed = it }
        runCurrent()
        assertEquals(true, resumed)
        rig.comeOnline()
        assertEquals(listOf(listOf(570)), rig.gateway.played)
        assertEquals(90_000L, rig.state.idle.elapsedMillis(currentTime))
    }

    @Test fun `does not resume when the user turned it off`() = runTest {
        val rig = Rig(this, settings = AppSettings(restoreIdle = false), checkpoint = IdleCheckpoint(listOf(570), 0))
        rig.start(visible = false)
        var resumed: Boolean? = null
        rig.manager.resumeInterruptedIdle { resumed = it }
        runCurrent()
        assertEquals(false, resumed)
        assertNull(rig.settings.checkpoint)
    }

    @Test fun `stopping leaves nothing to resume`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.idle(570)
        assertNotNull(rig.settings.checkpoint)
        rig.pass(6 * 60_000L)
        assertEquals(300_000L, rig.settings.checkpoint!!.elapsedMillis)
        rig.manager.stopIdle()
        runCurrent()
        assertNull(rig.settings.checkpoint)
    }

    @Test fun `disconnects in the background only when nothing is idling`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.manager.setUiVisible(false)
        rig.pass(60_000)
        assertEquals(ConnectionStatus.OFFLINE, rig.state.status)

        rig.manager.setUiVisible(true)
        runCurrent()
        rig.comeOnline()
        rig.idle(570)
        rig.manager.setUiVisible(false)
        rig.pass(8 * 3_600_000L)
        assertEquals(ConnectionStatus.ONLINE, rig.state.status)
        assertEquals(8 * 3_600_000L, rig.state.idle.elapsedMillis(currentTime))
    }

    @Test fun `failed library request keeps the cached games`() = runTest {
        val rig = Rig(this)
        rig.libraries.stored = LibraryCodec.Snapshot(76561190000000001L, 1L, listOf(Game(1, "Cached", 5)))
        rig.gateway.libraryFailure = IllegalStateException("no")
        rig.start()
        rig.comeOnline()
        assertEquals("Cached", rig.manager.library.value.single().title)
        assertEquals(Notice.LIBRARY_FAILED, rig.state.notice)
        assertFalse(rig.state.libraryLoading)
    }

    @Test fun `missing license data keeps what was known`() = runTest {
        val rig = Rig(this)
        rig.libraries.stored = LibraryCodec.Snapshot(
            76561190000000001L, 1L, listOf(Game(570, "Dota 2", 5, addedAt = 77, free = true)),
        )
        rig.start()
        rig.comeOnline()
        val dota = rig.manager.library.value.single { it.appId == 570 }
        assertEquals(90, dota.playtimeMinutes)
        assertEquals(77L, dota.addedAt)
        assertEquals(true, dota.free)
    }

    @Test fun `fresh cache avoids a request`() = runTest {
        val rig = Rig(this)
        rig.libraries.stored =
            LibraryCodec.Snapshot(76561190000000001L, FakeClock.WALL_START, listOf(Game(1, "Cached", 5)))
        rig.start()
        rig.comeOnline()
        assertEquals(0, rig.gateway.libraryCalls)
    }

    @Test fun `log contains no account data`() = runTest {
        val rig = Rig(this)
        rig.start()
        rig.comeOnline()
        rig.log.add("test", "gaben_test refresh-token 76561190000000001")
        val text = rig.log.export()
        assertFalse(text.contains("gaben_test"))
        assertFalse(text.contains("refresh-token"))
        assertFalse(text.contains("76561190000000001"))
    }

    private fun token(expiresInSeconds: Long): String {
        val expiry = FakeClock.WALL_START / 1000 + expiresInSeconds
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"exp\":$expiry}".toByteArray())
        return "head.$payload.signature"
    }
}

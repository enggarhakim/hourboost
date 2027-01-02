package id.nggr.hourboost

import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.steam.JavaSteamGateway
import id.nggr.hourboost.steam.connection.ReconnectPolicy
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.Notice
import id.nggr.hourboost.steam.session.SteamSessionManager
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.steam.session.StoredSession
import id.nggr.hourboost.util.Clock
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Redactor
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EResult
import java.security.Security
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Test
import org.spongycastle.jce.provider.BouncyCastleProvider

/** The whole way from the password to a running idle session, over a real socket. */
class SteamEndToEndTest {

    private class Phone(steam: FakeSteam, stored: StoredSession? = null) : AutoCloseable {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
        private val clock = object : Clock {
            override fun monotonicMillis() = System.nanoTime() / 1_000_000
            override fun wallMillis() = System.currentTimeMillis()
        }
        private val log = DiagnosticLog(Redactor(), clock)
        val manager = SteamSessionManager(
            JavaSteamGateway(steam.client, log), FakeSessions(stored), FakeLibraries(), FakeSettings(AppSettings()),
            MutableStateFlow<Long?>(1L), clock, log, Redactor(), scope, ReconnectPolicy(initialDelayMillis = 200),
        ).apply {
            start()
            setUiVisible(true)
        }

        fun await(what: String, millis: Long = 8_000, condition: (SteamState) -> Boolean): SteamState = runBlocking {
            try {
                withTimeout(millis) { manager.state.first(condition) }
            } catch (e: TimeoutCancellationException) {
                throw AssertionError("$what never happened. State: ${manager.state.value}\n${log.export()}")
            }
        }

        override fun close() = scope.cancel()
    }

    init {
        Security.addProvider(BouncyCastleProvider())
    }

    @Test fun `password sign-in loads the games and idles`() {
        FakeSteam().use { steam ->
            Phone(steam).use { phone ->
                phone.await("Start") { it.status == ConnectionStatus.SIGNED_OUT }
                phone.manager.signIn("tester", "secret", remember = true)
                phone.await("Logon") { it.status == ConnectionStatus.ONLINE }
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                assertEquals(listOf(10, 570), phone.manager.library.value.map { it.appId })
                phone.manager.startIdle(listOf(10, 570))
                phone.await("Idling") { it.idle.phase == IdlePhase.RUNNING }
                Thread.sleep(500)
                assertEquals(listOf(10L, 570L), steam.played.last())
                assertEquals("Friends see the account online", listOf(1), steam.personaStates.toList())
                assertEquals("One connection is enough", 1, steam.connections.size)
            }
        }
    }

    @Test fun `sign-in with a QR code follows the changing address and needs no name`() {
        FakeSteam().use { steam ->
            steam.pollsUntilApproved = 2
            Phone(steam).use { phone ->
                phone.await("Start") { it.status == ConnectionStatus.SIGNED_OUT }
                phone.manager.signInWithQr(remember = true)
                phone.await("First code") { it.qrUrl == "https://s.team/q/1/first" }
                phone.await("New code") { it.qrUrl == "https://s.team/q/1/second" }
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                assertEquals("refresh", steam.logons.single().accessToken)
                assertEquals("tester", steam.logons.single().accountName)
            }
        }
    }

    /**
     * Version 1.0.0 lost the connection to this message, because the shrunk app could not create
     * JavaSteam's entries for friends. No code of the app needs them, so nothing may read it.
     */
    @Test fun `an account with friends stays connected and does not ask for their details`() {
        FakeSteam().use { steam ->
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                Thread.sleep(1_000)
                assertEquals(ConnectionStatus.ONLINE, phone.manager.state.value.status)
                assertEquals(1, steam.connections.size)
                assertEquals(false, EMsg.ClientRequestFriendData in steam.received)
            }
        }
    }

    /** JavaSteam 1.8.0 drops these reports, so up to version 2.2.0 HourBoost never saw them. */
    @Test fun `a game on another device is noticed and never interrupted`() {
        FakeSteam().use { steam ->
            steam.playingElsewhere = true
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                phone.manager.startIdle(listOf(570))
                phone.await("Pause") { it.idle.phase == IdlePhase.BLOCKED }
                Thread.sleep(500)
                assertEquals(emptyList<List<Long>>(), steam.played.toList())
            }
        }
    }

    @Test fun `a game that starts on another device pauses idling`() {
        FakeSteam().use { steam ->
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                phone.manager.startIdle(listOf(570))
                phone.await("Idling") { it.idle.phase == IdlePhase.RUNNING }
                steam.reportPlaying(elsewhere = true)
                phone.await("Pause") { it.idle.phase == IdlePhase.BLOCKED }
            }
        }
    }

    @Test fun `a message that cannot be read does not end the connection`() {
        FakeSteam().use { steam ->
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                steam.connections.last().send("not a Steam message".encodeUtf8())
                Thread.sleep(1_000)
                assertEquals(ConnectionStatus.ONLINE, phone.manager.state.value.status)
                assertEquals(1, steam.connections.size)
            }
        }
    }

    @Test fun `the reason of a refused logon reaches the screen`() {
        FakeSteam().use { steam ->
            steam.logonResult = EResult.InvalidProtocolVer
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                val state = phone.await("Notice") { it.notice == Notice.LOGON_REFUSED }
                assertEquals("InvalidProtocolVer", state.problem)
                assertEquals(3, steam.logons.size)
            }
        }
    }

    @Test fun `the title of a game outside the library is found`() {
        FakeSteam().use { steam ->
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                assertEquals(mapOf(730 to "Game 730"), runBlocking { phone.manager.titlesOf(listOf(730)) })
            }
        }
    }

    @Test fun `a lost answer is asked for again`() {
        FakeSteam().use { steam ->
            steam.lostOnce += "Player.GetOwnedGames#1"
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library", millis = 25_000) { it.libraryUpdatedAt > 0 }
                assertEquals(null, phone.manager.state.value.notice)
                assertEquals("The connection was fine", 1, steam.connections.size)
            }
        }
    }

    @Test fun `stored session logs on again`() {
        FakeSteam().use { steam ->
            Phone(steam, StoredSession("tester", "refresh")).use { phone ->
                phone.await("Library") { it.libraryUpdatedAt > 0 }
                assertEquals("refresh", steam.logons.single().accessToken)
                assertEquals("Free games are asked for", true, steam.freeGamesAsked)
            }
        }
    }
}

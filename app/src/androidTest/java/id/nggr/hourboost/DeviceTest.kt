package id.nggr.hourboost

import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.local.LibraryFile
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.Language
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.security.EncryptedSessionStorage
import id.nggr.hourboost.security.KeystoreCipher
import id.nggr.hourboost.service.IdleService
import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.connection.OkHttpSteamConnection
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.idle.IdleState
import id.nggr.hourboost.steam.library.PackageRequest
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.steam.session.StoredSession
import id.nggr.hourboost.ui.components.ChoiceDialog
import id.nggr.hourboost.ui.components.sortText
import id.nggr.hourboost.ui.home.HomeScreen
import id.nggr.hourboost.ui.home.HomeViewModel
import id.nggr.hourboost.ui.login.LoginScreen
import id.nggr.hourboost.ui.settings.AboutScreen
import id.nggr.hourboost.ui.settings.LicensesScreen
import id.nggr.hourboost.ui.settings.SettingsScreen
import id.nggr.hourboost.ui.settings.UpdateDialog
import id.nggr.hourboost.ui.theme.HourBoostTheme
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.update.Release
import id.nggr.hourboost.update.UpdateState
import id.nggr.hourboost.util.SystemClocks
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.networking.steam3.IConnectionFactory
import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientLicenseList
import `in`.dragonbra.javasteam.steam.handlers.steamapps.License
import `in`.dragonbra.javasteam.steam.handlers.steamuser.SteamUser
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.configuration.SteamConfiguration
import `in`.dragonbra.javasteam.util.crypto.CryptoHelper
import java.io.File
import java.security.KeyPairGenerator
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Checks what only a real Android runtime can show. No account is needed. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val graph = (context.applicationContext as HourBoostApp).graph

    @Test fun sessionIsEncryptedAndSurvivesReading() {
        val file = File(context.cacheDir, "session-test.bin")
        val storage = EncryptedSessionStorage(file, KeystoreCipher("hourboost.test"), graph.log)
        val session = StoredSession("some_account", "very-secret-token", 76561190000000001L, "Name", "guard")
        storage.save(session)
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains("very-secret-token"))
        assertEquals(session, storage.load())

        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertNull("Changed data is rejected", storage.load())
        assertFalse("And removed", file.exists())
    }

    /**
     * Version 1.0.0 failed here: shrinking had removed what JavaSteam creates by reflection when
     * the friends list arrives, so that every account with a friend was disconnected.
     */
    @Test fun friendsListCanBeRead() {
        for (type in listOf("User", "Clan")) {
            val name = "in.dragonbra.javasteam.steam.handlers.steamfriends.cache.$type"
            Class.forName(name).getDeclaredConstructor().newInstance()
        }
    }

    @Test fun passwordEncryptionIsAvailable() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        assertEquals("SC", CryptoHelper.SEC_PROV)
        val cipher = Cipher.getInstance("RSA/None/PKCS1Padding", CryptoHelper.SEC_PROV)
        cipher.init(Cipher.ENCRYPT_MODE, keys.public)
        val encrypted = cipher.doFinal("password".toByteArray())
        val reader = Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.DECRYPT_MODE, keys.private) }
        assertEquals("password", reader.doFinal(encrypted).decodeToString())
        for (algorithm in listOf("AES/CBC/PKCS7Padding", "AES/ECB/NoPadding")) {
            Cipher.getInstance(algorithm, CryptoHelper.SEC_PROV)
        }
        MessageDigest.getInstance("SHA-1", CryptoHelper.SEC_PROV)
        Mac.getInstance("HmacSHA1", CryptoHelper.SEC_PROV)
    }

    /** The service needs the right type and permissions, and must leave when nothing needs it. */
    @Test fun serviceEntersTheForegroundAndLeaves() {
        val activity = openApp()
        graph.log.clear()
        IdleService.start(context, graph.log)
        Thread.sleep(4_000)
        assertFalse(graph.log.export(), graph.log.export().contains("refused"))
        assertFalse(shell("dumpsys activity services id.nggr.hourboost").contains("isForeground=true"))
        activity.finish()
    }

    /** Opens every screen with sample data. The pictures are collected by the CI workflow. */
    @Test fun screensOpen() {
        shell("settings put global hide_error_dialogs 1") // The slow emulator interrupts itself.
        shell("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS")
        val activity = openApp()
        capture("01-first-start")
        val signedOut = SteamState(status = ConnectionStatus.SIGNED_OUT)
        activity.show("02-login") { Login(signedOut) }
        activity.show("03-guard") {
            Login(
                signedOut.copy(
                    status = ConnectionStatus.SIGNING_IN,
                    guard = GuardChallenge(GuardChallenge.CodeType.AUTHENTICATOR, canApproveInApp = true),
                ),
            )
        }

        activity.show("03-qr") {
            Login(signedOut.copy(status = ConnectionStatus.SIGNING_IN, qrUrl = "https://s.team/q/1/1234567890123456789"))
        }

        // A second graph with sample files. It is never shown to the user, so it does not connect.
        EncryptedSessionStorage(File(context.noBackupFilesDir, "session.bin"), KeystoreCipher(), graph.log)
            .save(StoredSession("sample_account", "sample-token", 1L, "Sample player"))
        val games = List(2_000) { Game(
                appId = it + 1,
                title = "Sample game ${it + 1}",
                playtimeMinutes = 60_000 / (it + 1) + 1,
                lastPlayedAt = 1_798_000_000L - it * 90_000L,
                addedAt = 1_798_000_000L - it * 200_000L,
                free = it % 3 == 0,
            ) }
        LibraryFile(File(context.noBackupFilesDir, "library.txt"), graph.log)
            .save(LibraryCodec.Snapshot(1L, SystemClocks.wallMillis(), games))
        val sample = AppGraph(context.applicationContext as HourBoostApp)
        sample.start()
        val loaded = runBlocking {
            withTimeout(10_000) { sample.session.state.first { it.status == ConnectionStatus.OFFLINE } }
        }
        assertEquals("Sample player", loaded.account?.displayName)
        assertEquals(2_000, sample.session.library.value.size)

        val model = HomeViewModel(sample)
        Thread.sleep(500)
        listOf(1, 2, 3).forEach(model::toggle)
        runBlocking { sample.settings.setTarget(2, 600) }
        activity.show("04-home") { Home(loaded, model) }
        val idling = loaded.copy(
            status = ConnectionStatus.ONLINE,
            idle = IdleState(
                IdlePhase.RUNNING,
                listOf(1, 2),
                accumulatedMillis = 5_025_000,
                runningSince = SystemClocks.monotonicMillis(),
            ),
        )
        activity.show("05-idling") { Home(idling, model) }
        activity.show("06-settings") {
            val settings by sample.settings.settings.collectAsStateWithLifecycle()
            SettingsScreen(idling, settings, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { "" }, {}, {})
        }
        activity.show("07-about") { AboutScreen({}, {}, {}) }
        activity.show("07-licenses") { LicensesScreen {} }
        val release = Release("9.0.0", "News", Release.PROJECT, Release.Apk("a", "b", 1L, null))
        activity.show("07-update") { UpdateDialog(UpdateState.Available(release), {}, {}, {}, {}, {}) }
        model.setSortOrder(SortOrder.RECENTLY_ADDED)
        activity.show("08-light-recently-added", ThemeMode.LIGHT) { Home(idling, model) }
        model.setSortOrder(SortOrder.FREE)
        activity.show("09-oled-free", ThemeMode.OLED, Accent.GREEN) { Home(idling, model) }
        activity.show("10-sort", ThemeMode.DARK, Accent.AMBER) {
            Home(idling, model)
            ChoiceDialog("sort by", SortOrder.entries, SortOrder.FREE, { stringResource(sortText(it)) }, "cancel", {}, {})
        }
        model.setSortOrder(SortOrder.PLAYTIME)
        sample.session.signOut()
        Thread.sleep(500)
        activity.finish()

        // The real app, to see the system bars follow the theme.
        runBlocking {
            graph.settings.acceptDisclosure()
            graph.settings.setThemeMode(ThemeMode.LIGHT)
        }
        val light = openApp()
        capture("11-light-app")
        light.finish()
        runBlocking { graph.settings.setLanguage(Language.INDONESIAN) }
        val indonesian = openApp()
        assertEquals("pengaturan", indonesian.getString(R.string.settings))
        capture("12-indonesian-app")
        indonesian.finish()
        runBlocking { graph.settings.setLanguage(Language.ENGLISH) }
    }

    @Composable
    private fun Login(state: SteamState) = LoginScreen(state, AppSettings(), { _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {})

    @Composable
    private fun Home(state: SteamState, model: HomeViewModel) = HomeScreen(state, model, {}, {}, {}, {}, {})

    private fun openApp(): MainActivity {
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Thread.sleep(2_000)
        assertFalse(activity.isFinishing)
        return activity as MainActivity
    }

    private fun MainActivity.show(
        name: String,
        mode: ThemeMode = ThemeMode.DARK,
        accent: Accent = Accent.BLUE,
        content: @Composable () -> Unit,
    ) {
        runOnUiThread {
            setContent {
                HourBoostTheme(mode, accent) {
                    Surface(Modifier.fillMaxSize(), color = Palette.Background, content = content)
                }
            }
        }
        Thread.sleep(1_500)
        capture(name)
    }

    private fun capture(name: String) {
        shell("screencap -p /data/local/tmp/hourboost-$name.png")
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes().decodeToString() }

    /** Uses Steam's public anonymous logon to exercise the transport and the protobuf messages. */
    @Test fun steamAnswersAnAnonymousLogon() = runBlocking {
        val http = OkHttpClient()
        val client = SteamClient(
            SteamConfiguration.create { builder ->
                builder.withProtocolTypes(ProtocolTypes.WEB_SOCKET)
                builder.withHttpClient(http)
                builder.withConnectionFactory(IConnectionFactory { _, _ -> OkHttpSteamConnection(http, {}, {}) })
            },
        )
        var result: EResult? = null
        withTimeout(90_000) {
            client.connect()
            while (result == null) {
                when (val message = client.waitForCallbackAsync()) {
                    is ConnectedCallback -> client.getHandler(SteamUser::class.java)!!.logOnAnonymous()
                    is LoggedOnCallback -> result = message.result
                    is DisconnectedCallback -> client.connect()
                }
            }
        }
        // The package that every anonymous logon receives. It is free and contains server tools.
        val license = License(
            CMsgClientLicenseList.License.newBuilder().setPackageId(17906).setTimeCreated(1_700_000_000).build(),
        )
        val owned = withTimeout(30_000) { PackageRequest().run(client, listOf(license)) }.single()
        client.disconnect()
        assertEquals(EResult.OK, result)
        assertEquals(1_700_000_000L, owned.addedAt)
        assertTrue("${owned.appIds}", owned.appIds.isNotEmpty())
        assertTrue(client.servers.getAllEndPoints().isNotEmpty())
    }
}

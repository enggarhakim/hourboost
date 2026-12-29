package id.nggr.hourboost

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.nggr.hourboost.security.EncryptedSessionStorage
import id.nggr.hourboost.security.KeystoreCipher
import id.nggr.hourboost.steam.connection.OkHttpSteamConnection
import id.nggr.hourboost.steam.session.StoredSession
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.networking.steam3.IConnectionFactory
import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import `in`.dragonbra.javasteam.steam.handlers.steamuser.SteamUser
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.configuration.SteamConfiguration
import java.io.File
import java.security.KeyPairGenerator
import javax.crypto.Cipher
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

    @Test fun passwordEncryptionIsAvailable() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val cipher = Cipher.getInstance("RSA/None/PKCS1Padding", "BC")
        cipher.init(Cipher.ENCRYPT_MODE, keys.public)
        assertEquals(256, cipher.doFinal("password".toByteArray()).size)
    }

    @Test fun appOpens() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        instrumentation.waitForIdleSync()
        assertFalse(activity.isFinishing)
        activity.finish()
    }

    /** Uses Steam's public anonymous logon to exercise the transport and the protobuf messages. */
    @Test fun steamAnswersAnAnonymousLogon() = runBlocking {
        val http = OkHttpClient()
        val client = SteamClient(
            SteamConfiguration.create { builder ->
                builder.withProtocolTypes(ProtocolTypes.WEB_SOCKET)
                builder.withHttpClient(http)
                builder.withConnectionFactory(IConnectionFactory { _, _ -> OkHttpSteamConnection(http) {} })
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
        client.disconnect()
        assertEquals(EResult.OK, result)
        assertTrue(client.servers.getAllEndPoints().isNotEmpty())
    }
}

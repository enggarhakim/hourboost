package id.nggr.hourboost.steam.connection

import `in`.dragonbra.javasteam.networking.steam3.Connection
import `in`.dragonbra.javasteam.networking.steam3.NetMsgEventArgs
import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * A single-use WebSocket connection to a Steam connection manager.
 *
 * JavaSteam 1.8.0 brings two transports of its own. Its TCP transport wakes the processor ten
 * times a second to look for data, and its Ktor transport can report one disconnect twice. This
 * one only runs when data arrives and reports the end of the connection exactly once.
 */
class OkHttpSteamConnection(
    private val httpClient: OkHttpClient,
    private val onTraffic: () -> Unit,
    private val onProblem: (String) -> Unit,
) : Connection() {

    private val finished = AtomicBoolean(false)

    @Volatile private var socket: WebSocket? = null

    @Volatile private var endPoint: InetSocketAddress? = null

    override fun connect(endPoint: InetSocketAddress, timeout: Int) {
        this.endPoint = endPoint
        val client = httpClient.newBuilder()
            .connectTimeout(timeout.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(HANDSHAKE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // Silence is normal before the logon. Afterwards the gateway watches the heartbeat.
            .readTimeout(0, TimeUnit.MILLISECONDS)
            // Steam does not answer WebSocket pings, so OkHttp would close a healthy socket.
            .pingInterval(0, TimeUnit.MILLISECONDS)
            .build()
        val url = HttpUrl.Builder()
            .scheme("https")
            .host(endPoint.hostString)
            .port(endPoint.port)
            .addPathSegment("cmsocket")
            .addPathSegment("")
            .build()
        socket = client.newWebSocket(Request.Builder().url(url).build(), Listener())
    }

    override fun disconnect(userInitiated: Boolean) = finish(userInitiated)

    override fun send(data: ByteArray) {
        val sent = socket?.send(data.toByteString()) ?: false
        if (!sent && socket != null) {
            onProblem("Message could not be sent")
            finish(userInitiated = false)
        }
    }

    private fun finish(userInitiated: Boolean) {
        if (!finished.compareAndSet(false, true)) return
        // Messages that are already queued, such as the logoff, are still sent before the close.
        socket?.let { if (!it.close(NORMAL_CLOSURE, null)) it.cancel() }
        onDisconnected(userInitiated)
    }

    override fun getLocalIP(): InetAddress = InetAddress.getByAddress(ByteArray(4))

    override fun getCurrentEndPoint(): InetSocketAddress? = endPoint

    override fun getProtocolTypes(): ProtocolTypes = ProtocolTypes.WEB_SOCKET

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            // OkHttp may call this before newWebSocket has returned.
            socket = webSocket
            if (finished.get()) webSocket.cancel() else onConnected()
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (finished.get() || bytes.size == 0) return
            onTraffic()
            // One message that cannot be read must not cost the whole connection.
            try {
                onNetMsgReceived(NetMsgEventArgs(bytes.toByteArray(), endPoint))
            } catch (e: Exception) {
                onProblem("Message skipped, ${e.javaClass.simpleName}")
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = closed(code)

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = closed(code)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!finished.get()) {
                onProblem(t.javaClass.simpleName + response?.let { " (HTTP ${it.code})" }.orEmpty())
            }
            finish(userInitiated = false)
        }

        private fun closed(code: Int) {
            if (!finished.get()) onProblem("Closed by Steam ($code)")
            finish(userInitiated = false)
        }
    }

    private companion object {
        const val NORMAL_CLOSURE = 1000
        const val HANDSHAKE_TIMEOUT_SECONDS = 20L
    }
}

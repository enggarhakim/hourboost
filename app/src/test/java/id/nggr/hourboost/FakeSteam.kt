package id.nggr.hourboost

import com.google.protobuf.ByteString
import com.google.protobuf.Descriptors.FieldDescriptor.JavaType
import com.google.protobuf.GeneratedMessage
import com.google.protobuf.Message
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.base.PacketClientMsgProtobuf
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_AllowedConfirmation
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaCredentials_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_BeginAuthSessionViaQR_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_GetPasswordRSAPublicKey_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.CAuthentication_PollAuthSessionStatus_Response
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesAuthSteamclient.EAuthSessionGuardType
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesBase.CMsgMulti
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientGamesPlayed
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientLicenseList
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverFriends.CMsgClientChangeStatus
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverFriends.CMsgClientFriendsList
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver2.CMsgClientPlayingSessionState
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverAppinfo.CMsgClientPICSProductInfoRequest
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverAppinfo.CMsgClientPICSProductInfoResponse
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLogin.CMsgClientAccountInfo
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLogin.CMsgClientHeartBeat
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLogin.CMsgClientLogon
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLogin.CMsgClientLogonResponse
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient.CPlayer_GetOwnedGames_Request
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient.CPlayer_GetOwnedGames_Response
import `in`.dragonbra.javasteam.steam.CMClient
import java.io.ByteArrayOutputStream
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.ByteString.Companion.toByteString
import java.net.InetAddress

/**
 * A Steam connection manager on this computer. It speaks the real protocol over a real encrypted
 * WebSocket, so that sign-in, logon, game list and idling run through the same code as on a phone.
 */
class FakeSteam : AutoCloseable {
    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName(HOST).build()
    private val server = MockWebServer()
    private val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    val connections = CopyOnWriteArrayList<WebSocket>()
    val received = CopyOnWriteArrayList<EMsg>()
    val logons = CopyOnWriteArrayList<CMsgClientLogon>()
    val played = CopyOnWriteArrayList<List<Long>>()
    @Volatile var logonResult = EResult.OK
    @Volatile var heartbeatSeconds = 9
    @Volatile var freeGamesAsked = false

    /** Whether another device is playing on the account. */
    @Volatile var playingElsewhere = false

    /** How often the app has to ask before the sign-in is approved. */
    @Volatile var pollsUntilApproved = 0

    /** Calls that get no answer the first time. */
    val lostOnce = CopyOnWriteArrayList<String>()
    private val network = Executors.newSingleThreadScheduledExecutor()
    val personaStates = CopyOnWriteArrayList<Int>()

    /** One friend and one group, which nearly every real account has. */
    @Volatile var friends = listOf(STEAM_ID + 1, 103582791429521412L)
    /** Everything a real account receives right after the logon, with every field filled in. */
    @Volatile var extraMessages: List<Pair<EMsg, String>> = AFTER_LOGON

    val port get() = server.port
    val client: OkHttpClient

    init {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse.Builder().webSocketUpgrade(Session()).build()
        }
        server.start()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        client = OkHttpClient.Builder()
            .sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(object : Dns { override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress()) })
            .addInterceptor { chain ->
                if (chain.request().url.host != "api.steampowered.com") {
                    chain.proceed(chain.request())
                } else {
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                        .body(directory().toResponseBody()).build()
                }
            }
            .build()
    }

    private fun directory() = "\"response\"\n{\n\"serverlist\"\n{\n\"0\"\n{\n\"endpoint\"\t\"$HOST:${server.port}\"\n" +
        "\"type\"\t\"websockets\"\n}\n}\n\"success\"\t\"1\"\n}\n"

    override fun close() {
        network.shutdownNow()
        server.close()
    }

    private inner class Session : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { connections += webSocket }

        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
            val packet = CMClient.getPacketMsg(bytes.toByteArray()) as PacketClientMsgProtobuf
            received += packet.msgType
            when (packet.msgType) {
                EMsg.ClientLogon -> onLogon(webSocket, packet)
                EMsg.ClientHeartBeat ->
                    webSocket.reply(message(EMsg.ClientHeartBeat, CMsgClientHeartBeat.newBuilder()))
                EMsg.ClientGamesPlayedWithDataBlob ->
                    played += read(packet, CMsgClientGamesPlayed::class.java).gamesPlayedList.map { it.gameId }
                EMsg.ClientChangeStatus ->
                    personaStates += read(packet, CMsgClientChangeStatus::class.java).personaState
                EMsg.ServiceMethodCallFromClient, EMsg.ServiceMethodCallFromClientNonAuthed -> onCall(webSocket, packet)
                EMsg.ClientPICSProductInfoRequest -> {
                    val answer = message(
                        EMsg.ClientPICSProductInfoResponse,
                        CMsgClientPICSProductInfoResponse.newBuilder().setMetaDataOnly(false).setResponsePending(false).apply {
                            for (app in read(packet, CMsgClientPICSProductInfoRequest::class.java).appsList) {
                                val info = "\"appinfo\"\n{\n\"common\"\n{\n\"name\"\t\"Game ${app.appid}\"\n}\n}\n\u0000"
                                addAppsBuilder().setAppid(app.appid).setBuffer(ByteString.copyFromUtf8(info))
                            }
                        },
                    )
                    answer.header.proto.jobidTarget = header(packet).jobidSource
                    webSocket.reply(answer)
                }
                else -> Unit
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
    }

    private fun onLogon(socket: WebSocket, packet: PacketClientMsgProtobuf) {
        logons += read(packet, CMsgClientLogon::class.java)
        val answer = message(
            EMsg.ClientLogOnResponse,
            CMsgClientLogonResponse.newBuilder().apply {
                eresult = logonResult.code()
                eresultExtended = logonResult.code()
                legacyOutOfGameHeartbeatSeconds = this@FakeSteam.heartbeatSeconds
                heartbeatSeconds = this@FakeSteam.heartbeatSeconds
                clientSuppliedSteamid = STEAM_ID
                publicIpBuilder.v4 = 0x01020304
                cellId = 1
                userCountry = "ID"
                ipCountryCode = "ID"
            },
        )
        answer.header.proto.steamid = STEAM_ID
        answer.header.proto.clientSessionid = 7
        socket.reply(answer)
        if (logonResult != EResult.OK) return
        // Steam packs the first messages into one compressed bundle.
        val bundle = ByteArrayOutputStream()
        fun add(bytes: ByteArray) {
            for (shift in 0..24 step 8) bundle.write(bytes.size shr shift)
            bundle.write(bytes)
        }
        for ((type, name) in extraMessages) add(filled(type, name).serialize())
        // JavaSteam only creates its cache entries for accounts other than the signed-in one.
        add(message(EMsg.ClientFriendsList, CMsgClientFriendsList.newBuilder().apply {
            for (id in friends) addFriendsBuilder().setUlfriendid(id).setEfriendrelationship(3)
        }).serialize())
        add(message(EMsg.ClientAccountInfo, CMsgClientAccountInfo.newBuilder().setPersonaName("Player")).serialize())
        add(message(EMsg.ClientLicenseList, CMsgClientLicenseList.newBuilder().setEresult(1).apply {
            addLicensesBuilder().setPackageId(17).setTimeCreated(1_700_000_000)
        }).serialize())
        add(message(EMsg.ClientPlayingSessionState, CMsgClientPlayingSessionState.newBuilder().setPlayingBlocked(playingElsewhere)).serialize())
        val raw = bundle.toByteArray()
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(raw) } }.toByteArray()
        socket.reply(
            message(EMsg.Multi, CMsgMulti.newBuilder().setSizeUnzipped(raw.size).setMessageBody(ByteString.copyFrom(packed))),
        )
    }

    fun reportPlaying(elsewhere: Boolean) = connections.last().reply(
        message(EMsg.ClientPlayingSessionState, CMsgClientPlayingSessionState.newBuilder().setPlayingBlocked(elsewhere)),
    )

    private fun onCall(socket: WebSocket, packet: PacketClientMsgProtobuf) {
        val name = header(packet).targetJobName
        if (lostOnce.remove(name)) return
        val body: GeneratedMessage.Builder<*> = when (name) {
            "Authentication.GetPasswordRSAPublicKey#1" -> CAuthentication_GetPasswordRSAPublicKey_Response.newBuilder()
                .setPublickeyMod((rsa.public as RSAPublicKey).modulus.toString(16))
                .setPublickeyExp((rsa.public as RSAPublicKey).publicExponent.toString(16)).setTimestamp(1)
            "Authentication.BeginAuthSessionViaCredentials#1" -> CAuthentication_BeginAuthSessionViaCredentials_Response
                .newBuilder().setClientId(1).setRequestId(ByteString.copyFromUtf8("r")).setInterval(0.1f).setSteamid(STEAM_ID)
                .addAllowedConfirmations(
                    CAuthentication_AllowedConfirmation.newBuilder()
                        .setConfirmationType(EAuthSessionGuardType.k_EAuthSessionGuardType_None),
                )
            "Authentication.BeginAuthSessionViaQR#1" -> CAuthentication_BeginAuthSessionViaQR_Response.newBuilder()
                .setClientId(1).setRequestId(ByteString.copyFromUtf8("r")).setInterval(0.1f)
                .setChallengeUrl("https://s.team/q/1/first")
            "Authentication.PollAuthSessionStatus#1" -> CAuthentication_PollAuthSessionStatus_Response.newBuilder().apply {
                if (pollsUntilApproved-- > 0) {
                    setNewChallengeUrl("https://s.team/q/1/second")
                } else {
                    setRefreshToken("refresh").setAccessToken("access").setAccountName("tester")
                }
            }
            "Player.GetOwnedGames#1" -> read(packet, CPlayer_GetOwnedGames_Request::class.java).let { asked ->
                freeGamesAsked = asked.includeFreeSub
                CPlayer_GetOwnedGames_Response.newBuilder().setGameCount(2).apply {
                addGamesBuilder().setAppid(10).setName("Counter-Strike").setPlaytimeForever(600)
                addGamesBuilder().setAppid(570).setName("Dota 2").setPlaytimeForever(90)
            } }
            else -> return
        }
        val answer = message(EMsg.ServiceMethodResponse, body)
        answer.header.proto.jobidTarget = header(packet).jobidSource
        answer.header.proto.targetJobName = name
        answer.header.proto.eresult = 1
        socket.reply(answer)
    }

    /**
     * Answers after a short trip through the network, as the real Steam does. JavaSteam starts to
     * expect an answer just after it sent the question, so an instant answer can get lost.
     */
    private fun WebSocket.reply(message: ClientMsgProtobuf<*>) {
        val bytes = message.serialize().toByteString()
        network.schedule({ send(bytes) }, 20, TimeUnit.MILLISECONDS)
    }

    companion object {
        const val HOST = "cm.hourboost.test"
        const val STEAM_ID = 76561197960265729L
        private const val LOGIN = "SteammessagesClientserverLogin"
        private const val SERVER = "SteammessagesClientserver"
        private const val SERVER2 = "SteammessagesClientserver2"
        private const val FRIENDS = "SteammessagesClientserverFriends"

        val AFTER_LOGON = listOf(
            EMsg.ClientAccountInfo to "$LOGIN\$CMsgClientAccountInfo",
            EMsg.ClientEmailAddrInfo to "$SERVER\$CMsgClientEmailAddrInfo",
            EMsg.ClientFriendsList to "$FRIENDS\$CMsgClientFriendsList",
            EMsg.ClientPlayerNicknameList to "$FRIENDS\$CMsgClientPlayerNicknameList",
            EMsg.ClientPersonaState to "$FRIENDS\$CMsgClientPersonaState",
            EMsg.ClientLicenseList to "$SERVER\$CMsgClientLicenseList",
            EMsg.ClientWalletInfoUpdate to "$SERVER\$CMsgClientWalletInfoUpdate",
            EMsg.ClientGameConnectTokens to "$SERVER\$CMsgClientGameConnectTokens",
            EMsg.ClientSessionToken to "$SERVER\$CMsgClientSessionToken",
            EMsg.ClientClanState to "$SERVER\$CMsgClientClanState",
            EMsg.ClientUserNotifications to "$SERVER2\$CMsgClientUserNotifications",
            EMsg.ClientItemAnnouncements to "$SERVER2\$CMsgClientItemAnnouncements",
            EMsg.ClientCommentNotifications to "$SERVER2\$CMsgClientCommentNotifications",
            EMsg.ClientChatOfflineMessageNotification to "$SERVER2\$CMsgClientOfflineMessageNotification",
            EMsg.ClientVanityURLChangedNotification to "$SERVER2\$CMsgClientVanityURLChangedNotification",
        )

        @Suppress("UNCHECKED_CAST")
        fun message(type: EMsg, content: GeneratedMessage.Builder<*>): ClientMsgProtobuf<*> {
            val owner = content.defaultInstanceForType.javaClass as Class<out com.google.protobuf.AbstractMessage>
            val result = ClientMsgProtobuf<CMsgMulti.Builder>(owner, type)
            (result.body as Message.Builder).mergeFrom(content.build() as Message)
            return result
        }

        private fun <T : Message> read(packet: PacketClientMsgProtobuf, type: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            val message = ClientMsgProtobuf<CMsgMulti.Builder>(type as Class<out com.google.protobuf.AbstractMessage>, packet)
            @Suppress("UNCHECKED_CAST")
            return (message.body as Message.Builder).build() as T
        }

        private fun header(packet: PacketClientMsgProtobuf) =
            ClientMsgProtobuf<CMsgMulti.Builder>(CMsgMulti::class.java, packet.msgType).also {
                it.header.deserialize(`in`.dragonbra.javasteam.util.stream.BinaryReader(packet.data.inputStream()))
            }.header.proto

        private fun filled(type: EMsg, name: String): ClientMsgProtobuf<*> {
            val owner = names(name).firstNotNullOf { runCatching { Class.forName(it) }.getOrNull() }
            val builder = owner.getMethod("newBuilder").invoke(null) as GeneratedMessage.Builder<*>
            fill(builder, 0)
            return message(type, builder)
        }

        /** The messages moved between files in the course of time. */
        private fun names(name: String): List<String> {
            val simple = name.substringAfter('$')
            return listOf(name, "$SERVER\$$simple", "$SERVER2\$$simple", "$FRIENDS\$$simple", "$LOGIN\$$simple")
                .map { "in.dragonbra.javasteam.protobufs.steamclient.$it" }
        }

        private fun fill(target: Message.Builder, depth: Int) {
            for (field in target.descriptorForType.fields) {
                val value: Any = when (field.javaType!!) {
                    JavaType.INT -> 1
                    JavaType.LONG -> STEAM_ID
                    JavaType.FLOAT -> 1f
                    JavaType.DOUBLE -> 1.0
                    JavaType.BOOLEAN -> true
                    JavaType.STRING -> "text"
                    JavaType.BYTE_STRING -> ByteString.copyFrom(ByteArray(20))
                    JavaType.ENUM -> field.enumType.values.first()
                    JavaType.MESSAGE -> {
                        if (depth > 4) continue
                        target.newBuilderForField(field).also { fill(it, depth + 1) }.build()
                    }
                }
                if (field.isRepeated) target.addRepeatedField(field, value) else target.setField(field, value)
            }
        }
    }
}

package id.nggr.hourboost.security

import id.nggr.hourboost.steam.session.StoredSession
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** The byte form of a session. It holds secrets, so it only ever exists encrypted on disk. */
internal object SessionCodec {
    private const val VERSION = 1

    fun encode(session: StoredSession): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeByte(VERSION)
            out.writeUTF(session.accountName)
            out.writeUTF(session.refreshToken)
            out.writeLong(session.steamId)
            out.writeUTF(session.displayName.orEmpty())
            out.writeUTF(session.guardData.orEmpty())
        }
        return bytes.toByteArray()
    }

    fun decode(bytes: ByteArray): StoredSession =
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            require(input.readByte().toInt() == VERSION) { "Unknown session format" }
            StoredSession(
                accountName = input.readUTF(),
                refreshToken = input.readUTF(),
                steamId = input.readLong(),
                displayName = input.readUTF().ifEmpty { null },
                guardData = input.readUTF().ifEmpty { null },
            )
        }
}

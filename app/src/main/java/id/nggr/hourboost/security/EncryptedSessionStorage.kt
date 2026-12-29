package id.nggr.hourboost.security

import android.util.AtomicFile
import id.nggr.hourboost.steam.session.SessionStorage
import id.nggr.hourboost.steam.session.StoredSession
import id.nggr.hourboost.util.DiagnosticLog
import java.io.File

/** Keeps the session in one encrypted file. There is no unencrypted fallback. */
class EncryptedSessionStorage(
    private val file: File,
    private val cipher: KeystoreCipher,
    private val log: DiagnosticLog,
) : SessionStorage {

    override fun load(): StoredSession? {
        if (!file.exists()) return null
        return try {
            SessionCodec.decode(cipher.decrypt(AtomicFile(file).readFully()))
        } catch (e: Exception) {
            // Happens when the key was lost, for example after a restore to another phone.
            log.add("storage", "Stored session is unreadable: ${e.javaClass.simpleName}")
            clear()
            null
        }
    }

    override fun save(session: StoredSession) {
        val data = cipher.encrypt(SessionCodec.encode(session))
        val target = AtomicFile(file)
        val stream = target.startWrite()
        try {
            stream.write(data)
            target.finishWrite(stream)
        } catch (e: Exception) {
            target.failWrite(stream)
            throw e
        }
    }

    override fun clear() {
        AtomicFile(file).delete()
        try {
            cipher.deleteKey()
        } catch (e: Exception) {
            log.add("storage", "Key could not be deleted: ${e.javaClass.simpleName}")
        }
    }
}

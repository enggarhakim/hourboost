package id.nggr.hourboost.data.local

import android.util.AtomicFile
import id.nggr.hourboost.steam.session.LibraryStorage
import id.nggr.hourboost.util.DiagnosticLog
import java.io.File
import java.io.IOException

/** The cached game list. It is only a copy of what Steam knows, so errors are not fatal. */
class LibraryFile(private val file: File, private val log: DiagnosticLog) : LibraryStorage {

    override fun load(): LibraryCodec.Snapshot? = try {
        if (file.exists()) {
            LibraryCodec.decode(AtomicFile(file).readFully().toString(Charsets.UTF_8))
        } else {
            null
        }
    } catch (e: IOException) {
        log.add("storage", "Library cache is unreadable: ${e.javaClass.simpleName}")
        null
    }

    override fun save(snapshot: LibraryCodec.Snapshot) {
        val target = AtomicFile(file)
        try {
            val stream = target.startWrite()
            try {
                stream.write(LibraryCodec.encode(snapshot).toByteArray())
                target.finishWrite(stream)
            } catch (e: IOException) {
                target.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            log.add("storage", "Library cache not saved: ${e.javaClass.simpleName}")
        }
    }

    override fun clear() = AtomicFile(file).delete()
}

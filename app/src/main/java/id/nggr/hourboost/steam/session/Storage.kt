package id.nggr.hourboost.steam.session

import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.model.AppSettings
import kotlinx.coroutines.flow.StateFlow

/** The signed-in account. Contains secrets, so it must never be logged. */
data class StoredSession(
    val accountName: String,
    val refreshToken: String,
    val steamId: Long = 0L,
    val displayName: String? = null,
    val guardData: String? = null,
) {
    override fun toString() = "StoredSession(redacted)"
}

interface SessionStorage {
    fun load(): StoredSession?
    fun save(session: StoredSession)
    fun clear()
}

interface LibraryStorage {
    fun load(): LibraryCodec.Snapshot?
    fun save(snapshot: LibraryCodec.Snapshot)
    fun clear()
}

/** What was being idled, kept so that it can be resumed after the process was killed. */
data class IdleCheckpoint(val appIds: List<Int>, val elapsedMillis: Long)

interface SettingsSource {
    val settings: StateFlow<AppSettings>
    suspend fun loadCheckpoint(): IdleCheckpoint?
    suspend fun saveCheckpoint(checkpoint: IdleCheckpoint?)

    /** Forgets everything that belongs to the account but keeps the app's preferences. */
    suspend fun clearAccountData()
}

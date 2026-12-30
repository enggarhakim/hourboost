package id.nggr.hourboost.steam.library

import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Runs a request to Steam, and once more when no answer came although the connection is fine.
 * JavaSteam reports a missing answer and a lost connection as a cancellation, which would look
 * like the caller had been cancelled, so both become an [IllegalStateException].
 */
internal suspend fun <T> SteamClient.ask(request: suspend () -> T): T {
    try {
        return request()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        if (!isConnected) throw IllegalStateException("Connection lost", e)
    }
    try {
        return request()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw IllegalStateException("No answer", e)
    }
}

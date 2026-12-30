package id.nggr.hourboost.steam.library

import id.nggr.hourboost.data.model.Game
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient.CPlayer_GetOwnedGames_Request
import `in`.dragonbra.javasteam.rpc.service.Player
import `in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Reads the account's games over the signed-in connection with Player.GetOwnedGames. That needs
 * no Web API key, and it works when the profile is private because the account asks about itself.
 */
internal class LibraryRequest(private val client: SteamClient) {

    suspend fun run(): List<Game> {
        val steamId = client.steamID ?: throw IllegalStateException("Not signed in")
        val messages = client.getHandler(SteamUnifiedMessages::class.java)
            ?: throw IllegalStateException("Unified messages are not available")
        val request = CPlayer_GetOwnedGames_Request.newBuilder()
            .setSteamid(steamId.convertToUInt64())
            .setIncludeAppinfo(true)
            .setIncludePlayedFreeGames(true)
            // Without this Steam leaves out free games such as Dota 2 that were not played yet.
            .setIncludeFreeSub(true)
            .setSkipUnvettedApps(false)
            .build()
        val response = try {
            messages.createService(Player::class.java).getOwnedGames(request).await()
        } catch (e: CancellationException) {
            // The connection dropped. Only a cancelled caller may see this as a cancellation.
            currentCoroutineContext().ensureActive()
            throw IllegalStateException("Connection lost", e)
        }
        check(response.result == EResult.OK) { "GetOwnedGames returned ${response.result}" }
        // Steam also lists a few unnamed entries that nobody could recognize.
        return response.body.gamesList.filter { it.name.isNotBlank() || it.playtimeForever > 0 }.map { game ->
            Game(
                appId = game.appid,
                title = game.name.ifBlank { "App ${game.appid}" },
                playtimeMinutes = game.playtimeForever,
                lastPlayedAt = game.rtimeLastPlayed.toLong(),
            )
        }
    }
}

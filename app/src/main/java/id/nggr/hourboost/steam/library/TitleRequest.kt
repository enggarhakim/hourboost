package id.nggr.hourboost.steam.library

import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest
import `in`.dragonbra.javasteam.steam.handlers.steamapps.SteamApps
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient

/** Asks Steam for the titles of games that are not in the account's game list. */
internal suspend fun SteamClient.fetchTitles(appIds: Collection<Int>): Map<Int, String> {
    val apps = getHandler(SteamApps::class.java) ?: return emptyMap()
    val answer = ask { apps.picsGetProductInfo(appIds.map { PICSRequest(it) }, emptyList()).await() }
    return answer.results.flatMap { it.apps.entries }.mapNotNull { (id, info) ->
        info.keyValues["common"]["name"].value?.takeIf { it.isNotBlank() }?.let { id to it }
    }.toMap()
}

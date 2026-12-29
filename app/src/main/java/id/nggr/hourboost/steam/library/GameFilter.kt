package id.nggr.hourboost.steam.library

import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.SortOrder

object GameFilter {

    /** Games with recorded playtime, or all of them for an order that is about ownership. */
    fun visible(games: List<Game>, order: SortOrder): List<Game> =
        if (order.showsUnplayed) games else games.filter { it.playtimeMinutes > 0 }

    /** Adds manually entered App IDs that Steam did not list, without duplicating those it did. */
    fun withManual(games: List<Game>, manualAppIds: Set<Int>): List<Game> {
        if (manualAppIds.isEmpty()) return games
        val known = games.mapTo(HashSet(games.size)) { it.appId }
        val extra = manualAppIds.filter { it !in known }.map {
            Game(appId = it, title = "App $it", playtimeMinutes = 0, addedManually = true)
        }
        return games + extra
    }

    /** Matches the title anywhere, or the App ID from its first digit. */
    fun apply(games: List<Game>, query: String, order: SortOrder): List<Game> {
        val text = query.trim()
        val matching = if (text.isEmpty()) {
            games
        } else {
            games.filter {
                it.title.contains(text, ignoreCase = true) || it.appId.toString().startsWith(text)
            }
        }
        val byTitle = compareBy<Game, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.appId }
        val byPlaytime = compareByDescending<Game> { it.playtimeMinutes }.then(byTitle)
        return matching.sortedWith(
            when (order) {
                SortOrder.RECENTLY_PLAYED -> compareByDescending<Game> { it.lastPlayedAt }.then(byTitle)
                SortOrder.RECENTLY_ADDED -> compareByDescending<Game> { it.addedAt }.then(byTitle)
                SortOrder.FREE -> compareByDescending<Game> { it.free == true }.then(byPlaytime)
                SortOrder.PAID -> compareByDescending<Game> { it.free == false }.then(byPlaytime)
                SortOrder.PLAYTIME -> byPlaytime
                SortOrder.TITLE -> byTitle
            },
        )
    }

    /** Accepts a plain App ID or a store page address. Returns null when there is no valid ID. */
    fun parseAppId(input: String): Int? {
        val text = input.trim()
        val digits = if (text.all { it in '0'..'9' }) {
            text
        } else {
            Regex("store\\.steampowered\\.com/app/(\\d+)").find(text)?.groupValues?.get(1)
        }
        return digits?.toIntOrNull()?.takeIf { it > 0 }
    }
}

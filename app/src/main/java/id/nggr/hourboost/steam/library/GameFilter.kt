package id.nggr.hourboost.steam.library

import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.SortOrder

object GameFilter {

    /**
     * Marks the games the user added by hand, and adds those that Steam did not list. A title that
     * is not known yet shows the App ID.
     */
    fun withManual(games: List<Game>, manualAppIds: Set<Int>, titles: Map<Int, String> = emptyMap()): List<Game> {
        if (manualAppIds.isEmpty()) return games
        val known = games.mapTo(HashSet(games.size)) { it.appId }
        val extra = manualAppIds.filter { it !in known }.map {
            Game(appId = it, title = titles[it] ?: "App $it", playtimeMinutes = 0, addedManually = true)
        }
        return games.map { if (it.appId in manualAppIds) it.copy(addedManually = true) else it } + extra
    }

    /** Matches the title anywhere, the App ID from its first digit, or the address of a game's page. */
    fun apply(games: List<Game>, query: String, order: SortOrder): List<Game> {
        val text = query.trim().let { if ('/' in it) parseAppId(it)?.toString() ?: it else it }
        val matching = if (text.isEmpty()) {
            games
        } else {
            games.filter {
                it.title.contains(text, ignoreCase = true) || it.appId.toString().startsWith(text)
            }
        }
        val byTitle = compareBy<Game, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.appId }
        val byPlaytime = compareByDescending<Game> { it.playtimeMinutes }.then(byTitle)
        val inOrder = when (order) {
            SortOrder.RECENTLY_PLAYED -> compareByDescending<Game> { it.lastPlayedAt }.then(byTitle)
            SortOrder.RECENTLY_ADDED -> compareByDescending<Game> { it.addedAt }.then(byTitle)
            SortOrder.FREE -> compareByDescending<Game> { it.free == true }.then(byPlaytime)
            SortOrder.PAID -> compareByDescending<Game> { it.free == false }.then(byPlaytime)
            SortOrder.PLAYTIME -> byPlaytime
            SortOrder.TITLE -> byTitle
        }
        // Games added by hand come first, so that they never get lost in a long list.
        return matching.sortedWith(compareByDescending<Game> { it.addedManually }.then(inOrder))
    }

    /** Accepts a plain App ID or the address of a page in the store or the community. Returns null when there is no valid ID. */
    fun parseAppId(input: String): Int? {
        val text = input.trim()
        val digits = if (text.all { it in '0'..'9' }) {
            text
        } else {
            Regex("(?:store\\.steampowered|steamcommunity)\\.com/app/(\\d+)").find(text)?.groupValues?.get(1)
        }
        return digits?.toIntOrNull()?.takeIf { it > 0 }
    }
}

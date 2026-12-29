package id.nggr.hourboost.steam.library

import id.nggr.hourboost.data.model.Game

/** One license of the account, joined with what Steam says about its package. */
data class OwnedPackage(val addedAt: Long, val free: Boolean, val appIds: List<Int>)

object Ownership {

    /**
     * Adds the date a game joined the account and whether it was free. A game counts as paid as
     * soon as one of its packages costs money, for example a free game that was bought earlier.
     */
    fun apply(games: List<Game>, packages: Collection<OwnedPackage>): List<Game> {
        val byApp = HashMap<Int, MutableList<OwnedPackage>>()
        for (owned in packages) {
            for (appId in owned.appIds) byApp.getOrPut(appId) { mutableListOf() } += owned
        }
        return games.map { game ->
            val sources = byApp[game.appId]
            if (sources == null) {
                // Steam lists free games that were played without ever being added to the account.
                game.copy(free = true)
            } else {
                game.copy(addedAt = sources.minOf { it.addedAt }, free = sources.all { it.free })
            }
        }
    }
}

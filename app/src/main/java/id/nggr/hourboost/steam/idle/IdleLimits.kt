package id.nggr.hourboost.steam.idle

object IdleLimits {
    /**
     * Steam's servers accept at most this many games in one "games played" message.
     * ArchiSteamFarm documents the same value as a limit introduced by the Steam network.
     */
    const val MAX_SIMULTANEOUS_GAMES = 32

    /** Positive, distinct App IDs in their original order, cut to what Steam accepts. */
    fun sanitize(appIds: Collection<Int>): List<Int> =
        appIds.asSequence().filter { it > 0 }.distinct().take(MAX_SIMULTANEOUS_GAMES).toList()
}

package id.nggr.hourboost.data.local

import id.nggr.hourboost.data.model.Game

/** Stores the library as one line per game, with the title last because it is free text. */
object LibraryCodec {
    private const val HEADER = "hourboost-library-3"

    class Snapshot(val steamId: Long, val savedAt: Long, val games: List<Game>)

    fun encode(snapshot: Snapshot): String = buildString {
        append(HEADER).append('\t').append(snapshot.steamId).append('\t').append(snapshot.savedAt)
        for (game in snapshot.games) {
            append('\n').append(game.appId)
            append('\t').append(game.playtimeMinutes)
            append('\t').append(game.lastPlayedAt)
            append('\t').append(game.addedAt)
            append('\t').append(game.free?.toString().orEmpty())
            append('\t').append(game.title.map { if (it.isISOControl()) ' ' else it }.joinToString(""))
        }
    }

    /** Returns null for a missing or foreign header and skips damaged lines. */
    fun decode(text: String): Snapshot? {
        val lines = text.split('\n')
        val header = lines.first().split('\t')
        if (header.size != 3 || header[0] != HEADER) return null
        val steamId = header[1].toLongOrNull() ?: return null
        val savedAt = header[2].toLongOrNull() ?: return null
        val games = lines.drop(1).mapNotNull { line ->
            val parts = line.split('\t', limit = 6)
            if (parts.size != 6) return@mapNotNull null
            Game(
                appId = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null,
                playtimeMinutes = parts[1].toIntOrNull() ?: return@mapNotNull null,
                lastPlayedAt = parts[2].toLongOrNull() ?: return@mapNotNull null,
                addedAt = parts[3].toLongOrNull() ?: return@mapNotNull null,
                free = parts[4].toBooleanStrictOrNull(),
                title = parts[5],
            )
        }
        return Snapshot(steamId, savedAt, games)
    }
}

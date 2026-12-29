package id.nggr.hourboost.data.model

/** One entry of the game list. Playtime is what Steam has recorded, in minutes. */
data class Game(
    val appId: Int,
    val title: String,
    val playtimeMinutes: Int,
    /** Unix time in seconds, or 0 when Steam did not report it. */
    val lastPlayedAt: Long = 0L,
    /** True when the user typed the App ID instead of Steam listing the game. */
    val addedManually: Boolean = false,
)

enum class SortOrder { TITLE, PLAYTIME, RECENTLY_PLAYED }

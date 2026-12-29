package id.nggr.hourboost.data.model

/** One entry of the game list. Playtime is what Steam has recorded, in minutes. */
data class Game(
    val appId: Int,
    val title: String,
    val playtimeMinutes: Int,
    /** Unix time in seconds, or 0 when Steam did not report it. */
    val lastPlayedAt: Long = 0L,
    /** Unix time in seconds at which the game joined the account, or 0 when unknown. */
    val addedAt: Long = 0L,
    /** Whether the game was free, or null when unknown. */
    val free: Boolean? = null,
    /** True when the user typed the App ID instead of Steam listing the game. */
    val addedManually: Boolean = false,
)

/** The order of the game list. Orders about ownership also show games without playtime. */
enum class SortOrder(val showsUnplayed: Boolean) {
    RECENTLY_PLAYED(false),
    RECENTLY_ADDED(true),
    FREE(true),
    PAID(true),
    PLAYTIME(false),
    TITLE(false),
}

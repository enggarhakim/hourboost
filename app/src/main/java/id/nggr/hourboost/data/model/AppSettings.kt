package id.nggr.hourboost.data.model

data class AppSettings(
    val disclosureAccepted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accent: Accent = Accent.RED,
    val language: Language = Language.ENGLISH,
    /** The battery exemption is offered once. Later it is only in the settings. */
    val batteryAsked: Boolean = false,
    val sortOrder: SortOrder = SortOrder.PLAYTIME,
    val autoReconnect: Boolean = true,
    val restoreIdle: Boolean = true,
    /** Appear online on Steam, so that friends see the games being played. */
    val showOnSteam: Boolean = true,
    /** 0 means no limit. */
    val idleLimitMinutes: Int = 0,
    /** The total playtime in hours at which a game stops idling, by App ID. */
    val targetHours: Map<Int, Int> = emptyMap(),
    val selectedAppIds: Set<Int> = emptySet(),
    val manualAppIds: Set<Int> = emptySet(),
    /** Titles of the games in [manualAppIds], as far as Steam has told them. */
    val manualTitles: Map<Int, String> = emptyMap(),
)

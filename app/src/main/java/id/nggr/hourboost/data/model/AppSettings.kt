package id.nggr.hourboost.data.model

data class AppSettings(
    val disclosureAccepted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: Accent = Accent.BLUE,
    val sortOrder: SortOrder = SortOrder.PLAYTIME,
    val autoReconnect: Boolean = true,
    val restoreIdle: Boolean = true,
    /** 0 means no limit. */
    val idleLimitMinutes: Int = 0,
    val selectedAppIds: Set<Int> = emptySet(),
    val manualAppIds: Set<Int> = emptySet(),
)

package id.nggr.hourboost.data.repository

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Language
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.steam.session.IdleCheckpoint
import id.nggr.hourboost.steam.session.SettingsSource
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.dataStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Preferences and the idle checkpoint. Nothing in here is secret. */
class SettingsRepository(context: Context, scope: CoroutineScope) : SettingsSource {

    private val store = context.applicationContext.dataStore

    private val stored: Flow<AppSettings> = store.data
        .catch { emitAll(flowOf(emptyPreferences())) }
        .map(::read)
        .distinctUntilChanged()

    override val settings: StateFlow<AppSettings> =
        stored.stateIn(scope, SharingStarted.Eagerly, AppSettings())

    /** Suspends until the values on disk are known, so that defaults are not mistaken for them. */
    suspend fun awaitLoaded(): AppSettings {
        val current = stored.first()
        settings.first { it == current }
        return current
    }

    suspend fun acceptDisclosure() = write { it[DISCLOSURE] = true }

    suspend fun setSortOrder(order: SortOrder) = write { it[SORT] = order.name }

    suspend fun setThemeMode(mode: ThemeMode) = write { it[THEME] = mode.name }

    suspend fun setAccent(accent: Accent) = write { it[ACCENT] = accent.name }

    suspend fun setLanguage(language: Language) = write { it[LANGUAGE] = language.name }

    suspend fun setBatteryAsked() = write { it[BATTERY_ASKED] = true }

    suspend fun setAutoReconnect(enabled: Boolean) = write { it[RECONNECT] = enabled }

    suspend fun setRestoreIdle(enabled: Boolean) = write { it[RESTORE] = enabled }

    suspend fun setShowOnSteam(enabled: Boolean) = write { it[SHOW] = enabled }

    suspend fun setIdleLimit(minutes: Int) = write { it[LIMIT] = minutes.coerceAtLeast(0) }

    suspend fun setSelected(appIds: Set<Int>) = write { it[SELECTED] = appIds.joinToString(",") }

    /** Zero [hours] removes the target. */
    suspend fun setTarget(appId: Int, hours: Int) = write { values ->
        val targets = parseTargets(values[TARGETS]) - appId
        val changed = if (hours > 0) targets + (appId to hours) else targets
        values[TARGETS] = changed.entries.joinToString(",") { "${it.key}:${it.value}" }
    }

    suspend fun setManual(appIds: Set<Int>) = write { it[MANUAL] = appIds.joinToString(",") }

    suspend fun addManualTitles(titles: Map<Int, String>) = write { values ->
        val merged = parseTitles(values[MANUAL_TITLES]) + titles.mapValues { (_, title) ->
            title.map { if (it.isISOControl()) ' ' else it }.joinToString("")
        }
        values[MANUAL_TITLES] = merged.entries.joinToString("\n") { "${it.key}\t${it.value}" }
    }

    override suspend fun loadCheckpoint(): IdleCheckpoint? {
        val values = store.data.catch { emitAll(flowOf(emptyPreferences())) }.first()
        val appIds = parseIds(values[IDLE_GAMES])
        return if (appIds.isEmpty()) null else IdleCheckpoint(appIds, values[IDLE_ELAPSED] ?: 0L)
    }

    override suspend fun saveCheckpoint(checkpoint: IdleCheckpoint?) = write {
        if (checkpoint == null) {
            it.remove(IDLE_GAMES)
            it.remove(IDLE_ELAPSED)
        } else {
            it[IDLE_GAMES] = checkpoint.appIds.joinToString(",")
            it[IDLE_ELAPSED] = checkpoint.elapsedMillis
        }
    }

    override suspend fun clearAccountData() = write {
        it.remove(IDLE_GAMES)
        it.remove(IDLE_ELAPSED)
        it.remove(SELECTED)
        it.remove(MANUAL)
        it.remove(MANUAL_TITLES)
        it.remove(TARGETS)
    }

    private suspend fun write(change: (MutablePreferences) -> Unit) {
        try {
            store.edit { change(it) }
        } catch (_: IOException) {
            // A full disk must not end an idle session. The value is simply not remembered.
        }
    }

    private fun read(values: Preferences) = AppSettings(
        disclosureAccepted = values[DISCLOSURE] ?: false,
        themeMode = ThemeMode.entries.firstOrNull { it.name == values[THEME] } ?: ThemeMode.LIGHT,
        accent = Accent.entries.firstOrNull { it.name == values[ACCENT] } ?: Accent.RED,
        language = Language.entries.firstOrNull { it.name == values[LANGUAGE] } ?: Language.ENGLISH,
        batteryAsked = values[BATTERY_ASKED] ?: false,
        sortOrder = SortOrder.entries.firstOrNull { it.name == values[SORT] } ?: SortOrder.PLAYTIME,
        autoReconnect = values[RECONNECT] ?: true,
        restoreIdle = values[RESTORE] ?: true,
        showOnSteam = values[SHOW] ?: true,
        idleLimitMinutes = values[LIMIT] ?: 0,
        selectedAppIds = parseIds(values[SELECTED]).toSet(),
        targetHours = parseTargets(values[TARGETS]),
        manualAppIds = parseIds(values[MANUAL]).toSet(),
        manualTitles = parseTitles(values[MANUAL_TITLES]),
    )

    private fun parseIds(text: String?): List<Int> =
        text?.split(',')?.mapNotNull { it.toIntOrNull() }?.filter { it > 0 }.orEmpty()

    private fun parseTargets(text: String?): Map<Int, Int> = text?.split(',').orEmpty().mapNotNull { entry ->
        val appId = entry.substringBefore(':').toIntOrNull()
        val hours = entry.substringAfter(':', "").toIntOrNull()
        if (appId != null && hours != null && hours > 0) appId to hours else null
    }.toMap()

    private fun parseTitles(text: String?): Map<Int, String> = text?.lines().orEmpty().mapNotNull { line ->
        line.substringBefore('\t').toIntOrNull()?.let { it to line.substringAfter('\t') }
    }.toMap()

    private companion object {
        /** The number goes up with the text, so that everybody reads a new version once. */
        val DISCLOSURE = booleanPreferencesKey("disclosure_accepted_2")
        val LANGUAGE = stringPreferencesKey("language")
        val BATTERY_ASKED = booleanPreferencesKey("battery_asked")
        val THEME = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val SORT = stringPreferencesKey("sort_order")
        val RECONNECT = booleanPreferencesKey("auto_reconnect")
        val RESTORE = booleanPreferencesKey("restore_idle")
        val SHOW = booleanPreferencesKey("show_on_steam")
        val LIMIT = intPreferencesKey("idle_limit_minutes")
        val SELECTED = stringPreferencesKey("selected_app_ids")
        val TARGETS = stringPreferencesKey("target_hours")
        val MANUAL = stringPreferencesKey("manual_app_ids")
        val MANUAL_TITLES = stringPreferencesKey("manual_titles")
        val IDLE_GAMES = stringPreferencesKey("idle_app_ids")
        val IDLE_ELAPSED = longPreferencesKey("idle_elapsed_millis")
    }
}

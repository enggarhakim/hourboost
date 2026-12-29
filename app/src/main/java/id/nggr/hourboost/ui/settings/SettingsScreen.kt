package id.nggr.hourboost.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.nggr.hourboost.BuildConfig
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.ChoiceDialog
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.Gutter
import id.nggr.hourboost.ui.components.Heading
import id.nggr.hourboost.ui.components.LineHeight
import id.nggr.hourboost.ui.components.Mark
import id.nggr.hourboost.ui.components.Paragraph
import id.nggr.hourboost.ui.components.Rule
import id.nggr.hourboost.ui.components.TerminalDialog
import id.nggr.hourboost.ui.components.accentText
import id.nggr.hourboost.ui.components.sortText
import id.nggr.hourboost.ui.components.themeText
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.ui.theme.paletteOf

private enum class SettingsDialog { THEME, ACCENT, SORT, LIMIT, LOGOUT }

private val LIMITS_IN_MINUTES = listOf(0, 30, 60, 120, 240, 480, 720, 1440)

@Composable
fun SettingsScreen(
    state: SteamState,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onAutoReconnect: (Boolean) -> Unit,
    onRestoreIdle: (Boolean) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onSort: (SortOrder) -> Unit,
    onLimit: (Int) -> Unit,
    exportLog: () -> String,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    var unrestricted by remember { mutableStateOf(context.isBatteryUnrestricted()) }
    LifecycleResumeEffect(context) {
        unrestricted = context.isBatteryUnrestricted()
        onPauseOrDispose { }
    }

    SubScreen(R.string.settings, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Section(R.string.section_account)
            Item(
                stringResource(R.string.steam_account),
                state.account?.let { it.displayName ?: it.name }.orEmpty(),
            )
            Item(stringResource(R.string.sign_out), onClick = { dialog = SettingsDialog.LOGOUT })

            Section(R.string.section_session)
            Toggle(R.string.auto_reconnect, settings.autoReconnect, onAutoReconnect)
            Toggle(R.string.restore_idle, settings.restoreIdle, onRestoreIdle)
            Item(stringResource(R.string.idle_limit), limitText(settings.idleLimitMinutes)) {
                dialog = SettingsDialog.LIMIT
            }
            Item(stringResource(R.string.default_sort), stringResource(sortText(settings.sortOrder))) {
                dialog = SettingsDialog.SORT
            }

            Note(stringResource(R.string.session_note))

            Section(R.string.section_appearance)
            Item(stringResource(R.string.theme), stringResource(themeText(settings.themeMode))) {
                dialog = SettingsDialog.THEME
            }
            Item(stringResource(R.string.accent), stringResource(accentText(settings.accent))) {
                dialog = SettingsDialog.ACCENT
            }

            Section(R.string.section_background)
            Item(
                stringResource(R.string.battery),
                stringResource(if (unrestricted) R.string.battery_ok else R.string.battery_restricted),
            ) { context.openBatterySettings() }
            Note(stringResource(R.string.battery_note))

            Section(R.string.section_about)
            Item(stringResource(R.string.version), BuildConfig.VERSION_NAME)
            Item(stringResource(R.string.diagnostics), onClick = { context.shareText(exportLog()) })
            Item(stringResource(R.string.licenses), onClick = onOpenLicenses)
            Note(stringResource(R.string.credits))
            Note(stringResource(R.string.disclosure_body))
        }
    }

    when (dialog) {
        SettingsDialog.THEME -> ChoiceDialog(
            title = stringResource(R.string.theme),
            options = ThemeMode.entries,
            current = settings.themeMode,
            label = { stringResource(themeText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onTheme,
            onClose = { dialog = null },
        )

        SettingsDialog.ACCENT -> ChoiceDialog(
            title = stringResource(R.string.accent),
            options = Accent.entries,
            current = settings.accent,
            label = { stringResource(accentText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onAccent,
            onClose = { dialog = null },
            color = { paletteOf(settings.themeMode, it).accent },
        )

        SettingsDialog.SORT -> ChoiceDialog(
            title = stringResource(R.string.default_sort),
            options = SortOrder.entries,
            current = settings.sortOrder,
            label = { stringResource(sortText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onSort,
            onClose = { dialog = null },
        )

        SettingsDialog.LIMIT -> ChoiceDialog(
            title = stringResource(R.string.idle_limit),
            options = LIMITS_IN_MINUTES,
            current = settings.idleLimitMinutes,
            label = { limitText(it) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onLimit,
            onClose = { dialog = null },
        )

        SettingsDialog.LOGOUT -> TerminalDialog(
            title = stringResource(R.string.sign_out),
            onDismiss = { dialog = null },
            actions = {
                Command(stringResource(R.string.cancel), { dialog = null })
                Command(
                    stringResource(R.string.sign_out),
                    {
                        dialog = null
                        onSignOut()
                    },
                    color = Palette.Error,
                )
            },
        ) { Paragraph(stringResource(R.string.sign_out_detail)) }

        null -> Unit
    }
}

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val resources = LocalResources.current
    val paragraphs = remember(resources) {
        resources.openRawResource(R.raw.third_party_notices).bufferedReader().use { it.readText() }
            .split("\n\n")
    }
    SubScreen(R.string.licenses, onBack) {
        LazyColumn {
            items(paragraphs) { Note(it) }
        }
    }
}

@Composable
private fun SubScreen(@StringRes title: Int, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
            Heading(
                "${stringResource(R.string.app_name)}/${stringResource(title)}",
                Modifier.weight(1f).semantics { heading() },
            )
            Command(stringResource(R.string.back), onBack)
        }
        Rule()
        content()
    }
}

@Composable
private fun Section(@StringRes title: Int) = Heading(
    "# ${stringResource(title)}",
    Modifier.padding(start = Gutter, end = Gutter, top = 10.dp).semantics { heading() },
)

@Composable
private fun Item(title: String, value: String = "", onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = if (onClick != null) LineHeight else 28.dp)
            .padding(horizontal = Gutter),
    ) {
        Text(title, Modifier.weight(1f))
        if (onClick != null) {
            Mark("[${value.ifEmpty { ">" }}]", on = true)
        } else {
            Text(value, color = Palette.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Toggle(@StringRes title: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = LineHeight)
            .padding(horizontal = Gutter),
    ) {
        Text(stringResource(title), Modifier.weight(1f))
        Mark(if (checked) "[on]" else "[off]", checked)
    }
}

@Composable
private fun Note(text: String) = Paragraph(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = Palette.TextMuted,
    modifier = Modifier.padding(horizontal = Gutter, vertical = 4.dp),
)

@Composable
private fun limitText(minutes: Int): String = when {
    minutes <= 0 -> stringResource(R.string.no_limit)
    minutes < 60 -> pluralStringResource(R.plurals.minutes, minutes, minutes)
    else -> pluralStringResource(R.plurals.hours, minutes / 60, minutes / 60)
}

private fun Context.isBatteryUnrestricted(): Boolean =
    getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

/** Opens the system list, which needs no permission, instead of asking for an exemption directly. */
private fun Context.openBatterySettings() {
    try {
        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null))
}

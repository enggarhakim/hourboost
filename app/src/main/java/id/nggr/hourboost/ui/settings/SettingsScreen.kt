package id.nggr.hourboost.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import id.nggr.hourboost.BuildConfig
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.ActionIcon
import id.nggr.hourboost.ui.components.sortText
import id.nggr.hourboost.ui.theme.Palette

private enum class SettingsDialog { SORT, LIMIT, LOGOUT }

private val LIMITS_IN_MINUTES = listOf(0, 30, 60, 120, 240, 480, 720, 1440)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SteamState,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onAutoReconnect: (Boolean) -> Unit,
    onRestoreIdle: (Boolean) -> Unit,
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

    SubScreen(R.string.settings, onBack) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState())) {
            Section(R.string.section_account)
            Item(
                stringResource(R.string.steam_account),
                state.account?.let { it.displayName ?: it.name }.orEmpty(),
            )
            Item(stringResource(R.string.sign_out), stringResource(R.string.sign_out_help)) {
                dialog = SettingsDialog.LOGOUT
            }

            Section(R.string.section_session)
            Toggle(R.string.auto_reconnect, R.string.auto_reconnect_help, settings.autoReconnect, onAutoReconnect)
            Toggle(R.string.restore_idle, R.string.restore_idle_help, settings.restoreIdle, onRestoreIdle)
            Item(stringResource(R.string.idle_limit), limitText(settings.idleLimitMinutes)) {
                dialog = SettingsDialog.LIMIT
            }
            Item(stringResource(R.string.default_sort), stringResource(sortText(settings.sortOrder))) {
                dialog = SettingsDialog.SORT
            }

            Section(R.string.section_background)
            Item(
                stringResource(R.string.battery),
                stringResource(if (unrestricted) R.string.battery_ok else R.string.battery_restricted),
            ) { context.openBatterySettings() }
            Note(stringResource(R.string.battery_note))

            Section(R.string.section_about)
            Item(stringResource(R.string.diagnostics), stringResource(R.string.diagnostics_help)) {
                context.shareText(exportLog())
            }
            Item(stringResource(R.string.licenses), null, onOpenLicenses)
            Item(stringResource(R.string.version), BuildConfig.VERSION_NAME)
            Note(stringResource(R.string.disclosure_body))
        }
    }

    when (dialog) {
        SettingsDialog.SORT -> ChoiceDialog(
            title = R.string.default_sort,
            options = SortOrder.entries,
            current = settings.sortOrder,
            label = { stringResource(sortText(it)) },
            onChoose = onSort,
            onClose = { dialog = null },
        )

        SettingsDialog.LIMIT -> ChoiceDialog(
            title = R.string.idle_limit,
            options = LIMITS_IN_MINUTES,
            current = settings.idleLimitMinutes,
            label = { limitText(it) },
            onChoose = onLimit,
            onClose = { dialog = null },
        )

        SettingsDialog.LOGOUT -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.sign_out_question)) },
            text = { Text(stringResource(R.string.sign_out_detail)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    onSignOut()
                }) { Text(stringResource(R.string.sign_out), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.cancel)) }
            },
        )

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
    SubScreen(R.string.licenses, onBack) { modifier ->
        LazyColumn(modifier.padding(horizontal = 16.dp)) {
            items(paragraphs) {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextMuted,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubScreen(@StringRes title: Int, onBack: () -> Unit, content: @Composable (Modifier) -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { ActionIcon(R.drawable.ic_back, R.string.back, onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Palette.Background),
            )
        },
    ) { padding -> content(Modifier.fillMaxSize().padding(padding)) }
}

@Composable
private fun Section(@StringRes title: Int) = Text(
    stringResource(title),
    style = MaterialTheme.typography.titleSmall,
    color = Palette.Accent,
    modifier = Modifier
        .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)
        .semantics { heading() },
)

@Composable
private fun Item(title: String, detail: String?, onClick: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(title)
        if (detail != null) Note(detail, Modifier)
    }
}

@Composable
private fun Toggle(@StringRes title: Int, @StringRes help: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(title))
            Note(stringResource(help), Modifier)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = Palette.TextMuted)

@Composable
private fun <T> ChoiceDialog(
    @StringRes title: Int,
    options: List<T>,
    current: T,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    onClose: () -> Unit,
) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text(stringResource(title)) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(option == current, role = Role.RadioButton) {
                            onChoose(option)
                            onClose()
                        }
                        .heightIn(min = 48.dp),
                ) {
                    RadioButton(selected = option == current, onClick = null)
                    Text(label(option), Modifier.padding(start = 12.dp))
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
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

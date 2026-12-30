package id.nggr.hourboost.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.nggr.hourboost.BuildConfig
import id.nggr.hourboost.R
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.Rule
import id.nggr.hourboost.ui.components.TerminalDialog
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.update.Release
import id.nggr.hourboost.update.UpdateError
import id.nggr.hourboost.update.UpdateState

/** The newest version on GitHub with both ways to get it, and what changed in each version. */
@Composable
fun UpdateDialog(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: (Release) -> Unit,
    onInstall: (UpdateState.Ready) -> Unit,
    onOpenPage: (url: String) -> Unit,
    onClose: () -> Unit,
) {
    val release = when (state) {
        is UpdateState.UpToDate -> state.release
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.Ready -> state.release
        is UpdateState.Failed -> state.release
        UpdateState.Idle, UpdateState.Checking -> null
    }
    TerminalDialog(
        title = stringResource(R.string.update_title),
        onDismiss = onClose,
        actions = { Command(stringResource(R.string.close), onClose) },
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(stringResource(R.string.update_installed, BuildConfig.VERSION_NAME), color = Palette.TextMuted)
            Text(
                statusOf(state),
                color = if (state is UpdateState.Failed) Palette.Error else Palette.Text,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            when (state) {
                is UpdateState.Available ->
                    if (state.release.apk != null) {
                        Command(stringResource(R.string.update_in_app), { onDownload(state.release) })
                    }

                is UpdateState.Ready -> Command(stringResource(R.string.update_install), { onInstall(state) })
                is UpdateState.Failed -> Command(
                    stringResource(R.string.update_retry),
                    { state.release?.let(onDownload) ?: onCheck() },
                )

                else -> Unit
            }
            Command(
                stringResource(R.string.update_from_github),
                { onOpenPage(release?.pageUrl ?: "${Release.PROJECT}/releases/latest") },
            )
            if (state is UpdateState.Available && release != null && release.notes.isNotEmpty()) {
                Changes(stringResource(R.string.update_new_in, release.version), release.readableNotes())
            }
            Rule()
            Text(stringResource(R.string.changelog))
            InstalledChanges()
        }
    }
}

@Composable
private fun statusOf(state: UpdateState): String = when (state) {
    UpdateState.Idle, UpdateState.Checking -> stringResource(R.string.update_checking)
    is UpdateState.UpToDate -> stringResource(R.string.update_none, state.release.version)
    is UpdateState.Available -> stringResource(R.string.update_available, state.release.version)
    is UpdateState.Downloading -> stringResource(R.string.update_downloading, state.percent)
    is UpdateState.Ready -> stringResource(R.string.update_ready, state.release.version)
    is UpdateState.Failed -> stringResource(
        when (state.reason) {
            UpdateError.OFFLINE -> R.string.update_offline
            UpdateError.RATE_LIMITED -> R.string.update_rate_limited
            UpdateError.DAMAGED -> R.string.update_damaged
            UpdateError.OTHER_KEY -> R.string.update_other_key
        },
    )
}

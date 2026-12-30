package id.nggr.hourboost.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Language
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.ui.components.ChoiceDialog
import id.nggr.hourboost.ui.components.accentText
import id.nggr.hourboost.ui.components.themeText
import id.nggr.hourboost.ui.theme.paletteOf

/** What can be changed before the sign-in as well. */
enum class AppearanceOption { THEME, ACCENT, LANGUAGE }

/** Shows the options as [content] likes, and the dialog of the one that was opened. */
@Composable
fun AppearanceOptions(
    settings: AppSettings,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onLanguage: (Language) -> Unit,
    content: @Composable (open: (AppearanceOption) -> Unit) -> Unit,
) {
    var option by rememberSaveable { mutableStateOf<AppearanceOption?>(null) }
    content { option = it }
    when (option) {
        AppearanceOption.THEME -> ChoiceDialog(
            title = stringResource(R.string.theme),
            options = ThemeMode.entries,
            current = settings.themeMode,
            label = { stringResource(themeText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onTheme,
            onClose = { option = null },
        )

        AppearanceOption.ACCENT -> ChoiceDialog(
            title = stringResource(R.string.accent),
            options = Accent.entries,
            current = settings.accent,
            label = { stringResource(accentText(it)) },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onAccent,
            onClose = { option = null },
            color = { paletteOf(settings.themeMode, it).accent },
        )

        AppearanceOption.LANGUAGE -> ChoiceDialog(
            title = stringResource(R.string.language),
            options = Language.entries,
            current = settings.language,
            label = { it.label },
            cancelLabel = stringResource(R.string.cancel),
            onChoose = onLanguage,
            onClose = { option = null },
        )

        null -> Unit
    }
}

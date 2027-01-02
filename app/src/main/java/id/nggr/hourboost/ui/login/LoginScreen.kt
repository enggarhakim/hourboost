package id.nggr.hourboost.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.nggr.hourboost.BuildConfig
import id.nggr.hourboost.R
import id.nggr.hourboost.data.model.Accent
import id.nggr.hourboost.data.model.AppSettings
import id.nggr.hourboost.data.model.Language
import id.nggr.hourboost.data.model.ThemeMode
import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.steam.session.indicator
import id.nggr.hourboost.ui.components.Command
import id.nggr.hourboost.ui.components.CommandGap
import id.nggr.hourboost.ui.components.Gutter
import id.nggr.hourboost.ui.components.Heading
import id.nggr.hourboost.ui.components.LineHeight
import id.nggr.hourboost.ui.components.Mark
import id.nggr.hourboost.ui.components.Prompt
import id.nggr.hourboost.ui.components.StatusLight
import id.nggr.hourboost.ui.components.Warning
import id.nggr.hourboost.ui.components.accentText
import id.nggr.hourboost.ui.components.noticeText
import id.nggr.hourboost.ui.components.signInErrorText
import id.nggr.hourboost.ui.components.themeText
import id.nggr.hourboost.ui.settings.AppearanceOption
import id.nggr.hourboost.ui.settings.AppearanceOptions
import id.nggr.hourboost.ui.theme.Palette

@Composable
fun LoginScreen(
    state: SteamState,
    settings: AppSettings,
    onSignIn: (username: String, password: String, remember: Boolean) -> Unit,
    onSignInWithQr: (remember: Boolean) -> Unit,
    onOpenPage: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onCancel: () -> Unit,
    onDismissNotice: () -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onAccent: (Accent) -> Unit,
    onLanguage: (Language) -> Unit,
    onOpenUpdate: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(Gutter),
        // The scroll container is as tall as the screen at least, so this centers short content.
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusLight(state.indicator)
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = Palette.Accent,
            )
        }
        Text(
            stringResource(R.string.login_subtitle),
            color = Palette.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        state.notice?.let {
            Warning(stringResource(noticeText(it)), stringResource(R.string.dismiss), onDismissNotice)
        }
        val guard = state.guard
        val qrUrl = state.qrUrl
        when {
            guard != null -> SteamGuard(guard, onSubmitCode, onCancel)
            qrUrl != null -> QrSignIn(qrUrl, onOpenPage, onCancel)
            else -> Credentials(state, onSignIn, onSignInWithQr, onCancel)
        }
        Spacer(Modifier.height(8.dp))
        AppearanceOptions(settings, onTheme, onAccent, onLanguage) { open ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CommandGap, Alignment.CenterHorizontally)) {
                Command(stringResource(themeText(settings.themeMode)), { open(AppearanceOption.THEME) })
                Command(stringResource(accentText(settings.accent)), { open(AppearanceOption.ACCENT) })
                Command(settings.language.label, { open(AppearanceOption.LANGUAGE) })
                Command("v${BuildConfig.VERSION_NAME}", onOpenUpdate)
            }
        }
        // The full text is accepted before this screen appears, and stays in the settings.
        Text(
            stringResource(R.string.login_note),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Credentials(
    state: SteamState,
    onSignIn: (String, String, Boolean) -> Unit,
    onSignInWithQr: (Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    val busy = state.status == ConnectionStatus.SIGNING_IN
    var username by rememberSaveable { mutableStateOf("") }
    // Not saveable on purpose: saved state is written to disk by Android.
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    val focus = LocalFocusManager.current
    val canSubmit = !busy && username.isNotBlank() && password.isNotEmpty()
    val submit = {
        if (canSubmit) {
            focus.clearFocus()
            onSignIn(username, password, rememberMe)
        }
    }

    Prompt(
        value = username,
        onValueChange = { username = it },
        prompt = "user>",
        label = stringResource(R.string.username),
        placeholder = stringResource(R.string.username),
        enabled = !busy,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.semantics { contentType = ContentType.Username },
    )
    Prompt(
        value = password,
        onValueChange = { password = it },
        prompt = "pass>",
        label = stringResource(R.string.password),
        placeholder = stringResource(R.string.password),
        enabled = !busy,
        visualTransformation =
        if (showPassword) VisualTransformation.None else PasswordVisualTransformation('*'),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { submit() }),
        modifier = Modifier.semantics { contentType = ContentType.Password },
    ) {
        Command(
            stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
            { showPassword = !showPassword },
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .toggleable(rememberMe, enabled = !busy, role = Role.Checkbox) { rememberMe = it }
            .heightIn(min = LineHeight),
    ) {
        Mark(if (rememberMe) "[x]" else "[ ]", rememberMe)
        Text(stringResource(R.string.remember_session))
    }
    state.signInError?.let { Output("! ${stringResource(signInErrorText(it))}", Palette.Error) }
    if (busy) {
        Output(stringResource(R.string.status_signing_in) + "...", Palette.Warning)
        Command(stringResource(R.string.cancel), onCancel)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(CommandGap)) {
            Command(stringResource(R.string.sign_in), submit, enabled = canSubmit)
            Command(stringResource(R.string.sign_in_qr), { onSignInWithQr(rememberMe) })
        }
    }
}

@Composable
private fun QrSignIn(url: String, onOpenPage: (String) -> Unit, onCancel: () -> Unit) {
    Heading("# ${stringResource(R.string.qr_title)}")
    Text(stringResource(R.string.qr_help), textAlign = TextAlign.Center)
    QrCode(url, stringResource(R.string.qr_title))
    Output(stringResource(R.string.guard_waiting) + "...", Palette.Warning)
    Row(horizontalArrangement = Arrangement.spacedBy(CommandGap)) {
        Command(stringResource(R.string.qr_open), { onOpenPage(url) })
        Command(stringResource(R.string.cancel), onCancel)
    }
}

@Composable
private fun SteamGuard(guard: GuardChallenge, onSubmitCode: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    val canSubmit = code.length >= 5 && !guard.checkingCode
    val submit = { if (canSubmit) onSubmitCode(code) }

    Heading("# ${stringResource(R.string.guard_title)}")
    val hint = guard.emailHint
    Text(
        when {
            guard.codeType == GuardChallenge.CodeType.EMAIL && hint != null ->
                stringResource(R.string.guard_email_at, hint)

            guard.codeType == GuardChallenge.CodeType.EMAIL -> stringResource(R.string.guard_email)
            guard.codeType == null -> stringResource(R.string.guard_approve_only)
            guard.canApproveInApp -> stringResource(R.string.guard_code_or_approve)
            else -> stringResource(R.string.guard_code)
        },
        textAlign = TextAlign.Center,
    )
    if (guard.codeType != null) {
        Prompt(
            value = code,
            onValueChange = { text -> code = text.filter(Char::isLetterOrDigit).uppercase().take(8) },
            prompt = "code>",
            label = stringResource(R.string.guard_code_label),
            enabled = !guard.checkingCode,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        if (guard.lastCodeWasWrong) Output("! ${stringResource(R.string.guard_wrong)}", Palette.Error)
    }
    if (guard.checkingCode) {
        Output(stringResource(R.string.guard_checking) + "...", Palette.Warning)
    } else if (guard.canApproveInApp) {
        Output(stringResource(R.string.guard_waiting) + "...", Palette.Warning)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(CommandGap)) {
        if (guard.codeType != null) {
            Command(stringResource(R.string.guard_submit), submit, enabled = canSubmit)
        }
        Command(stringResource(R.string.cancel), onCancel)
    }
}

/** A line that screen readers announce when it appears. */
@Composable
private fun Output(text: String, color: Color) =
    Text(text, color = color, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

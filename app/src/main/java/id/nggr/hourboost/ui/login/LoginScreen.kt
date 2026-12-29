package id.nggr.hourboost.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.unit.dp
import id.nggr.hourboost.R
import id.nggr.hourboost.steam.GuardChallenge
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.ui.components.ActionIcon
import id.nggr.hourboost.ui.components.Banner
import id.nggr.hourboost.ui.components.noticeText
import id.nggr.hourboost.ui.components.signInErrorText

@Composable
fun LoginScreen(
    state: SteamState,
    onSignIn: (username: String, password: String, remember: Boolean) -> Unit,
    onSubmitCode: (String) -> Unit,
    onCancel: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Image(painterResource(R.drawable.ic_mark), contentDescription = null, Modifier.size(40.dp))
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.login_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            state.notice?.let { Banner(stringResource(noticeText(it)), onDismissNotice) }

            val guard = state.guard
            if (guard == null) {
                Credentials(state, onSignIn, onCancel)
            } else {
                SteamGuard(guard, onSubmitCode, onCancel)
            }
        }
    }
}

@Composable
private fun Credentials(
    state: SteamState,
    onSignIn: (String, String, Boolean) -> Unit,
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

    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text(stringResource(R.string.username)) },
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Next,
        ),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(stringResource(R.string.password)) },
        singleLine = true,
        enabled = !busy,
        visualTransformation =
        if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            ActionIcon(
                icon = if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                label = if (showPassword) R.string.hide_password else R.string.show_password,
                onClick = { showPassword = !showPassword },
            )
        },
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { submit() }),
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(rememberMe, enabled = !busy, role = Role.Checkbox) { rememberMe = it },
    ) {
        Checkbox(checked = rememberMe, onCheckedChange = null, enabled = !busy)
        Text(stringResource(R.string.remember_session), Modifier.padding(start = 12.dp))
    }
    state.signInError?.let { ErrorText(stringResource(signInErrorText(it))) }
    Button(
        onClick = submit,
        enabled = canSubmit,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(R.string.sign_in))
    }
    if (busy) {
        Progress(stringResource(R.string.status_signing_in))
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun SteamGuard(guard: GuardChallenge, onSubmitCode: (String) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf("") }
    val canSubmit = code.length >= 5 && !guard.checkingCode
    val submit = { if (canSubmit) onSubmitCode(code) }

    Text(stringResource(R.string.guard_title), style = MaterialTheme.typography.titleMedium)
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
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
    if (guard.codeType != null) {
        OutlinedTextField(
            value = code,
            onValueChange = { text -> code = text.filter(Char::isLetterOrDigit).uppercase().take(8) },
            label = { Text(stringResource(R.string.guard_code_label)) },
            singleLine = true,
            enabled = !guard.checkingCode,
            isError = guard.lastCodeWasWrong,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (guard.lastCodeWasWrong) ErrorText(stringResource(R.string.guard_wrong))
        Button(
            onClick = submit,
            enabled = canSubmit,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.guard_submit))
        }
    }
    if (guard.checkingCode) {
        Progress(stringResource(R.string.guard_checking))
    } else if (guard.canApproveInApp) {
        Progress(stringResource(R.string.guard_waiting))
    }
    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun ErrorText(text: String) = Text(
    text,
    color = MaterialTheme.colorScheme.error,
    style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun Progress(text: String) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

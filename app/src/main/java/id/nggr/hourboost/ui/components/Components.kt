package id.nggr.hourboost.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.Indicator
import id.nggr.hourboost.ui.theme.Palette
import id.nggr.hourboost.ui.theme.UbuntuMono

/** The building blocks of the terminal look. Everything except the status light is text. */

val Gutter = 12.dp
val LineHeight = 32.dp
val CommandGap = 10.dp

/** `[label]`, the only kind of button. */
@Composable
fun Command(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Palette.Accent,
) {
    Box(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = LineHeight)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            "[$label]",
            color = if (enabled) color else Palette.TextMuted.copy(alpha = 0.6f),
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** A mark such as `[x]`. Its meaning is announced by the row that contains it. */
@Composable
fun Mark(text: String, on: Boolean) = Text(
    text,
    color = if (on) Palette.Accent else Palette.TextMuted,
    fontFamily = UbuntuMono,
    maxLines = 1,
    modifier = Modifier.clearAndSetSemantics {},
)

/** A line that fills the width: the key at the left edge, the value at the right one. */
@Composable
fun Field(key: String, value: String, color: Color = Palette.Text) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(key, color = Palette.Accent, maxLines = 1)
        Text(
            value,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Running text with straight edges on both sides. Long words are hyphenated to keep gaps small. */
@Composable
fun Paragraph(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Palette.Text,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
) = Text(
    text,
    modifier.fillMaxWidth(),
    color = color,
    style = style.copy(
        textAlign = TextAlign.Justify,
        hyphens = Hyphens.Auto,
        lineBreak = LineBreak.Paragraph,
        localeList = LocaleList(LocalConfiguration.current.locales[0].toLanguageTag()),
    ),
)

/** Red, yellow or green, with the meaning spelled out for screen readers. */
@Composable
fun StatusLight(indicator: Indicator) {
    val meaning = stringResource(indicatorText(indicator))
    val color = when (indicator) {
        Indicator.STOPPED -> LightRed
        Indicator.WAITING -> LightYellow
        Indicator.RUNNING -> LightGreen
    }
    Box(
        Modifier
            .size(14.dp)
            .background(color, CircleShape)
            .border(1.dp, Palette.TextMuted, CircleShape)
            .semantics {
                contentDescription = meaning
                liveRegion = LiveRegionMode.Polite
            },
    )
}

private val LightRed = Color(0xFFDC2626)
private val LightYellow = Color(0xFFFACC15)
private val LightGreen = Color(0xFF16A34A)

/** Lets the user pick one of several values. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    current: T,
    label: @Composable (T) -> String,
    cancelLabel: String,
    onChoose: (T) -> Unit,
    onClose: () -> Unit,
    color: @Composable (T) -> Color = { Palette.Text },
) = TerminalDialog(
    title = title,
    onDismiss = onClose,
    actions = { Command(cancelLabel, onClose) },
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        options.forEach { option ->
            val chosen = option == current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(chosen, role = Role.RadioButton) {
                        onChoose(option)
                        onClose()
                    }
                    .heightIn(min = LineHeight),
            ) {
                Mark(if (chosen) "(*)" else "( )", chosen)
                Text(label(option), color = color(option))
            }
        }
    }
}

@Composable
fun statusColor(status: ConnectionStatus): Color = when (status) {
    ConnectionStatus.ONLINE -> Palette.Connected
    ConnectionStatus.OFFLINE, ConnectionStatus.SIGNED_OUT -> Palette.Error
    else -> Palette.Warning
}

/** An input line with a prompt in front of it. */
@Composable
fun Prompt(
    value: String,
    onValueChange: (String) -> Unit,
    prompt: String,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(Palette.Surface)
            .padding(horizontal = 8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.Text),
            cursorBrush = SolidColor(Palette.Accent),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = modifier.weight(1f).semantics { contentDescription = label },
            decorationBox = { input ->
                Row(
                    Modifier.heightIn(min = LineHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(prompt, color = Palette.Accent, modifier = Modifier.clearAndSetSemantics {})
                    Box {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                color = Palette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                        input()
                    }
                }
            },
        )
        trailing()
    }
}

/** `! message`, which stays until the user closes it. */
@Composable
fun Warning(text: String, dismissLabel: String, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("! $text", color = Palette.Warning, modifier = Modifier.weight(1f))
        Command(dismissLabel, onDismiss)
    }
}

@Composable
fun Rule() = HorizontalDivider(color = Palette.Elevated)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = Palette.Accent, fontWeight = FontWeight.Bold)

/** A bordered box with a title line and commands at the bottom. */
@Composable
fun TerminalDialog(
    title: String,
    onDismiss: () -> Unit,
    dismissible: Boolean = true,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissible),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Palette.Background)
                .border(1.dp, Palette.TextMuted)
                .padding(Gutter),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Heading("# $title")
            Box(Modifier.weight(1f, fill = false)) { content() }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CommandGap, Alignment.End),
                content = actions,
            )
        }
    }
}

package lo.cafe.winston.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.ui.components.GroupedDivider
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.components.GroupedSection
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.theme.WColors
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Building blocks shared by every settings screen: an iOS-like inset-grouped page, sections that insert their own
 * dividers, and the row types Winston's settings use (navigation, toggle, picker, slider, text field, action).
 */

/** iOS system colours used for the settings icon tiles (the Settings-app look). */
object TileColors {
    val Gray = WColors.Gray
    val Blue = WColors.Blue
    val Green = WColors.Green
    val Orange = WColors.Orange
    val Red = WColors.Red
    val Pink = WColors.Pink
    val Teal = WColors.Teal
    val Indigo = Color(0xFF5E5CE6)
    val Purple = Color(0xFFBF5AF2)
    val Yellow = Color(0xFFFFB800)
    val Brown = Color(0xFFA2845E)
}

/** Every settings change goes through here (DataStore-backed, applied app-wide immediately). */
fun updateSettings(transform: (AppSettings) -> AppSettings) = appContainer.settings.update(transform)

/** A settings screen: top bar, scrolling grouped content capped to a readable width on big screens. */
@Composable
fun SettingsPage(
    title: String,
    large: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ScreenScaffold(title = title, large = large, actions = actions) { padding ->
        SettingsColumn(padding, content = content)
    }
}

@Composable
fun SettingsColumn(padding: PaddingValues, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            // The keyboard padding leaves out what [padding] already covers (e.g. the navigation bar).
            .consumeWindowInsets(padding)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(top = 4.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), content = content)
    }
}

class SectionBuilder {
    internal val rows = mutableListOf<Pair<Any?, @Composable () -> Unit>>()

    /** Adds a row; give conditional rows a [key] so their state doesn't jump to a neighbour. */
    fun row(key: Any? = null, content: @Composable () -> Unit) {
        rows += key to content
    }
}

/** A [GroupedSection] whose rows are separated by hairline dividers. Renders nothing when it has no rows. */
@Composable
fun SettingsSection(
    title: String? = null,
    footer: String? = null,
    dividerIndent: Dp = 14.dp,
    build: SectionBuilder.() -> Unit,
) {
    val rows = SectionBuilder().apply(build).rows
    if (rows.isEmpty()) return
    GroupedSection(title = title, footer = footer) {
        rows.forEachIndexed { index, (rowKey, row) ->
            key(rowKey ?: index) {
                if (index > 0) GroupedDivider(dividerIndent)
                row()
            }
        }
    }
}

/** Divider indent for sections whose rows have icon tiles. */
val IconRowIndent = 54.dp

@Composable
fun NavRow(
    title: String,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    subtitle: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    GroupedRow(
        title = title,
        modifier = if (selected) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) else Modifier,
        subtitle = subtitle,
        icon = icon,
        iconTint = tint,
        showChevron = true,
        onClick = onClick,
    )
}

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    GroupedRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconTint = if (enabled) tint else tint.copy(alpha = 0.4f),
        titleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        onClick = if (enabled) ({ onChange(!checked) }) else null,
        trailing = { Switch(checked = checked, onCheckedChange = if (enabled) onChange else null, enabled = enabled) },
    )
}

/** A button-like row. [destructive] rows are red, like iOS. */
@Composable
fun ActionRow(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
    tint: Color = if (destructive) WColors.Red else MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val color = if (destructive) WColors.Red else MaterialTheme.colorScheme.primary
    GroupedRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconTint = if (enabled) tint else tint.copy(alpha = 0.4f),
        titleColor = if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        onClick = if (enabled) onClick else null,
        trailing = trailing,
    )
}

/** A read-only row with a value on the trailing side. */
@Composable
fun ValueRow(title: String, value: String, subtitle: String? = null, icon: ImageVector? = null, tint: Color = MaterialTheme.colorScheme.primary) {
    GroupedRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        iconTint = tint,
        trailing = { Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) },
    )
}

/** Port of the iOS `Picker` rows: the current value on the right, a menu of options on tap. */
@Composable
fun <T> ChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        GroupedRow(
            title = title,
            subtitle = subtitle,
            icon = icon,
            iconTint = tint,
            titleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            onClick = if (enabled) ({ expanded = true }) else null,
            trailing = { MenuValue(label(selected)) },
        )
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        onClick = {
                            expanded = false
                            if (option != selected) onSelect(option)
                        },
                        trailingIcon = if (option == selected) ({ Icon(Icons.Filled.Check, contentDescription = "Selected") }) else null,
                    )
                }
            }
        }
    }
}

/** The trailing "value + up/down chevrons" of a menu row. */
@Composable
fun MenuValue(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
    }
}

/**
 * Port of `LabeledSlider`: label and value on top, the slider with its bounds below. The slider keeps its own
 * value while dragging and only commits when released, so dragging doesn't rewrite the settings file every frame.
 */
@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onCommit: (Float) -> Unit,
    valueLabel: (Float) -> String = { formatSliderValue(it, step) },
    showBounds: Boolean = true,
    enabled: Boolean = true,
) {
    var local by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel(local), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showBounds) BoundLabel(formatSliderValue(range.start, step))
            Slider(
                value = local,
                onValueChange = { local = snapToStep(it, range, step) },
                onValueChangeFinished = { if (local != value) onCommit(local) },
                valueRange = range,
                enabled = enabled,
                modifier = Modifier.weight(1f),
            )
            if (showBounds) BoundLabel(formatSliderValue(range.endInclusive, step))
        }
    }
}

@Composable
private fun BoundLabel(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

fun snapToStep(value: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    if (step <= 0f) return value.coerceIn(range)
    val steps = ((value - range.start) / step).roundToInt()
    return (range.start + steps * step).coerceIn(range)
}

fun formatSliderValue(value: Float, step: Float): String =
    if (step >= 1f) value.roundToInt().toString() else String.format(Locale.US, "%.2f", value)

/** A borderless text field row for grouped sections. */
@Composable
fun TextFieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    monospace: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    autoCorrect: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, fontFamily = if (monospace) FontFamily.Monospace else null) } },
        singleLine = singleLine,
        minLines = minLines,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (monospace) FontFamily.Monospace else null),
        keyboardOptions = KeyboardOptions(capitalization = capitalization, autoCorrectEnabled = autoCorrect),
        trailingIcon = trailing,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    dismissLabel: String = "Cancel",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = message?.let { { Text(it) } },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = if (destructive) WColors.Red else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

/** Port of the iOS text alerts ("Enter a subreddit", rename…). */
@Composable
fun TextInputDialog(
    title: String,
    message: String?,
    initial: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    extraButton: Pair<String, () -> Unit>? = null,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message != null) Text(message)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm(text) }) { Text(confirmLabel, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            Row {
                if (extraButton != null) {
                    TextButton(onClick = { onDismiss(); extraButton.second() }) { Text(extraButton.first) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

// region clipboard

fun copyToClipboard(context: Context, text: String, label: String = "Winston"): Boolean {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ shows its own "Copied" confirmation.
    return Build.VERSION.SDK_INT < 33
}

fun readClipboard(context: Context): String? {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

// endregion

/**
 * Tiny Markdown renderer for the strings Winston ships with: `**bold**`, `*italic*` and `[label](url)`.
 */
fun simpleMarkdown(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end < 0) { append(text.substring(i)); i = text.length } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                }
            }
            text[i] == '*' -> {
                val end = text.indexOf('*', i + 1)
                if (end < 0) { append(text[i]); i++ } else {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                }
            }
            text[i] == '[' -> {
                val close = text.indexOf("](", i)
                val end = if (close > 0) text.indexOf(')', close) else -1
                if (close < 0 || end < 0) { append(text[i]); i++ } else {
                    val label = text.substring(i + 1, close)
                    val url = text.substring(close + 2, end)
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.None, fontWeight = FontWeight.Medium)))) {
                        append(label)
                    }
                    i = end + 1
                }
            }
            else -> { append(text[i]); i++ }
        }
    }
}

/** Markdown text in the app's link colour. */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
) {
    val link = MaterialTheme.colorScheme.primary
    val annotated = remember(text, link) { simpleMarkdown(text, link) }
    Text(annotated, modifier = modifier, style = style, color = color, textAlign = textAlign)
}

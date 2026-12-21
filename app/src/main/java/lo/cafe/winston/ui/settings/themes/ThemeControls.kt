package lo.cafe.winston.ui.settings.themes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.theme.Defaults
import lo.cafe.winston.data.theme.LineTheme
import lo.cafe.winston.data.theme.LineType
import lo.cafe.winston.data.theme.SchemeColor
import lo.cafe.winston.data.theme.ThemeBG
import lo.cafe.winston.data.theme.ThemeColor
import lo.cafe.winston.data.theme.ThemeFontWeight
import lo.cafe.winston.data.theme.ThemeForegroundBG
import lo.cafe.winston.data.theme.ThemeText
import lo.cafe.winston.data.theme.scheme
import lo.cafe.winston.ui.settings.ActionRow
import lo.cafe.winston.ui.settings.SectionBuilder
import lo.cafe.winston.ui.settings.ToggleRow
import lo.cafe.winston.ui.settings.formatSliderValue
import lo.cafe.winston.ui.settings.snapToStep
import lo.cafe.winston.ui.theme.parseHex
import lo.cafe.winston.ui.theme.toColor
import lo.cafe.winston.ui.theme.toFontWeight
import kotlin.math.roundToInt

/*
 * The theme editor's controls (port of `LabeledSlider`, `SchemesColorPicker`, `FontSelector`, `LineThemeEditor`,
 * `ThemeForegroundEdit` and `ThemeBGPicker`). Every property shows a reset button once it differs from the default
 * theme, which replaces the iOS long-press "Do you wanna reset this property?".
 */

/** iOS system colors and the default theme's colors, offered as quick picks. */
private val Swatches = listOf(
    "FF3B30", "FF9500", "FFCC00", "34C759", "4FFF85", "00C7BE", "30B0C7", "32ADE6", "0B84FE", "5856D6",
    "AF52DE", "FF2D55", "A2845E", "FFFFFF", "F2F2F7", "C6C6C8", "8E8E93", "3D3C41", "1C1C1E", "000000",
)

/** `defaultFancyDivider` from the iOS default theme. */
private val FancyDividerColor = scheme("FFFFFF", "1C1C1E", 0.5f)

// region small pieces

/** A color sample over a checkerboard, so transparency shows. */
@Composable
fun ColorSwatch(color: Color, size: Dp, modifier: Modifier = Modifier, selected: Boolean = false) {
    val ring = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier
    Box(
        modifier
            .size(size)
            .then(ring)
            .padding(if (selected) 3.dp else 0.dp)
            .clip(CircleShape)
            .background(Color.White)
            .drawBehind {
                val cell = 5.dp.toPx()
                val columns = (this.size.width / cell).toInt() + 1
                val rows = (this.size.height / cell).toInt() + 1
                for (x in 0 until columns) {
                    for (y in 0 until rows) {
                        if ((x + y) % 2 == 0) drawRect(Color(0xFFD0D0D0), Offset(x * cell, y * cell), Size(cell, cell))
                    }
                }
            }
            .background(color)
            .border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), CircleShape),
    )
}

@Composable
private fun ResetButton(visible: Boolean, onReset: () -> Unit) {
    if (visible) {
        IconButton(onClick = onReset, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.RestartAlt, contentDescription = "Reset to default", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    } else {
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
fun InfoRow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

// endregion

// region slider

/** Port of `LabeledSlider` with a resetter. Commits when released. */
@Composable
fun ThemeSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    default: Float?,
    step: Float = 1f,
    onCommit: (Float) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(formatSliderValue(local, step), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            ResetButton(default != null && local != default.coerceIn(range)) {
                if (default != null) {
                    local = default.coerceIn(range)
                    onCommit(default)
                }
            }
        }
        Slider(
            value = local,
            onValueChange = { local = snapToStep(it, range, step) },
            onValueChangeFinished = { if (local != value) onCommit(local) },
            valueRange = range,
            modifier = Modifier.padding(end = 8.dp),
        )
    }
}

fun SectionBuilder.sliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    default: Float?,
    step: Float = 1f,
    onCommit: (Float) -> Unit,
) = row(title) { ThemeSlider(title, value, range, default, step, onCommit) }

// endregion

// region colors

/** A hex color picker: hex field, opacity, quick swatches. */
@Composable
fun ColorPickerDialog(
    title: String,
    initial: ThemeColor,
    default: ThemeColor?,
    onConfirm: (ThemeColor) -> Unit,
    onDismiss: () -> Unit,
) {
    var hex by rememberSaveable { mutableStateOf(initial.hex.trim().removePrefix("#").uppercase().take(6)) }
    var alpha by rememberSaveable { mutableFloatStateOf(initial.alpha.coerceIn(0f, 1f)) }
    val valid = hex.length == 6
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ColorSwatch(if (valid) parseHex(hex, alpha) else Color.Transparent, 56.dp)
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { input ->
                            val clean = input.trim().removePrefix("#").uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(8)
                            if (clean.length == 8) {
                                // RRGGBBAA, like iOS reads 8-digit hex.
                                hex = clean.take(6)
                                alpha = clean.takeLast(2).toInt(16) / 255f
                            } else {
                                hex = clean
                            }
                        },
                        label = { Text("Hex") },
                        prefix = { Text("#") },
                        singleLine = true,
                        isError = !valid,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Opacity", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text("${(alpha * 100).roundToInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(value = alpha, onValueChange = { alpha = (it * 100).roundToInt() / 100f }, valueRange = 0f..1f)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Swatches.forEach { swatch ->
                        ColorSwatch(
                            parseHex(swatch),
                            34.dp,
                            selected = hex.equals(swatch, ignoreCase = true),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { hex = swatch }
                                .semantics { contentDescription = "#$swatch" },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(ThemeColor(hex, alpha)) }) { Text("Done") }
        },
        dismissButton = {
            Row {
                if (default != null) TextButton(onClick = { onConfirm(default) }) { Text("Default") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun SwatchButton(label: String, color: ThemeColor, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ColorSwatch(color.toColor(), 28.dp)
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                "#${color.hex.uppercase()}" + if (color.alpha < 0.995f) " · ${(color.alpha * 100).roundToInt()}%" else "",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Port of `SchemesColorPicker`: the light and dark variants side by side. */
@Composable
fun SchemeColorRow(title: String?, value: SchemeColor, default: SchemeColor, edit: Edit<SchemeColor>) {
    var editingDark by rememberSaveable { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            Text(title ?: "Color", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            ResetButton(value != default) { edit { default } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(end = 8.dp)) {
            SwatchButton("Light", value.light, Modifier.weight(1f)) { editingDark = false }
            SwatchButton("Dark", value.dark, Modifier.weight(1f)) { editingDark = true }
        }
    }
    editingDark?.let { dark ->
        ColorPickerDialog(
            title = "${title ?: "Color"} (${if (dark) "dark" else "light"})",
            initial = if (dark) value.dark else value.light,
            default = if (dark) default.dark else default.light,
            onConfirm = { color ->
                editingDark = null
                edit { if (dark) it.copy(dark = color) else it.copy(light = color) }
            },
            onDismiss = { editingDark = null },
        )
    }
}

/** A single color (the theme's icon background). */
@Composable
fun ThemeColorRow(title: String, value: ThemeColor, default: ThemeColor, onChange: (ThemeColor) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { editing = true }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text("#${value.hex.uppercase()}", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ColorSwatch(value.toColor(), 28.dp)
    }
    if (editing) {
        ColorPickerDialog(
            title = title,
            initial = value,
            default = default,
            onConfirm = {
                editing = false
                onChange(it)
            },
            onDismiss = { editing = false },
        )
    }
}

fun SectionBuilder.colorRow(title: String?, value: SchemeColor, default: SchemeColor, edit: Edit<SchemeColor>) =
    row(title ?: "color") { SchemeColorRow(title, value, default, edit) }

// endregion

// region options

/** A label with a few mutually exclusive options (port of `TagsOptions`). */
@Composable
fun <T> OptionRow(title: String, options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            options.forEachIndexed { index, (label, value) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    icon = {},
                ) { Text(label, maxLines = 1) }
            }
        }
    }
}

/** Port of the `FontSelector` weight swatches ("aA", light to bold). */
@Composable
fun WeightPicker(value: ThemeFontWeight, default: ThemeFontWeight, onChange: (ThemeFontWeight) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ThemeFontWeight.entries.forEach { weight ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (weight == value) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f) else Color.Transparent)
                    .clickable { onChange(weight) }
                    .semantics { contentDescription = weight.name },
                contentAlignment = Alignment.Center,
            ) {
                Text("aA", fontSize = 20.sp, fontWeight = weight.toFontWeight())
            }
        }
        ResetButton(value != default) { onChange(default) }
    }
}

// endregion

// region compound editors

/** Port of `FontSelector`: size, weight and (optionally) color. */
fun SectionBuilder.fontRows(value: ThemeText, default: ThemeText, showColor: Boolean = true, edit: Edit<ThemeText>) {
    sliderRow("Size", value.size, 6f..32f, default.size) { size -> edit { it.copy(size = size) } }
    row("weight") { WeightPicker(value.weight, default.weight) { weight -> edit { it.copy(weight = weight) } } }
    if (showColor) colorRow("Color", value.color, default.color, edit.focus({ it.color }) { t, c -> t.copy(color = c) })
}

/** Port of `LineThemeEditor`. Choosing "Fancy" switches to the fancy divider's color, like iOS. */
fun SectionBuilder.lineRows(value: LineTheme, default: LineTheme, edit: Edit<LineTheme>) {
    colorRow("Color", value.color, default.color, edit.focus({ it.color }) { t, c -> t.copy(color = c) })
    if (default.style != null) {
        row("style") {
            OptionRow(
                "Style",
                listOf("Fancy" to LineType.Fancy, "Line" to LineType.Line, "None" to LineType.No),
                value.style ?: LineType.No,
            ) { style ->
                edit { line ->
                    if (style == LineType.Fancy && line.style != LineType.Fancy) line.copy(style = style, color = FancyDividerColor)
                    else line.copy(style = style)
                }
            }
        }
        if (value.style == LineType.Fancy) {
            sliderRow("Thickness", value.thickness, 1f..24f, default.thickness) { thickness -> edit { it.copy(thickness = thickness) } }
        }
    }
}

/** Port of `ThemeForegroundEdit`. */
fun SectionBuilder.foregroundRows(value: ThemeForegroundBG, default: ThemeForegroundBG, edit: Edit<ThemeForegroundBG>) {
    row("blur") { ToggleRow("Blur background", value.blurry) { blurry -> edit { it.copy(blurry = blurry) } } }
    colorRow("Background color", value.color, default.color, edit.focus({ it.color }) { t, c -> t.copy(color = c) })
}

/**
 * Port of `ThemeBGPicker`. Image backgrounds (from iOS themes) are kept in the theme but Android draws a plain
 * color instead, so only colors can be picked here.
 */
fun SectionBuilder.bgRows(value: ThemeBG, default: ThemeBG, edit: Edit<ThemeBG>) {
    val fallback = (default as? ThemeBG.Color)?.color ?: Defaults.defaultBG
    when (value) {
        is ThemeBG.Color -> colorRow("Background color", value.color, fallback) { transform ->
            edit { bg -> ThemeBG.Color(transform((bg as? ThemeBG.Color)?.color ?: fallback)) }
        }
        is ThemeBG.Img -> {
            row("bg-img") {
                InfoRow("This background is an image (from Winston for iOS). Android can't show image backgrounds yet, so a plain color is used instead.")
            }
            row("bg-to-color") {
                ActionRow("Use a color background", icon = Icons.Filled.FormatColorFill) { edit { ThemeBG.Color(fallback) } }
            }
        }
    }
}

// endregion

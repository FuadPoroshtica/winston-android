package lo.cafe.winston.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DevicesFold
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lo.cafe.winston.data.settings.AdaptiveSettings
import lo.cafe.winston.data.settings.FeedLayout
import lo.cafe.winston.data.settings.PaneMode
import lo.cafe.winston.ui.adaptive.LocalWindowState
import lo.cafe.winston.ui.adaptive.Posture
import lo.cafe.winston.ui.adaptive.SizeClass
import lo.cafe.winston.ui.theme.LocalAppSettings
import kotlin.math.roundToInt

/** Android-only: two panes, feed grid and foldable postures. */
@Composable
fun AdaptivePanel() {
    val adaptive = LocalAppSettings.current.adaptive
    fun update(transform: (AdaptiveSettings) -> AdaptiveSettings) = updateSettings { it.copy(adaptive = transform(it.adaptive)) }

    SettingsPage("Foldables & large screens") {
        SettingsSection(
            title = "Two panes",
            footer = "With two panes, what you open (a post, a settings page…) shows next to the list you opened it from.",
        ) {
            PaneMode.entries.forEach { mode ->
                row(key = mode) {
                    RadioRow(mode.label, mode.description, selected = adaptive.paneMode == mode) { update { it.copy(paneMode = mode) } }
                }
            }
        }

        SettingsSection(title = "Feed layout", footer = "Grid shows posts side by side when there's room. Automatic picks it on wide windows.") {
            row {
                ChoiceRow(
                    title = "Layout",
                    options = FeedLayout.entries,
                    selected = adaptive.feedLayout,
                    label = { it.label },
                    onSelect = { v -> update { it.copy(feedLayout = v) } },
                )
            }
        }

        SettingsSection(title = "Foldables", dividerIndent = IconRowIndent) {
            row {
                ToggleRow(
                    title = "Tabletop layouts",
                    checked = adaptive.tabletopMode,
                    subtitle = "When the device is half-open like a laptop, media stays above the fold and controls go below it",
                    icon = Icons.Filled.Laptop,
                    tint = TileColors.Orange,
                ) { v -> update { it.copy(tabletopMode = v) } }
            }
            row {
                ToggleRow(
                    title = "Avoid the hinge",
                    checked = adaptive.avoidHinge,
                    subtitle = "Split the two panes exactly at the fold so nothing sits on the crease",
                    icon = Icons.Filled.DevicesFold,
                    tint = TileColors.Indigo,
                ) { v -> update { it.copy(avoidHinge = v) } }
            }
        }

        WindowInfoSection()
    }
}

@Composable
private fun RadioRow(title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** What the app currently sees, handy when checking how a foldable is detected. */
@Composable
private fun WindowInfoSection() {
    val window = LocalWindowState.current
    val hinge = window.hinge
    val hingeText = when {
        hinge == null -> "None"
        hinge.isVertical -> if (hinge.isHalfOpened) "Vertical, half-open" else "Vertical"
        else -> if (hinge.isHalfOpened) "Horizontal, half-open" else "Horizontal"
    }
    val posture = when (window.posture) {
        Posture.Flat -> "Flat"
        Posture.Tabletop -> "Tabletop"
        Posture.Book -> "Book"
    }
    val width = when (window.widthClass) {
        SizeClass.Compact -> "Compact"
        SizeClass.Medium -> "Medium"
        SizeClass.Expanded -> "Expanded"
    }
    SettingsSection(title = "This window") {
        row { ValueRow("Size", "${window.width.value.roundToInt()} × ${window.height.value.roundToInt()} dp") }
        row { ValueRow("Width class", width) }
        row { ValueRow("Posture", posture) }
        row { ValueRow("Fold", hingeText) }
    }
}

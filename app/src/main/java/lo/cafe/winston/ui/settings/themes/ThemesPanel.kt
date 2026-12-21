package lo.cafe.winston.ui.settings.themes

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.theme.WinstonTheme
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalBackEntry
import lo.cafe.winston.ui.nav.LocalNavigator
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.ActionRow
import lo.cafe.winston.ui.settings.ConfirmDialog
import lo.cafe.winston.ui.settings.IconRowIndent
import lo.cafe.winston.ui.settings.SettingsColumn
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.SettingsSection
import lo.cafe.winston.ui.settings.TextInputDialog
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.WColors

/** Port of `ThemesPanel`: the default theme, the user's themes and theme import. */
@Composable
fun ThemesPanel() {
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val settings = LocalAppSettings.current
    val presets = settings.themes.themesPresets.filter { !it.isDefault }
    val selectedId = settings.selectedTheme.id
    val openId = (LocalPaneInfo.current.child as? Dest.SettingsPanel)
        ?.takeIf { it.panel == SettingsPanels.THEME_EDITOR || it.panel == SettingsPanels.THEME_SECTION }
        ?.arg?.substringBefore('/')
    val export = rememberThemeExporter()
    val exportJson = rememberThemeExporter(asJson = true)
    val import = rememberThemeImporter()

    ScreenScaffold(
        title = "Themes",
        large = true,
        actions = {
            IconButton(onClick = {
                ThemePresets.add(WinstonTheme.Default.duplicate())
                appUi.message("New theme added")
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Duplicate the default theme")
            }
        },
    ) { padding ->
        SettingsColumn(padding) {
            SettingsSection(dividerIndent = 78.dp) {
                row(WinstonTheme.DEFAULT_ID) {
                    ThemeRow(
                        theme = WinstonTheme.Default,
                        selected = selectedId == WinstonTheme.DEFAULT_ID,
                        highlighted = false,
                        onOpen = null,
                        onExport = { export(WinstonTheme.Default) },
                        onExportJson = { exportJson(WinstonTheme.Default) },
                    )
                }
                presets.forEach { theme ->
                    row(theme.id) {
                        ThemeRow(
                            theme = theme,
                            selected = selectedId == theme.id,
                            highlighted = openId == theme.id,
                            onOpen = { nav.push(Dest.SettingsPanel(SettingsPanels.THEME_EDITOR, theme.id)) },
                            onExport = { export(theme) },
                            onExportJson = { exportJson(theme) },
                        )
                    }
                }
            }
            SettingsSection(dividerIndent = IconRowIndent) {
                row { ActionRow("Import theme", icon = Icons.Filled.FolderZip, onClick = import) }
            }
            if (presets.isEmpty()) {
                Text(
                    "Start by duplicating the\ndefault theme by tapping +",
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp).alpha(0.35f),
                )
            }
        }
    }
}

/** Port of `ThemeNavLink`, with its context menu behind the overflow button (or a long press). */
@Composable
private fun ThemeRow(
    theme: WinstonTheme,
    selected: Boolean,
    highlighted: Boolean,
    onOpen: (() -> Unit)?,
    onExport: () -> Unit,
    onExportJson: () -> Unit,
) {
    val appUi = LocalAppUi.current
    val navigator = LocalNavigator.current
    val entry = LocalBackEntry.current
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (highlighted) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) else Modifier)
            .combinedClickable(onClick = { onOpen?.invoke() ?: run { menu = true } }, onLongClick = { menu = true })
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ThemeTile(theme)
        Column(Modifier.weight(1f)) {
            Text(theme.metadata.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (theme.metadata.author.isNotBlank()) {
                Text(
                    "by ${theme.metadata.author}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(
            checked = selected,
            onCheckedChange = { on ->
                when {
                    on -> ThemePresets.select(theme.id)
                    !theme.isDefault -> ThemePresets.select(WinstonTheme.DEFAULT_ID)
                }
            },
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                    onClick = {
                        menu = false
                        ThemePresets.add(theme.duplicate())
                        appUi.message("Theme duplicated")
                    },
                )
                if (!theme.isDefault) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                        onClick = {
                            menu = false
                            renaming = true
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Export") },
                    leadingIcon = { Icon(Icons.Filled.IosShare, contentDescription = null) },
                    onClick = {
                        menu = false
                        onExport()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Export as JSON") },
                    leadingIcon = { Icon(Icons.Filled.DataObject, contentDescription = null) },
                    onClick = {
                        menu = false
                        onExportJson()
                    },
                )
                if (!theme.isDefault) {
                    DropdownMenuItem(
                        text = { Text("Delete", color = WColors.Red) },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = WColors.Red) },
                        onClick = {
                            menu = false
                            confirmDelete = true
                        },
                    )
                }
            }
        }
    }
    if (renaming) {
        TextInputDialog(
            title = "Rename theme",
            message = null,
            initial = theme.metadata.name,
            placeholder = "Theme name",
            confirmLabel = "Save",
            onConfirm = { name ->
                renaming = false
                if (name.isNotBlank()) ThemePresets.update(theme.id) { it.copy(metadata = it.metadata.copy(name = name.trim())) }
            },
            onDismiss = { renaming = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete \"${theme.metadata.name}\"?",
            message = if (selected) "It's the theme in use, so Winston will go back to the default theme." else null,
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                // On two panes, close its editor next to the list.
                if (highlighted && entry != null) {
                    val stack = navigator.stack(entry.tab)
                    stack.getOrNull(stack.indexOfFirst { it.key == entry.key } + 1)?.let { navigator.backFrom(it) }
                }
                ThemePresets.delete(theme.id)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

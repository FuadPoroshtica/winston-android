package lo.cafe.winston.ui.settings.themes

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import lo.cafe.winston.data.settings.SettingsRepository
import lo.cafe.winston.data.theme.BadgeTheme
import lo.cafe.winston.data.theme.PlaceholderImgType
import lo.cafe.winston.data.theme.ThemeText
import lo.cafe.winston.data.theme.UnseenType
import lo.cafe.winston.data.theme.WinstonTheme
import lo.cafe.winston.data.theme.scheme
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.ActionRow
import lo.cafe.winston.ui.settings.ConfirmDialog
import lo.cafe.winston.ui.settings.IconRowIndent
import lo.cafe.winston.ui.settings.NavRow
import lo.cafe.winston.ui.settings.SettingsPage
import lo.cafe.winston.ui.settings.SettingsPanels
import lo.cafe.winston.ui.settings.SettingsSection
import lo.cafe.winston.ui.settings.TextFieldRow
import lo.cafe.winston.ui.settings.TileColors
import lo.cafe.winston.ui.settings.ToggleRow
import lo.cafe.winston.ui.theme.LocalAppSettings
import lo.cafe.winston.ui.theme.toColor

/*
 * Port of `ThemeEditPanel` and its theming categories. Edits are saved as they happen (so the app re-themes live
 * when the theme is in use); "Discard changes" restores the theme as it was when the editor opened, which replaces
 * the iOS Cancel/Save draft.
 */

private val D = WinstonTheme.Default
private val DefaultUnseenDot = scheme("4FFF85")

private enum class ThemeSection(val id: String, val title: String, val icon: ImageVector, val tint: Color) {
    General("general", "General", Icons.Filled.Brush, TileColors.Blue),
    Lists("lists", "Common lists", Icons.AutoMirrored.Filled.List, TileColors.Gray),
    Feed("feed", "Posts feed", Icons.Filled.ViewAgenda, TileColors.Orange),
    Links("links", "Posts links", Icons.Filled.TouchApp, TileColors.Green),
    Post("post", "Post page", Icons.Filled.Description, TileColors.Purple),
    Comments("comments", "Comments", Icons.Filled.ChatBubble, TileColors.Teal),
    ;

    /** Puts this page's values back to the default theme's. */
    fun reset(theme: WinstonTheme): WinstonTheme = when (this) {
        General -> theme.copy(general = D.general)
        Lists -> theme.copy(lists = D.lists)
        Feed -> theme.copy(postLinks = D.postLinks.copy(theme = theme.postLinks.theme))
        Links -> theme.copy(postLinks = theme.postLinks.copy(theme = D.postLinks.theme))
        Post -> theme.copy(posts = D.posts)
        Comments -> theme.copy(comments = D.comments)
    }
}

@Composable
private fun MissingTheme() {
    val nav = rememberNav()
    ScreenScaffold(title = "Theme") { padding ->
        EmptyState(
            title = "Theme not found",
            message = "This theme doesn't exist anymore.",
            modifier = Modifier.padding(padding),
            action = { Button(onClick = { nav.back() }) { Text("Go back") } },
        )
    }
}

/** [arg] is the theme id. The default theme can't be edited (duplicate it first), like on iOS. */
@Composable
fun ThemeEditorScreen(arg: String?) {
    val settings = LocalAppSettings.current
    val theme = settings.themes.themesPresets.firstOrNull { it.id == arg && !it.isDefault }
    if (theme == null) MissingTheme() else ThemeEditor(theme)
}

@Composable
private fun ThemeEditor(theme: WinstonTheme) {
    val nav = rememberNav()
    val appUi = LocalAppUi.current
    val settings = LocalAppSettings.current
    val export = rememberThemeExporter()
    val edit = remember(theme.id) { ThemePresets.edit(theme.id) }
    val editMeta = remember(edit) { edit.focus({ it.metadata }) { t, m -> t.copy(metadata = m) } }
    val snapshot = rememberSaveable(theme.id) { SettingsRepository.json.encodeToString(WinstonTheme.serializer(), theme) }
    val original = remember(snapshot) { runCatching { SettingsRepository.json.decodeFromString(WinstonTheme.serializer(), snapshot) }.getOrNull() }
    val changed = original != null && original != theme
    var revision by rememberSaveable { mutableIntStateOf(0) }
    var pickingIcon by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val open = (LocalPaneInfo.current.child as? Dest.SettingsPanel)?.takeIf { it.panel == SettingsPanels.THEME_SECTION }?.arg
    val inUse = settings.selectedTheme.id == theme.id

    SettingsPage(
        title = theme.metadata.name.ifBlank { "Untitled" },
        actions = {
            IconButton(onClick = { export(theme) }) { Icon(Icons.Filled.IosShare, contentDescription = "Export theme") }
        },
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            ThemeTile(theme, size = 96.dp, corner = 32.dp)
        }
        SettingsSection(footer = if (inUse) "Changes show up right away." else "Use it to see your changes as you make them.") {
            row { ToggleRow("Use this theme", inUse) { on -> ThemePresets.select(if (on) theme.id else WinstonTheme.DEFAULT_ID) } }
        }
        SettingsSection(title = "Theming", dividerIndent = IconRowIndent) {
            ThemeSection.entries.forEach { section ->
                val target = "${theme.id}/${section.id}"
                row(section.id) {
                    NavRow(section.title, icon = section.icon, tint = section.tint, selected = open == target) {
                        nav.push(Dest.SettingsPanel(SettingsPanels.THEME_SECTION, target))
                    }
                }
            }
        }
        SettingsSection(title = "Metadatas") {
            row("icon") { IconRow(theme) { pickingIcon = true } }
            row("color") {
                ThemeColorRow("Icon background color", theme.metadata.color, D.metadata.color) { color -> editMeta { it.copy(color = color) } }
            }
            row("name-$revision") { MetaField("Name", theme.metadata.name) { v -> editMeta { it.copy(name = v) } } }
            row("author-$revision") { MetaField("Author", theme.metadata.author) { v -> editMeta { it.copy(author = v) } } }
            row("description-$revision") {
                MetaField("Description", theme.metadata.description, singleLine = false) { v -> editMeta { it.copy(description = v) } }
            }
        }
        SettingsSection(dividerIndent = IconRowIndent) {
            row { ActionRow("Discard changes", icon = Icons.AutoMirrored.Filled.Undo, destructive = true, enabled = changed) { confirmDiscard = true } }
            row {
                ActionRow("Duplicate theme", icon = Icons.Filled.ContentCopy) {
                    ThemePresets.add(theme.duplicate())
                    appUi.message("Theme duplicated")
                }
            }
            row { ActionRow("Delete theme", icon = Icons.Filled.Delete, destructive = true) { confirmDelete = true } }
        }
    }

    if (pickingIcon) {
        IconPickerDialog(
            selected = theme.metadata.icon,
            tint = theme.metadata.color.toColor(),
            onPick = { icon ->
                pickingIcon = false
                editMeta { it.copy(icon = icon) }
            },
            onDismiss = { pickingIcon = false },
        )
    }
    if (confirmDiscard && original != null) {
        ConfirmDialog(
            title = "Discard changes?",
            message = "\"${original.metadata.name}\" goes back to how it was when you opened it.",
            confirmLabel = "Discard",
            onConfirm = {
                confirmDiscard = false
                edit { original }
                revision++
            },
            onDismiss = { confirmDiscard = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete \"${theme.metadata.name}\"?",
            message = if (inUse) "It's the theme in use, so Winston will go back to the default theme." else null,
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                nav.back()
                ThemePresets.delete(theme.id)
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun MetaField(label: String, value: String, singleLine: Boolean = true, onChange: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value) }
    TextFieldRow(
        label = label,
        value = text,
        onValueChange = {
            text = it
            onChange(it)
        },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 4,
        capitalization = KeyboardCapitalization.Sentences,
        autoCorrect = !singleLine,
    )
}

@Composable
private fun IconRow(theme: WinstonTheme, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Icon", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(ThemeIcons.vector(theme.metadata.icon), contentDescription = theme.metadata.icon, tint = theme.metadata.color.toColor())
    }
}

/** Replaces the iOS SF Symbols picker with the symbols Android can draw. */
@Composable
private fun IconPickerDialog(selected: String, tint: Color, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Icon") },
        text = {
            FlowRow(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ThemeIcons.all.forEach { (name, vector) ->
                    val isSelected = name == selected
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) tint else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                            .clickable { onPick(name) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(vector, contentDescription = name, tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One theming category. [arg] is "<theme id>/<category id>". */
@Composable
fun ThemeSectionScreen(arg: String?) {
    val settings = LocalAppSettings.current
    val id = arg?.substringBeforeLast('/')
    val section = ThemeSection.entries.firstOrNull { it.id == arg?.substringAfterLast('/') }
    val theme = settings.themes.themesPresets.firstOrNull { it.id == id && !it.isDefault }
    if (theme == null || section == null) {
        MissingTheme()
        return
    }
    val edit = remember(theme.id) { ThemePresets.edit(theme.id) }
    var confirmReset by remember { mutableStateOf(false) }
    val inUse = settings.selectedTheme.id == theme.id

    SettingsPage(section.title) {
        if (!inUse) {
            SettingsSection(footer = "\"${theme.metadata.name}\" isn't the theme in use, so the app doesn't show these changes yet.") {
                row { ActionRow("Use this theme", icon = Icons.Filled.Visibility) { ThemePresets.select(theme.id) } }
            }
        }
        when (section) {
            ThemeSection.General -> GeneralEditor(theme, edit, dynamicAccent = settings.appearance.dynamicAccent && Build.VERSION.SDK_INT >= 31)
            ThemeSection.Lists -> ListsEditor(theme, edit)
            ThemeSection.Feed -> FeedEditor(theme, edit)
            ThemeSection.Links -> LinksEditor(theme, edit)
            ThemeSection.Post -> PostPageEditor(theme, edit)
            ThemeSection.Comments -> CommentsEditor(theme, edit)
        }
        SettingsSection {
            row { ActionRow("Reset ${section.title.lowercase()} to default", icon = Icons.Filled.RestartAlt, destructive = true) { confirmReset = true } }
        }
    }
    if (confirmReset) {
        ConfirmDialog(
            title = "Reset ${section.title.lowercase()}?",
            message = "Everything on this page goes back to the default theme's values.",
            confirmLabel = "Reset",
            onConfirm = {
                confirmReset = false
                edit { section.reset(it) }
            },
            onDismiss = { confirmReset = false },
        )
    }
}

@Composable
private fun CategoryTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = index == selected,
                onClick = { onSelect(index) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
            ) { Text(label) }
        }
    }
}

// region categories

/** Port of `GeneralThemingPanel` (with "Modal panels" bound to `modalsBG`, which iOS gets wrong). */
@Composable
private fun GeneralEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>, dynamicAccent: Boolean) {
    val g = theme.general
    val def = D.general
    val editG = edit.focus({ it.general }) { t, v -> t.copy(general = v) }
    SettingsSection(
        title = "General",
        footer = if (dynamicAccent) "\"Material You accent\" is on in Appearance, so the system accent color is used instead." else null,
    ) {
        colorRow("Accent color", g.accentColor, def.accentColor, editG.focus({ it.accentColor }) { t, v -> t.copy(accentColor = v) })
    }
    SettingsSection(title = "Navigation bar", footer = "The app's top bars.") {
        foregroundRows(g.navPanelBG, def.navPanelBG, editG.focus({ it.navPanelBG }) { t, v -> t.copy(navPanelBG = v) })
    }
    SettingsSection(title = "Tab bar", footer = "The app's bottom bar.") {
        foregroundRows(g.tabBarBG, def.tabBarBG, editG.focus({ it.tabBarBG }) { t, v -> t.copy(tabBarBG = v) })
    }
    SettingsSection(title = "Floating panels", footer = "Like the new post button and the floating actions above post pages.") {
        foregroundRows(g.floatingPanelsBG, def.floatingPanelsBG, editG.focus({ it.floatingPanelsBG }) { t, v -> t.copy(floatingPanelsBG = v) })
    }
    SettingsSection(title = "Modal panels", footer = "Like new post and new comment modals.") {
        foregroundRows(g.modalsBG, def.modalsBG, editG.focus({ it.modalsBG }) { t, v -> t.copy(modalsBG = v) })
    }
}

/** Port of `CommonListsThemingPanel`. */
@Composable
private fun ListsEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>) {
    val l = theme.lists
    val def = D.lists
    val editL = edit.focus({ it.lists }) { t, v -> t.copy(lists = v) }
    SettingsSection(title = "Background", footer = "The screen's background, not the list rows.") {
        bgRows(l.bg, def.bg, editL.focus({ it.bg }) { t, v -> t.copy(bg = v) })
    }
    SettingsSection(title = "Foreground color", footer = "The list rows background.") {
        foregroundRows(l.foreground, def.foreground, editL.focus({ it.foreground }) { t, v -> t.copy(foreground = v) })
    }
    SettingsSection(title = "Divider") {
        colorRow("Color", l.dividersColors, def.dividersColors, editL.focus({ it.dividersColors }) { t, v -> t.copy(dividersColors = v) })
    }
}

/** Port of `FeedThemingPanel`. */
@Composable
private fun FeedEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>) {
    val p = theme.postLinks
    val def = D.postLinks
    val editP = edit.focus({ it.postLinks }) { t, v -> t.copy(postLinks = v) }
    SettingsSection(title = "General") {
        sliderRow("Posts spacing", p.spacing, 0f..56f, def.spacing) { v -> editP { it.copy(spacing = v) } }
        bgRows(p.bg, def.bg, editP.focus({ it.bg }) { t, v -> t.copy(bg = v) })
    }
    SettingsSection(title = "Filters") {
        row("sticky") { ToggleRow("Sticky", p.stickyFilters) { v -> editP { it.copy(stickyFilters = v) } } }
        fontRows(p.filterText, def.filterText, showColor = false, edit = editP.focus({ it.filterText }) { t, v -> t.copy(filterText = v) })
        sliderRow("Horizontal Spacing", p.filterPadding.horizontal, 0f..24f, def.filterPadding.horizontal) { v ->
            editP { it.copy(filterPadding = it.filterPadding.copy(horizontal = v)) }
        }
        sliderRow("Vertical padding", p.filterPadding.vertical, 0f..24f, def.filterPadding.vertical) { v ->
            editP { it.copy(filterPadding = it.filterPadding.copy(vertical = v)) }
        }
        sliderRow("Opacity", p.filterOpacity, 0f..1f, def.filterOpacity, step = 0.05f) { v -> editP { it.copy(filterOpacity = v) } }
    }
    SettingsSection(title = "Divider") {
        lineRows(p.divider, def.divider, editP.focus({ it.divider }) { t, v -> t.copy(divider = v) })
    }
}

/** Port of `PostLinkThemingPanel` (card / texts / badge). */
@Composable
private fun LinksEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val c = theme.postLinks.theme
    val def = D.postLinks.theme
    val editC = edit.focus({ it.postLinks }) { t, v -> t.copy(postLinks = v) }.focus({ it.theme }) { t, v -> t.copy(theme = v) }
    CategoryTabs(listOf("Card", "Texts", "Badge"), tab) { tab = it }
    when (tab) {
        0 -> {
            SettingsSection(title = "Spacing") {
                sliderRow("Inner horizontal padding", c.innerPadding.horizontal, 0f..64f, def.innerPadding.horizontal) { v ->
                    editC { it.copy(innerPadding = it.innerPadding.copy(horizontal = v)) }
                }
                sliderRow("Inner vertical padding", c.innerPadding.vertical, 0f..64f, def.innerPadding.vertical) { v ->
                    editC { it.copy(innerPadding = it.innerPadding.copy(vertical = v)) }
                }
                sliderRow("Outer horizontal padding", c.outerHPadding, 0f..64f, def.outerHPadding) { v -> editC { it.copy(outerHPadding = v) } }
                sliderRow("Elements distance", c.verticalElementsSpacing, 0f..64f, def.verticalElementsSpacing) { v ->
                    editC { it.copy(verticalElementsSpacing = v) }
                }
            }
            SettingsSection(title = "Media") {
                sliderRow("Media corner radius", c.mediaCornerRadius, 0f..64f, def.mediaCornerRadius) { v -> editC { it.copy(mediaCornerRadius = v) } }
                row("placeholder") {
                    OptionRow(
                        "Placeholder image",
                        listOf("Winston" to PlaceholderImgType.Winston, "Icon" to PlaceholderImgType.Icon),
                        c.compactSelftextPostLinkPlaceholderImg.type,
                    ) { type -> editC { it.copy(compactSelftextPostLinkPlaceholderImg = it.compactSelftextPostLinkPlaceholderImg.copy(type = type)) } }
                }
                colorRow(
                    "Placeholder color",
                    c.compactSelftextPostLinkPlaceholderImg.color,
                    def.compactSelftextPostLinkPlaceholderImg.color,
                    editC.focus({ it.compactSelftextPostLinkPlaceholderImg.color }) { t, v ->
                        t.copy(compactSelftextPostLinkPlaceholderImg = t.compactSelftextPostLinkPlaceholderImg.copy(color = v))
                    },
                )
            }
            SettingsSection(title = "Card") {
                sliderRow("Corner radius", c.cornerRadius, 0f..64f, def.cornerRadius) { v -> editC { it.copy(cornerRadius = v) } }
                foregroundRows(c.bg, def.bg, editC.focus({ it.bg }) { t, v -> t.copy(bg = v) })
                row("divider") { ToggleRow("Show divider", c.showDivider) { v -> editC { it.copy(showDivider = v) } } }
                row("unseen") {
                    OptionRow("Unseen type", listOf("Dot" to true, "Fade" to false), c.unseenType is UnseenType.Dot) { dot ->
                        editC { link ->
                            link.copy(unseenType = if (dot) link.unseenType as? UnseenType.Dot ?: UnseenType.Dot(DefaultUnseenDot) else UnseenType.Fade)
                        }
                    }
                }
                when (val unseen = c.unseenType) {
                    is UnseenType.Dot -> colorRow("Dot color", unseen.color, DefaultUnseenDot) { transform ->
                        editC { link -> link.copy(unseenType = UnseenType.Dot(transform((link.unseenType as? UnseenType.Dot)?.color ?: DefaultUnseenDot))) }
                    }
                    UnseenType.Fade -> sliderRow("Fade Opacity", c.unseenFadeOpacity, 0f..1f, def.unseenFadeOpacity, step = 0.01f) { v ->
                        editC { it.copy(unseenFadeOpacity = v) }
                    }
                }
            }
            SettingsSection(title = "Sticky posts") {
                lineRows(c.stickyPostBorderColor, def.stickyPostBorderColor, editC.focus({ it.stickyPostBorderColor }) { t, v -> t.copy(stickyPostBorderColor = v) })
            }
        }
        1 -> TextsEditor(
            title = c.titleText,
            titleDefault = def.titleText,
            editTitle = editC.focus({ it.titleText }) { t, v -> t.copy(titleText = v) },
            body = c.bodyText,
            bodyDefault = def.bodyText,
            editBody = editC.focus({ it.bodyText }) { t, v -> t.copy(bodyText = v) },
            lineSpacing = c.linespacing,
            lineSpacingDefault = def.linespacing,
        ) { v -> editC { it.copy(linespacing = v) } }
        else -> BadgeEditor(c.badge, def.badge, showSub = true, edit = editC.focus({ it.badge }) { t, v -> t.copy(badge = v) })
    }
}

/** Port of `PostThemingPanel` (page / texts / badge). */
@Composable
private fun PostPageEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val p = theme.posts
    val def = D.posts
    val editP = edit.focus({ it.posts }) { t, v -> t.copy(posts = v) }
    CategoryTabs(listOf("Page", "Texts", "Badge"), tab) { tab = it }
    when (tab) {
        0 -> SettingsSection(title = "Page") {
            sliderRow("Elements spacing", p.spacing, 0f..64f, def.spacing) { v -> editP { it.copy(spacing = v) } }
            bgRows(p.bg, def.bg, editP.focus({ it.bg }) { t, v -> t.copy(bg = v) })
            sliderRow("Horizontal padding", p.padding.horizontal, 0f..64f, def.padding.horizontal) { v ->
                editP { it.copy(padding = it.padding.copy(horizontal = v)) }
            }
            sliderRow("Vertical padding", p.padding.vertical, 0f..64f, def.padding.vertical) { v ->
                editP { it.copy(padding = it.padding.copy(vertical = v)) }
            }
            row("pill") { ToggleRow("Inline upvote toolbar", p.inlineFloatingPill) { v -> editP { it.copy(inlineFloatingPill = v) } } }
        }
        1 -> TextsEditor(
            title = p.titleText,
            titleDefault = def.titleText,
            editTitle = editP.focus({ it.titleText }) { t, v -> t.copy(titleText = v) },
            body = p.bodyText,
            bodyDefault = def.bodyText,
            editBody = editP.focus({ it.bodyText }) { t, v -> t.copy(bodyText = v) },
            lineSpacing = p.linespacing,
            lineSpacingDefault = def.linespacing,
        ) { v -> editP { it.copy(linespacing = v) } }
        else -> BadgeEditor(p.badge, def.badge, showSub = true, edit = editP.focus({ it.badge }) { t, v -> t.copy(badge = v) })
    }
}

/** Port of `CommentsThemingPanel` (general / badge), with the Load More resetters fixed. */
@Composable
private fun CommentsEditor(theme: WinstonTheme, edit: Edit<WinstonTheme>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val section = theme.comments
    val c = section.theme
    val defSection = D.comments
    val def = defSection.theme
    val editS = edit.focus({ it.comments }) { t, v -> t.copy(comments = v) }
    val editC = editS.focus({ it.theme }) { t, v -> t.copy(theme = v) }
    CategoryTabs(listOf("General", "Badge"), tab) { tab = it }
    if (tab == 1) {
        BadgeEditor(c.badge, def.badge, showSub = false, edit = editC.focus({ it.badge }) { t, v -> t.copy(badge = v) })
        return
    }
    SettingsSection(title = "Spacing") {
        sliderRow("Inner horizontal padding", c.innerPadding.horizontal, 0f..64f, def.innerPadding.horizontal) { v ->
            editC { it.copy(innerPadding = it.innerPadding.copy(horizontal = v)) }
        }
        sliderRow("Inner vertical padding", c.innerPadding.vertical, 0f..64f, def.innerPadding.vertical) { v ->
            editC { it.copy(innerPadding = it.innerPadding.copy(vertical = v)) }
        }
        sliderRow("Outer horizontal padding", c.outerHPadding, 0f..64f, def.outerHPadding) { v -> editC { it.copy(outerHPadding = v) } }
        sliderRow("Root comments spacing", section.spacing, 0f..64f, defSection.spacing) { v -> editS { it.copy(spacing = v) } }
        sliderRow("Replies spacing", c.repliesSpacing, 0f..64f, def.repliesSpacing) { v -> editC { it.copy(repliesSpacing = v) } }
        sliderRow("Body/author spacing", c.bodyAuthorSpacing, 0f..64f, def.bodyAuthorSpacing) { v -> editC { it.copy(bodyAuthorSpacing = v) } }
        sliderRow("Line spacing", c.linespacing, 0f..64f, def.linespacing) { v -> editC { it.copy(linespacing = v) } }
    }
    SettingsSection(title = "Comment body font") {
        fontRows(c.bodyText, def.bodyText, edit = editC.focus({ it.bodyText }) { t, v -> t.copy(bodyText = v) })
    }
    SettingsSection(title = "Indentation lines") {
        sliderRow("Corner curvature", c.indentCurve, 3f..32f, def.indentCurve) { v -> editC { it.copy(indentCurve = v) } }
        colorRow("Color", c.indentColor, def.indentColor, editC.focus({ it.indentColor }) { t, v -> t.copy(indentColor = v) })
    }
    SettingsSection(title = "Background") {
        colorRow("Color", c.bg, def.bg, editC.focus({ it.bg }) { t, v -> t.copy(bg = v) })
        sliderRow("Corner radius", c.cornerRadius, 0f..48f, def.cornerRadius) { v -> editC { it.copy(cornerRadius = v) } }
    }
    SettingsSection(title = "Comments divider") {
        lineRows(section.divider, defSection.divider, editS.focus({ it.divider }) { t, v -> t.copy(divider = v) })
    }
    SettingsSection(title = "Load More spacing") {
        sliderRow("Inner horizontal padding", c.loadMoreInnerPadding.horizontal, 0f..64f, def.loadMoreInnerPadding.horizontal) { v ->
            editC { it.copy(loadMoreInnerPadding = it.loadMoreInnerPadding.copy(horizontal = v)) }
        }
        sliderRow("Inner vertical padding", c.loadMoreInnerPadding.vertical, 0f..64f, def.loadMoreInnerPadding.vertical) { v ->
            editC { it.copy(loadMoreInnerPadding = it.loadMoreInnerPadding.copy(vertical = v)) }
        }
    }
    SettingsSection(title = "Load More text") {
        fontRows(c.loadMoreText, def.loadMoreText, edit = editC.focus({ it.loadMoreText }) { t, v -> t.copy(loadMoreText = v) })
    }
    SettingsSection(title = "Load More background") {
        colorRow("Color", c.loadMoreBackground, def.loadMoreBackground, editC.focus({ it.loadMoreBackground }) { t, v -> t.copy(loadMoreBackground = v) })
    }
    SettingsSection(title = "Unseen Dot") {
        colorRow("Color", c.unseenDot, def.unseenDot, editC.focus({ it.unseenDot }) { t, v -> t.copy(unseenDot = v) })
    }
}

/** Port of `TextsSettings` / `PostTextsTheming`. */
@Composable
private fun TextsEditor(
    title: ThemeText,
    titleDefault: ThemeText,
    editTitle: Edit<ThemeText>,
    body: ThemeText,
    bodyDefault: ThemeText,
    editBody: Edit<ThemeText>,
    lineSpacing: Float,
    lineSpacingDefault: Float,
    onLineSpacing: (Float) -> Unit,
) {
    SettingsSection(title = "Title") { fontRows(title, titleDefault, edit = editTitle) }
    SettingsSection(title = "Body") { fontRows(body, bodyDefault, edit = editBody) }
    SettingsSection(title = "Line Spacing") { sliderRow("Line spacing", lineSpacing, 0f..64f, lineSpacingDefault, onCommit = onLineSpacing) }
}

/** Port of `BadgeSettings`. */
@Composable
private fun BadgeEditor(badge: BadgeTheme, def: BadgeTheme, showSub: Boolean, edit: Edit<BadgeTheme>) {
    SettingsSection(title = "Avatar") {
        row("visible") { ToggleRow("Show avatar", badge.avatar.visible) { v -> edit { it.copy(avatar = it.avatar.copy(visible = v)) } } }
        sliderRow("Size", badge.avatar.size, 8f..64f, def.avatar.size) { v -> edit { it.copy(avatar = it.avatar.copy(size = v)) } }
        sliderRow("Corner radius", badge.avatar.cornerRadius, 0f..32f, def.avatar.cornerRadius) { v ->
            edit { it.copy(avatar = it.avatar.copy(cornerRadius = v)) }
        }
        sliderRow("Avatar Distance", badge.spacing, 0f..40f, def.spacing) { v -> edit { it.copy(spacing = v) } }
    }
    if (showSub) {
        SettingsSection(title = "Subreddit Color") {
            colorRow("Color", badge.subColor, def.subColor, edit.focus({ it.subColor }) { t, v -> t.copy(subColor = v) })
        }
    }
    SettingsSection(title = "Author font") {
        fontRows(badge.authorText, def.authorText, edit = edit.focus({ it.authorText }) { t, v -> t.copy(authorText = v) })
    }
    SettingsSection(title = "Flair font") {
        fontRows(badge.flairText, def.flairText, edit = edit.focus({ it.flairText }) { t, v -> t.copy(flairText = v) })
    }
    SettingsSection(title = "Flair Background") {
        colorRow("Color", badge.flairBackground, def.flairBackground, edit.focus({ it.flairBackground }) { t, v -> t.copy(flairBackground = v) })
    }
    SettingsSection(title = "Stats font") {
        fontRows(badge.statsText, def.statsText, edit = edit.focus({ it.statsText }) { t, v -> t.copy(statsText = v) })
    }
}

// endregion

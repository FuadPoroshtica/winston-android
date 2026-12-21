package lo.cafe.winston.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.DevicesFold
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.SwipeLeft
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import lo.cafe.winston.appContainer
import lo.cafe.winston.ui.components.EmptyState
import lo.cafe.winston.ui.components.ScreenScaffold
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.LocalPaneInfo
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.credentials.CredentialAdvancedScreen
import lo.cafe.winston.ui.settings.credentials.CredentialEditorScreen
import lo.cafe.winston.ui.settings.credentials.CredentialGuideScreen
import lo.cafe.winston.ui.settings.credentials.CredentialsPanel
import lo.cafe.winston.ui.settings.themes.ThemeEditorScreen
import lo.cafe.winston.ui.settings.themes.ThemeSectionScreen
import lo.cafe.winston.ui.settings.themes.ThemesPanel
import lo.cafe.winston.ui.theme.LocalAppSettings

/** Ids of the settings sub-pages, pushed as [Dest.SettingsPanel] so they open in the detail pane on big screens. */
object SettingsPanels {
    const val GENERAL = "general"
    const val BEHAVIOR = "behavior"
    const val APPEARANCE = "appearance"
    const val CREDENTIALS = "credentials"

    /** arg: credential id, or null to create a new one. */
    const val CREDENTIAL = "credential"

    /** arg: credential id (it may not be saved yet). */
    const val CREDENTIAL_ADVANCED = "credentialAdvanced"

    /** arg: credential id (it may not be saved yet). */
    const val CREDENTIAL_GUIDE = "credentialGuide"
    const val THEMES = "themes"

    /** arg: theme id. */
    const val THEME_EDITOR = "themeEditor"

    /** arg: "<theme id>/<section id>". */
    const val THEME_SECTION = "themeSection"
    const val POST_SWIPE = "postSwipe"
    const val COMMENT_SWIPE = "commentSwipe"
    const val FILTERED_SUBREDDITS = "filteredSubreddits"
    const val ADAPTIVE = "adaptive"
    const val ABOUT = "about"
    const val FAQ = "faq"
}

/** Port of `Settings.swift`, without the iOS-only rows (tip jar, what's new, announcements). */
@Composable
fun SettingsScreen() {
    val settings = LocalAppSettings.current
    val selected by appContainer.credentials.selected.collectAsStateWithLifecycle()
    val accountName = selected?.userName?.let { "u/$it" }
    val theme = settings.selectedTheme

    SettingsPage("Settings", large = true) {
        SettingsSection(dividerIndent = IconRowIndent) {
            row { RootRow("General", Icons.Filled.Settings, TileColors.Gray, SettingsPanels.GENERAL) }
            row { RootRow("Behavior", Icons.Filled.TouchApp, TileColors.Blue, SettingsPanels.BEHAVIOR) }
            row { RootRow("Appearance", Icons.Filled.Palette, TileColors.Purple, SettingsPanels.APPEARANCE) }
            row { RootRow("Credentials", Icons.Filled.VpnKey, TileColors.Yellow, SettingsPanels.CREDENTIALS, subtitle = accountName) }
        }
        SettingsSection(dividerIndent = IconRowIndent) {
            row { RootRow("Themes", Icons.Filled.Brush, TileColors.Pink, SettingsPanels.THEMES, subtitle = theme.metadata.name) }
            row { RootRow("Posts swipe actions", Icons.Filled.SwipeLeft, TileColors.Green, SettingsPanels.POST_SWIPE) }
            row { RootRow("Comments swipe actions", Icons.Filled.Swipe, TileColors.Teal, SettingsPanels.COMMENT_SWIPE) }
            row {
                val count = settings.filteredSubreddits.size
                RootRow("Filtered Subreddits", Icons.Filled.PanTool, TileColors.Red, SettingsPanels.FILTERED_SUBREDDITS, subtitle = if (count > 0) "$count filtered" else null)
            }
            row { RootRow("Foldables & large screens", Icons.Filled.DevicesFold, TileColors.Indigo, SettingsPanels.ADAPTIVE) }
        }
        SettingsSection(dividerIndent = IconRowIndent) {
            row { RootRow("FAQ", Icons.AutoMirrored.Filled.Help, TileColors.Blue, SettingsPanels.FAQ) }
            row { RootRow("About", Icons.Filled.LocalCafe, TileColors.Brown, SettingsPanels.ABOUT) }
        }
    }
}

@Composable
private fun RootRow(title: String, icon: ImageVector, tint: androidx.compose.ui.graphics.Color, panel: String, subtitle: String? = null) {
    val nav = rememberNav()
    // On two-pane layouts the open panel sits next to this list: highlight it, like the iPad sidebar.
    val open = (LocalPaneInfo.current.child as? Dest.SettingsPanel)?.panel
    NavRow(title = title, icon = icon, tint = tint, subtitle = subtitle, selected = open == panel) {
        nav.push(Dest.SettingsPanel(panel))
    }
}

@Composable
fun SettingsPanelScreen(panel: String, arg: String?) {
    when (panel) {
        SettingsPanels.GENERAL -> GeneralPanel()
        SettingsPanels.BEHAVIOR -> BehaviorPanel()
        SettingsPanels.APPEARANCE -> AppearancePanel()
        SettingsPanels.CREDENTIALS -> CredentialsPanel()
        SettingsPanels.CREDENTIAL -> CredentialEditorScreen(arg)
        SettingsPanels.CREDENTIAL_ADVANCED -> CredentialAdvancedScreen(arg)
        SettingsPanels.CREDENTIAL_GUIDE -> CredentialGuideScreen(arg)
        SettingsPanels.THEMES -> ThemesPanel()
        SettingsPanels.THEME_EDITOR -> ThemeEditorScreen(arg)
        SettingsPanels.THEME_SECTION -> ThemeSectionScreen(arg)
        SettingsPanels.POST_SWIPE -> SwipeActionsPanel(posts = true)
        SettingsPanels.COMMENT_SWIPE -> SwipeActionsPanel(posts = false)
        SettingsPanels.FILTERED_SUBREDDITS -> FilteredSubredditsPanel()
        SettingsPanels.ADAPTIVE -> AdaptivePanel()
        SettingsPanels.ABOUT -> AboutPanel()
        SettingsPanels.FAQ -> FaqPanel()
        else -> UnknownPanel()
    }
}

/** A panel id from a newer or older build (e.g. a restored back stack). */
@Composable
private fun UnknownPanel() {
    val nav = rememberNav()
    ScreenScaffold(title = "Settings") { padding ->
        EmptyState(
            title = "Nothing here",
            message = "This settings page doesn't exist anymore.",
            modifier = Modifier.padding(padding),
            action = { Button(onClick = { nav.back() }) { Text("Go back") } },
        )
    }
}

package lo.cafe.winston.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.data.settings.DarkMode
import lo.cafe.winston.data.settings.HSide
import lo.cafe.winston.data.settings.ThumbnailSize
import lo.cafe.winston.data.settings.VSide
import lo.cafe.winston.data.theme.WinstonTheme
import lo.cafe.winston.ui.components.GroupedSection
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.settings.themes.ThemeTile
import lo.cafe.winston.ui.theme.LocalAppSettings

/** Port of `AppearancePanel` (minus app icons, theme store, accessibility). Android adds dark mode and Material You. */
@Composable
fun AppearancePanel() {
    val s = LocalAppSettings.current
    SettingsPage("Appearance") {
        CurrentThemeSection(s.selectedTheme)
        ColorsSection(s)

        SettingsSection(title = "General") {
            row {
                ToggleRow("Show Username in Tab Bar", s.appearance.showUsernameInTabBar) { v ->
                    updateSettings { it.copy(appearance = it.appearance.copy(showUsernameInTabBar = v)) }
                }
            }
            row {
                ToggleRow("Disable subs list letter sections", s.appearance.disableAlphabetLettersSectionsInSubsList) { v ->
                    updateSettings { it.copy(appearance = it.appearance.copy(disableAlphabetLettersSectionsInSubsList = v)) }
                }
            }
        }

        PostCardsSection(s)
        CompactSection(s)

        SettingsSection(title = "Post page") {
            row {
                ToggleRow("Show Upvote Ratio", s.postPage.showUpVoteRatio, subtitle = "In the floating actions of an open post") { v ->
                    updateSettings { it.copy(postPage = it.postPage.copy(showUpVoteRatio = v)) }
                }
            }
        }
    }
}

@Composable
private fun CurrentThemeSection(theme: WinstonTheme) {
    val nav = rememberNav()
    GroupedSection(
        title = "Current Theme",
        footer = if (theme.isDefault) "Please go into \"My Themes\" and create a new one if you want to edit it" else null,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    nav.push(
                        if (theme.isDefault) Dest.SettingsPanel(SettingsPanels.THEMES)
                        else Dest.SettingsPanel(SettingsPanels.THEME_EDITOR, theme.id),
                    )
                }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ThemeTile(theme)
            Column(Modifier.weight(1f)) {
                Text(theme.metadata.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (theme.metadata.author.isNotBlank()) {
                    Text("by ${theme.metadata.author}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
    SettingsSection(dividerIndent = IconRowIndent) {
        row { NavRow("My Themes", Icons.Filled.Brush, TileColors.Blue) { nav.push(Dest.SettingsPanel(SettingsPanels.THEMES)) } }
    }
}

@Composable
private fun ColorsSection(s: AppSettings) {
    val dynamicSupported = Build.VERSION.SDK_INT >= 31
    SettingsSection(
        title = "Colors",
        footer = if (s.appearance.dynamicAccent && dynamicSupported) "The accent follows your wallpaper instead of the theme's accent color." else null,
        dividerIndent = IconRowIndent,
    ) {
        row {
            ChoiceRow(
                title = "Dark mode",
                options = DarkMode.entries,
                selected = s.appearance.darkMode,
                label = { it.label },
                icon = Icons.Filled.Contrast,
                tint = TileColors.Gray,
                onSelect = { v -> updateSettings { it.copy(appearance = it.appearance.copy(darkMode = v)) } },
            )
        }
        row {
            ToggleRow(
                title = "Material You accent",
                checked = s.appearance.dynamicAccent && dynamicSupported,
                subtitle = if (dynamicSupported) "Use your wallpaper colors for the accent" else "Needs Android 12 or newer",
                icon = Icons.Filled.Wallpaper,
                tint = TileColors.Teal,
                enabled = dynamicSupported,
            ) { v -> updateSettings { it.copy(appearance = it.appearance.copy(dynamicAccent = v)) } }
        }
    }
}

@Composable
private fun PostCardsSection(s: AppSettings) {
    SettingsSection(title = "Posts") {
        row { ToggleRow("Show Upvote Ratio", s.postLink.showUpVoteRatio) { v -> updateSettings { it.copy(postLink = it.postLink.copy(showUpVoteRatio = v)) } } }
        row { ToggleRow("Show Voting Buttons", s.postLink.showVotesCluster) { v -> updateSettings { it.copy(postLink = it.postLink.copy(showVotesCluster = v)) } } }
        row { ToggleRow("Show Self Text", s.postLink.showSelfText) { v -> updateSettings { it.copy(postLink = it.postLink.copy(showSelfText = v)) } } }
        row {
            ToggleRow("Show Divider at Top", s.postLink.dividerPosition == VSide.Top) { v ->
                updateSettings { it.copy(postLink = it.postLink.copy(dividerPosition = if (v) VSide.Top else VSide.Bottom)) }
            }
        }
        row {
            ToggleRow("Show Title at Top", s.postLink.titlePosition == VSide.Top) { v ->
                updateSettings { it.copy(postLink = it.postLink.copy(titlePosition = if (v) VSide.Top else VSide.Bottom)) }
            }
        }
        row { ToggleRow("Show Author", s.postLink.showAuthor) { v -> updateSettings { it.copy(postLink = it.postLink.copy(showAuthor = v)) } } }
    }
}

private fun sideLabel(side: HSide) = if (side == HSide.Trailing) "Right" else "Left"

@Composable
private fun CompactSection(s: AppSettings) {
    val compact = s.postLink.compactMode
    fun update(transform: (lo.cafe.winston.data.settings.CompactPostLinkSettings) -> lo.cafe.winston.data.settings.CompactPostLinkSettings) =
        updateSettings { it.copy(postLink = it.postLink.copy(compactMode = transform(it.postLink.compactMode))) }
    SettingsSection(title = "Compact Posts") {
        row { ToggleRow("Compact Mode", compact.enabled) { v -> update { it.copy(enabled = v) } } }
        row { ToggleRow("Show Thumbnail Placeholder", compact.showPlaceholderThumbnail) { v -> update { it.copy(showPlaceholderThumbnail = v) } } }
        row {
            ChoiceRow("Thumbnail Position", listOf(HSide.Leading, HSide.Trailing), compact.thumbnailSide, ::sideLabel, { v -> update { it.copy(thumbnailSide = v) } })
        }
        row {
            ChoiceRow("Thumbnail Size", ThumbnailSize.entries, compact.thumbnailSize, { it.label }, { v -> update { it.copy(thumbnailSize = v) } })
        }
        row {
            ChoiceRow("Voting Buttons Position", listOf(HSide.Leading, HSide.Trailing), compact.voteButtonsSide, ::sideLabel, { v -> update { it.copy(voteButtonsSide = v) } })
        }
        val overrides = s.subredditFeed.compactPerSubreddit.size
        if (overrides > 0) {
            row(key = "resetCompactOverrides") {
                ActionRow("Reset $overrides per-subreddit layouts", subtitle = "Subreddits where you switched between compact and normal posts") {
                    updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(compactPerSubreddit = emptyMap())) }
                }
            }
        }
    }
}

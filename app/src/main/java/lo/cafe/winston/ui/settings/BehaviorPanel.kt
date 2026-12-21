package lo.cafe.winston.ui.settings

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import lo.cafe.winston.data.api.CommentSort
import lo.cafe.winston.data.api.FeedSort
import lo.cafe.winston.data.api.PostSort
import lo.cafe.winston.data.api.SearchSort
import lo.cafe.winston.data.api.TopRange
import lo.cafe.winston.data.settings.AppSettings
import lo.cafe.winston.ui.LocalAppUi
import lo.cafe.winston.ui.components.GroupedRow
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.nav.rememberNav
import lo.cafe.winston.ui.theme.LocalAppSettings

private val launchFeeds = listOf("home", "popular", "all", "subList")

private fun launchFeedLabel(id: String) = when (id) {
    "home" -> "Home"
    "popular" -> "Popular"
    "all" -> "All"
    else -> "Subscription List"
}

/** Port of `BehaviorPanel` (minus Live Text). Android adds link handling, haptics and the biometric/screen lock. */
@Composable
fun BehaviorPanel() {
    val s = LocalAppSettings.current
    SettingsPage("Behavior") {
        GeneralBehaviorSection(s)

        SettingsSection(footer = "Sets how many posts to load per chunk (loads more on scroll)") {
            row {
                SliderRow(
                    title = "Loading limit",
                    value = s.subredditFeed.chunkLoadSize.toFloat(),
                    range = 15f..100f,
                    step = 1f,
                    onCommit = { v -> updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(chunkLoadSize = v.toInt())) } },
                )
            }
        }

        SettingsSection(footer = "Turns off the post and comment swipe gestures, so horizontal swipes never trigger an action by accident.") {
            row {
                ToggleRow("Disable swipe actions", s.behavior.disableSwipeActions) { v ->
                    updateSettings { it.copy(behavior = it.behavior.copy(disableSwipeActions = v)) }
                }
            }
        }

        PostsBehaviorSection(s)
        CommentsBehaviorSection(s)
    }
}

@Composable
private fun GeneralBehaviorSection(s: AppSettings) {
    val nav = rememberNav()
    val context = LocalContext.current
    val appUi = LocalAppUi.current
    val canLock = remember { canUseDeviceLock(context) }
    SettingsSection(title = "General") {
        row {
            ToggleRow("Open YouTube Videos Externally", s.behavior.openYoutubeApp, subtitle = "Opens YouTube links in the YouTube app") { v ->
                updateSettings { it.copy(behavior = it.behavior.copy(openYoutubeApp = v)) }
            }
        }
        row {
            ToggleRow("Open links in app", s.behavior.openLinksInApp, subtitle = "Uses in-app browser tabs instead of your browser app") { v ->
                updateSettings { it.copy(behavior = it.behavior.copy(openLinksInApp = v)) }
            }
        }
        row {
            ToggleRow(
                title = "Lock Winston",
                checked = s.general.useAuth,
                subtitle = if (canLock || s.general.useAuth) "Unlock with your fingerprint, face or screen lock" else "Set up a screen lock on this device first",
                enabled = canLock || s.general.useAuth,
            ) { v ->
                if (v && !canUseDeviceLock(context)) {
                    appUi.message("Set up a screen lock on this device first")
                } else {
                    updateSettings { it.copy(general = it.general.copy(useAuth = v)) }
                }
            }
        }
        row {
            ToggleRow("Haptic feedback", s.behavior.hapticsEnabled) { v ->
                updateSettings { it.copy(behavior = it.behavior.copy(hapticsEnabled = v)) }
            }
        }
        row {
            ChoiceRow(
                title = "Default Launch Feed",
                options = launchFeeds,
                selected = s.behavior.preferenceDefaultFeed.takeIf { it in launchFeeds } ?: "subList",
                label = ::launchFeedLabel,
                onSelect = { v -> updateSettings { it.copy(behavior = it.behavior.copy(preferenceDefaultFeed = v)) } },
            )
        }
        row { NavRow("Filtered Subreddits") { nav.push(Dest.SettingsPanel(SettingsPanels.FILTERED_SUBREDDITS)) } }
    }
}

@Composable
private fun PostsBehaviorSection(s: AppSettings) {
    val nav = rememberNav()
    SettingsSection(title = "Posts") {
        row { NavRow("Posts swipe settings") { nav.push(Dest.SettingsPanel(SettingsPanels.POST_SWIPE)) } }
        row { ToggleRow("Loop videos", s.video.loop) { v -> updateSettings { it.copy(video = it.video.copy(loop = v)) } } }
        row { ToggleRow("Autoplay videos (muted)", s.video.autoPlay) { v -> updateSettings { it.copy(video = it.video.copy(autoPlay = v)) } } }
        row { ToggleRow("Default mute fullscreen videos", s.video.mute) { v -> updateSettings { it.copy(video = it.video.copy(mute = v)) } } }
        row {
            ToggleRow("Pause background audio on fullscreen", s.video.pauseBGAudioOnFullscreen) { v ->
                updateSettings { it.copy(video = it.video.copy(pauseBGAudioOnFullscreen = v)) }
            }
        }
        row { ToggleRow("Read on preview media", s.postLink.lightboxReadsPost) { v -> updateSettings { it.copy(postLink = it.postLink.copy(lightboxReadsPost = v)) } } }
        row { ToggleRow("Read on scroll", s.postLink.readOnScroll) { v -> updateSettings { it.copy(postLink = it.postLink.copy(readOnScroll = v)) } } }
        row { ToggleRow("Hide read posts", s.postLink.hideOnRead) { v -> updateSettings { it.copy(postLink = it.postLink.copy(hideOnRead = v)) } } }
        row { ToggleRow("Blur NSFW in opened posts", s.postPage.blurNSFW) { v -> updateSettings { it.copy(postPage = it.postPage.copy(blurNSFW = v)) } } }
        row { ToggleRow("Blur NSFW", s.postLink.blurNSFW) { v -> updateSettings { it.copy(postLink = it.postLink.copy(blurNSFW = v)) } } }
        row {
            ToggleRow("Save sort per subreddit", s.subredditFeed.perSubredditSort) { v ->
                updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(perSubredditSort = v)) }
            }
        }
        val savedSorts = s.subredditFeed.subredditSorts.size
        if (savedSorts > 0) {
            row(key = "forgetSubSorts") {
                ActionRow("Forget $savedSorts saved subreddit sorts") {
                    updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(subredditSorts = emptyMap())) }
                }
            }
        }
        row {
            ToggleRow("Open subreddit options on tap", s.subredditFeed.openOptionsOnTap) { v ->
                updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(openOptionsOnTap = v)) }
            }
        }
        row { ToggleRow("Open media from feed", s.postLink.isMediaTappable) { v -> updateSettings { it.copy(postLink = it.postLink.copy(isMediaTappable = v)) } } }
        row {
            FeedSortRow("Default post sorting", s.subredditFeed.preferredSort) { v ->
                updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(preferredSort = v)) }
            }
        }
        row {
            ChoiceRow(
                title = "Default search sorting",
                options = SearchSort.entries,
                selected = s.subredditFeed.preferredSearchSort,
                label = { it.label },
                onSelect = { v -> updateSettings { it.copy(subredditFeed = it.subredditFeed.copy(preferredSearchSort = v)) } },
            )
        }
        row {
            SliderRow(
                title = "Max Posts Image Height",
                value = s.postLink.maxMediaHeightScreenPercentage,
                range = 10f..110f,
                step = 10f,
                showBounds = false,
                valueLabel = { if (it >= 110f) "Original" else "${it.toInt()}%" },
                onCommit = { v -> updateSettings { it.copy(postLink = it.postLink.copy(maxMediaHeightScreenPercentage = v)) } },
            )
        }
    }
}

@Composable
private fun CommentsBehaviorSection(s: AppSettings) {
    val nav = rememberNav()
    SettingsSection(title = "Comments") {
        row { NavRow("Comments Swipe Settings") { nav.push(Dest.SettingsPanel(SettingsPanels.COMMENT_SWIPE)) } }
        row {
            ChoiceRow(
                title = "Comments Sorting",
                options = CommentSort.entries,
                selected = s.commentsSection.preferredSort,
                label = { it.label },
                onSelect = { v -> updateSettings { it.copy(commentsSection = it.commentsSection.copy(preferredSort = v)) } },
            )
        }
        row {
            ToggleRow("Collapse AutoModerator comments", s.commentsSection.collapseAutoModerator) { v ->
                updateSettings { it.copy(commentsSection = it.commentsSection.copy(collapseAutoModerator = v)) }
            }
        }
        row {
            ToggleRow("Comment skipper button", s.commentsSection.commentSkipper) { v ->
                updateSettings { it.copy(commentsSection = it.commentsSection.copy(commentSkipper = v)) }
            }
        }
        row {
            ToggleRow("Save comment sort per post", s.postPage.perPostSort) { v ->
                updateSettings { it.copy(postPage = it.postPage.copy(perPostSort = v)) }
            }
        }
        val savedSorts = s.postPage.postSorts.size
        if (savedSorts > 0) {
            row(key = "forgetPostSorts") {
                ActionRow("Forget $savedSorts saved comment sorts") {
                    updateSettings { it.copy(postPage = it.postPage.copy(postSorts = emptyMap())) }
                }
            }
        }
    }
}

/** Port of the iOS sort menu with its "Top" submenu (Controversial gets the same time ranges here). */
@Composable
fun FeedSortRow(title: String, value: FeedSort, onSelect: (FeedSort) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var rangeFor by remember { mutableStateOf<PostSort?>(null) }
    val sorts = listOf(PostSort.Best, PostSort.Hot, PostSort.New, PostSort.Rising, PostSort.Top, PostSort.Controversial)
    Box(Modifier.fillMaxWidth()) {
        GroupedRow(title = title, onClick = { menu = true }, trailing = { MenuValue(value.label) })
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                sorts.forEach { sort ->
                    val hasRange = sort == PostSort.Top || sort == PostSort.Controversial
                    DropdownMenuItem(
                        text = { Text(sort.label) },
                        onClick = {
                            menu = false
                            if (hasRange) rangeFor = sort else onSelect(FeedSort(sort))
                        },
                        trailingIcon = when {
                            hasRange -> ({ Icon(Icons.AutoMirrored.Filled.ArrowRight, contentDescription = null) })
                            value.sort == sort -> ({ Icon(Icons.Filled.Check, contentDescription = "Selected") })
                            else -> null
                        },
                    )
                }
            }
            DropdownMenu(expanded = rangeFor != null, onDismissRequest = { rangeFor = null }) {
                val sort = rangeFor
                TopRange.entries.forEach { range ->
                    DropdownMenuItem(
                        text = { Text(range.label) },
                        onClick = {
                            rangeFor = null
                            if (sort != null) onSelect(FeedSort(sort, range))
                        },
                        trailingIcon = if (value.sort == sort && value.range == range) ({ Icon(Icons.Filled.Check, contentDescription = "Selected") }) else null,
                    )
                }
            }
        }
    }
}

/** Same authenticators as the app lock in `WinstonApp`. */
private fun canUseDeviceLock(context: Context): Boolean {
    val authenticators = if (Build.VERSION.SDK_INT >= 30) {
        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    } else {
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    }
    return BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
}

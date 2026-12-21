package lo.cafe.winston.data.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import androidx.datastore.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import lo.cafe.winston.BuildConfig
import lo.cafe.winston.data.api.CommentSort
import lo.cafe.winston.data.api.FeedSort
import lo.cafe.winston.data.api.SearchSort
import lo.cafe.winston.data.theme.WinstonTheme
import java.io.InputStream
import java.io.OutputStream

/*
 * Port of Winston's `Defaults` settings (`winston/globals/Defaults`). Defaults are the values a new iOS user
 * actually gets (after `migrateOldDefaults`), not the struct initialisers. Android-only additions are marked.
 */

@Serializable
enum class HSide { Leading, Trailing }

@Serializable
enum class VSide { Top, Bottom }

@Serializable
enum class ThumbnailSize(val factor: Float, val label: String) {
    Hidden(0f, "Hidden"), Small(0.75f, "Small"), Medium(1f, "Medium"), Large(1.25f, "Large")
}

@Serializable
enum class OnboardingState { Unknown, Dismissed, Active }

@Serializable
enum class DarkMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

/** Android-only: how the app uses wide windows, unfolded foldables and hinges. */
@Serializable
enum class PaneMode(val label: String, val description: String) {
    Auto("Automatic", "Two panes on wide windows and when a foldable is half-open in book posture"),
    Always("Always when possible", "Two panes whenever the window is at least medium width"),
    Never("Single pane", "Always show one screen at a time"),
}

@Serializable
enum class FeedLayout(val label: String) { Auto("Automatic"), List("List"), Grid("Grid") }

@Serializable
data class GeneralSettings(
    val redditAPIUserAgent: String = "android:lo.cafe.winston:v${BuildConfig.VERSION_NAME} (by /u/Kinark)",
    val onboardingState: OnboardingState = OnboardingState.Unknown,
    val useAuth: Boolean = false,
)

@Serializable
data class BehaviorSettings(
    val openYoutubeApp: Boolean = true,
    /** "home" | "popular" | "all" | "subList" */
    val preferenceDefaultFeed: String = "subList",
    /** Android replacement for iOS "Navigation everywhere": turns off row swipe actions. */
    val disableSwipeActions: Boolean = false,
    val openLinksInApp: Boolean = true,
    val hapticsEnabled: Boolean = true,
)

@Serializable
data class AppearanceSettings(
    val showUsernameInTabBar: Boolean = false,
    val disableAlphabetLettersSectionsInSubsList: Boolean = false,
    val darkMode: DarkMode = DarkMode.System,
    /** Android-only: use Material You wallpaper colours for the accent. */
    val dynamicAccent: Boolean = false,
)

@Serializable
data class CompactPostLinkSettings(
    val enabled: Boolean = false,
    val thumbnailSize: ThumbnailSize = ThumbnailSize.Small,
    val thumbnailSide: HSide = HSide.Trailing,
    val voteButtonsSide: HSide = HSide.Trailing,
    val showPlaceholderThumbnail: Boolean = true,
)

@Serializable
data class SwipeActionsSet(
    val leftFirst: String,
    val leftSecond: String,
    val rightFirst: String,
    val rightSecond: String,
)

@Serializable
data class PostLinkSettings(
    val compactMode: CompactPostLinkSettings = CompactPostLinkSettings(),
    val showAuthor: Boolean = true,
    val swipeActions: SwipeActionsSet = SwipeActionIds.DEFAULT_POST,
    val showVotesCluster: Boolean = true,
    val showUpVoteRatio: Boolean = true,
    val blurNSFW: Boolean = true,
    val isMediaTappable: Boolean = true,
    val showSelfText: Boolean = true,
    /** 110 means "Original" (no cap). */
    val maxMediaHeightScreenPercentage: Float = 100f,
    val readOnScroll: Boolean = false,
    val lightboxReadsPost: Boolean = false,
    val dividerPosition: VSide = VSide.Bottom,
    val titlePosition: VSide = VSide.Top,
    val hideOnRead: Boolean = false,
)

@Serializable
data class PostPageSettings(
    val blurNSFW: Boolean = false,
    val perPostSort: Boolean = true,
    val postSorts: Map<String, CommentSort> = emptyMap(),
    val showUpVoteRatio: Boolean = true,
)

@Serializable
data class CommentLinkSettings(
    val swipeActions: SwipeActionsSet = SwipeActionIds.DEFAULT_COMMENT,
)

@Serializable
data class CommentsSectionSettings(
    val collapseAutoModerator: Boolean = false,
    val preferredSort: CommentSort = CommentSort.Confidence,
    val commentSkipper: Boolean = true,
)

@Serializable
data class SubredditFeedSettings(
    val preferredSort: FeedSort = FeedSort(),
    val preferredSearchSort: SearchSort = SearchSort.Relevance,
    val compactPerSubreddit: Map<String, Boolean> = emptyMap(),
    val chunkLoadSize: Int = 35,
    val perSubredditSort: Boolean = true,
    val openOptionsOnTap: Boolean = false,
    val subredditSorts: Map<String, FeedSort> = emptyMap(),
)

@Serializable
data class VideoSettings(
    val autoPlay: Boolean = true,
    val mute: Boolean = false,
    val pauseBGAudioOnFullscreen: Boolean = true,
    val loop: Boolean = true,
)

@Serializable
data class ThemesSettings(
    val themesPresets: List<WinstonTheme> = emptyList(),
    val selectedThemeID: String = WinstonTheme.DEFAULT_ID,
)

/** Android-only: foldable and large-screen behaviour. */
@Serializable
data class AdaptiveSettings(
    val paneMode: PaneMode = PaneMode.Auto,
    val feedLayout: FeedLayout = FeedLayout.Auto,
    val tabletopMode: Boolean = true,
    val avoidHinge: Boolean = true,
)

/** Port of `PostInBox` (the local "Posts Box"). */
@Serializable
data class PostInBox(
    val id: String,
    val fullname: String,
    val title: String,
    val body: String? = null,
    val subredditIconURL: String? = null,
    val img: String? = null,
    val subredditName: String,
    val authorName: String,
    val subColor: String? = null,
    val score: Int? = null,
    val commentsCount: Int? = null,
    val newCommentsCount: Int? = null,
    val createdAt: Double? = null,
    val lastUpdatedAt: Double? = null,
)

@Serializable
data class AppSettings(
    val general: GeneralSettings = GeneralSettings(),
    val behavior: BehaviorSettings = BehaviorSettings(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val postLink: PostLinkSettings = PostLinkSettings(),
    val postPage: PostPageSettings = PostPageSettings(),
    val commentLink: CommentLinkSettings = CommentLinkSettings(),
    val commentsSection: CommentsSectionSettings = CommentsSectionSettings(),
    val subredditFeed: SubredditFeedSettings = SubredditFeedSettings(),
    val video: VideoSettings = VideoSettings(),
    val themes: ThemesSettings = ThemesSettings(),
    val adaptive: AdaptiveSettings = AdaptiveSettings(),
    val filteredSubreddits: List<String> = emptyList(),
    val postsInBox: List<PostInBox> = emptyList(),
    /** Port of `likedButNotSubbed`: local favourites for subreddits the user isn't subscribed to. */
    val localFavorites: List<String> = emptyList(),
) {
    val selectedTheme: WinstonTheme
        get() = themes.themesPresets.firstOrNull { it.id == themes.selectedThemeID } ?: WinstonTheme.Default

    fun isCompact(subredditKey: String?): Boolean =
        subredditKey?.let { subredditFeed.compactPerSubreddit[it] } ?: postLink.compactMode.enabled

    fun feedSortFor(subredditKey: String): FeedSort =
        if (subredditFeed.perSubredditSort) subredditFeed.subredditSorts[subredditKey] ?: subredditFeed.preferredSort
        else subredditFeed.preferredSort

    fun commentSortFor(postId: String): CommentSort =
        if (postPage.perPostSort) postPage.postSorts[postId] ?: commentsSection.preferredSort
        else commentsSection.preferredSort
}

object SwipeActionIds {
    const val UPVOTE_POST = "upvote-post-swipe-action"
    const val DOWNVOTE_POST = "downvote-post-swipe-action"
    const val SAVE_POST = "save-post-swipe-action"
    const val REPLY_POST = "reply-post-swipe-action"
    const val SEEN_POST = "seen-post-swipe-action"
    const val FILTER_SUBREDDIT = "filter-subreddit-swipe-action"
    const val SHARE_POST = "share-post-swipe-action"

    const val UPVOTE_COMMENT = "upvote-comment-swipe-action"
    const val DOWNVOTE_COMMENT = "downvote-comment-swipe-action"
    const val REPLY_COMMENT = "reply-comment-swipe-action"
    const val SAVE_COMMENT = "save-comment-swipe-action"
    const val SELECT_TEXT_COMMENT = "select-text-comment-swipe-action"
    const val COPY_COMMENT = "copy-comment-swipe-action"
    const val EDIT_COMMENT = "edit-comment-swipe-action"
    const val DELETE_COMMENT = "delete-comment-swipe-action"
    const val COLLAPSE_COMMENT = "collapse-comment-swipe-action"
    const val SHARE_COMMENT = "share-comment-swipe-action"

    const val NONE = "none"

    val DEFAULT_POST = SwipeActionsSet(UPVOTE_POST, SAVE_POST, DOWNVOTE_POST, SEEN_POST)
    val DEFAULT_COMMENT = SwipeActionsSet(UPVOTE_COMMENT, SAVE_COMMENT, DOWNVOTE_COMMENT, REPLY_COMMENT)

    val POST_PICKER = listOf(UPVOTE_POST, DOWNVOTE_POST, SAVE_POST, REPLY_POST, SEEN_POST, FILTER_SUBREDDIT, SHARE_POST, NONE)
    val COMMENT_PICKER = listOf(
        UPVOTE_COMMENT, DOWNVOTE_COMMENT, EDIT_COMMENT, REPLY_COMMENT, SAVE_COMMENT,
        SELECT_TEXT_COMMENT, COPY_COMMENT, DELETE_COMMENT, COLLAPSE_COMMENT, SHARE_COMMENT, NONE,
    )
}

private val settingsJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    explicitNulls = false
    encodeDefaults = true
}

private object AppSettingsSerializer : Serializer<AppSettings> {
    override val defaultValue: AppSettings = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings = try {
        settingsJson.decodeFromString(AppSettings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Unreadable settings", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Unreadable settings", e)
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) {
        output.write(settingsJson.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
    }
}

private val Context.settingsStore: DataStore<AppSettings> by dataStore(
    fileName = "winston_settings.json",
    serializer = AppSettingsSerializer,
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { AppSettings() },
)

class SettingsRepository(context: Context, private val scope: CoroutineScope) {
    private val store = context.applicationContext.settingsStore

    /** Loaded synchronously once at startup so the first frame already uses the right theme and layout. */
    private val initial: AppSettings = runBlocking { runCatching { store.data.first() }.getOrDefault(AppSettings()) }

    val settings: StateFlow<AppSettings> = store.data.stateIn(scope, SharingStarted.Eagerly, initial)

    val current: AppSettings get() = settings.value

    fun update(transform: (AppSettings) -> AppSettings) {
        scope.launch { store.updateData(transform) }
    }

    suspend fun updateNow(transform: (AppSettings) -> AppSettings) {
        store.updateData(transform)
    }

    fun exportJson(): String = settingsJson.encodeToString(AppSettings.serializer(), current)

    fun importJson(raw: String): Boolean {
        val parsed = runCatching { settingsJson.decodeFromString(AppSettings.serializer(), raw) }.getOrNull() ?: return false
        update { parsed }
        return true
    }

    fun reset() = update { AppSettings(themes = it.themes) }

    companion object {
        val json: Json get() = settingsJson
    }
}


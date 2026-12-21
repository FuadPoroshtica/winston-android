package lo.cafe.winston.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

/** Every screen the app can show. Serializable so back stacks survive process death. */
@Serializable
sealed interface Dest {
    @Serializable @SerialName("subs") data object Subreddits : Dest
    @Serializable @SerialName("inbox") data object Inbox : Dest
    @Serializable @SerialName("me") data object Me : Dest
    @Serializable @SerialName("search") data object Search : Dest
    @Serializable @SerialName("settings") data object Settings : Dest

    /** [id] is "home", "popular", "all", "saved" or a subreddit display name. */
    @Serializable @SerialName("feed") data class Feed(val id: String) : Dest

    /** A custom feed (multireddit), [path] like "/user/name/m/multi/". */
    @Serializable @SerialName("multi") data class Multi(val path: String, val name: String) : Dest

    @Serializable @SerialName("post")
    data class Post(
        val id: String,
        val subreddit: String? = null,
        val highlightCommentId: String? = null,
        val context: Int? = null,
    ) : Dest

    @Serializable @SerialName("subInfo") data class SubredditInfo(val name: String) : Dest
    @Serializable @SerialName("user") data class User(val name: String) : Dest
    @Serializable @SerialName("postsBox") data object PostsBox : Dest

    /** A settings sub-page; [panel] ids are defined by the settings screens. */
    @Serializable @SerialName("settingsPanel") data class SettingsPanel(val panel: String, val arg: String? = null) : Dest
}

@Serializable
enum class Tab(val root: Dest) {
    Posts(Dest.Subreddits),
    Inbox(Dest.Inbox),
    Me(Dest.Me),
    Search(Dest.Search),
    Settings(Dest.Settings),
}

/** One screen instance in a back stack. Owns the ViewModels created by that screen. */
class BackEntry internal constructor(val key: String, val dest: Dest, val tab: Tab) : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override fun toString(): String = "BackEntry($dest)"
}

enum class NavAction { Push, Pop, Tab, Replace }

@Serializable
private data class SavedEntry(val key: String, val dest: Dest)

/**
 * Per-tab back stacks (port of Winston's `Router` per tab). The UI shows the top entry, or the top two entries
 * side by side when the window is wide enough or a foldable is in book posture.
 */
class Navigator(private val saved: SavedStateHandle) : ViewModel() {
    private val stacks: Map<Tab, SnapshotStateList<BackEntry>>

    var tab by mutableStateOf(Tab.Posts)
        private set

    /** What the last stack change was, so the host can pick a transition. */
    var lastAction by mutableStateOf(NavAction.Replace)
        private set

    /** Keys of entries that left their stack; the host drops their saved UI state, then calls [consumeRemoved]. */
    val removedKeys = mutableStateListOf<String>()

    init {
        val restored = saved.get<String>(KEY_STACKS)?.let { raw ->
            runCatching { navJson.decodeFromString(stacksSerializer, raw) }.getOrNull()
        }
        stacks = Tab.entries.associateWith { t ->
            val list = restored?.get(t)?.takeIf { it.isNotEmpty() }?.map { BackEntry(it.key, it.dest, t) }
                ?: listOf(newEntry(t.root, t))
            mutableStateListOf(*list.toTypedArray())
        }
        saved.get<String>(KEY_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name }?.let { tab = it } }
    }

    fun stack(t: Tab = tab): List<BackEntry> = stacks.getValue(t)

    val top: BackEntry get() = stacks.getValue(tab).last()

    val canGoBack: Boolean get() = stacks.getValue(tab).size > 1

    /**
     * Opens [dest]. When [from] is given (the screen that asked), everything above it is dropped first, so tapping
     * something in the left pane replaces the right pane instead of stacking on top of it.
     */
    fun navigate(dest: Dest, from: BackEntry? = null) {
        val t = from?.tab ?: tab
        val stack = stacks.getValue(t)
        if (from != null) {
            val index = stack.indexOfFirst { it.key == from.key }
            if (index >= 0) truncate(stack, index + 1)
        }
        if (stack.last().dest == dest) return
        stack.add(newEntry(dest, t))
        if (t != tab) tab = t
        lastAction = NavAction.Push
        persist()
    }

    /** Opens [dest] in [t], switching tabs; [reset] clears that tab's stack first (deep links, notifications). */
    fun navigateInTab(t: Tab, dest: Dest, reset: Boolean = false) {
        val stack = stacks.getValue(t)
        if (reset) truncate(stack, 1)
        tab = t
        if (dest != t.root && stack.last().dest != dest) stack.add(newEntry(dest, t))
        lastAction = NavAction.Push
        persist()
    }

    /** System back: pops the current tab. Returns false when already at the root. */
    fun back(): Boolean {
        val stack = stacks.getValue(tab)
        if (stack.size <= 1) return false
        truncate(stack, stack.size - 1)
        lastAction = NavAction.Pop
        persist()
        return true
    }

    /** Closes [entry] and everything above it (the back button inside a pane). */
    fun backFrom(entry: BackEntry) {
        val stack = stacks.getValue(entry.tab)
        val index = stack.indexOfFirst { it.key == entry.key }
        if (index <= 0) return
        truncate(stack, index)
        lastAction = NavAction.Pop
        persist()
    }

    /** Tab bar tap. Tapping the selected tab again pops it to its root, like iOS. */
    fun selectTab(t: Tab) {
        if (t == tab) {
            val stack = stacks.getValue(t)
            if (stack.size > 1) {
                truncate(stack, 1)
                lastAction = NavAction.Pop
            }
        } else {
            tab = t
            lastAction = NavAction.Tab
        }
        persist()
    }

    /** Replaces a tab's whole stack, e.g. to open the preferred default feed at launch. */
    fun setStack(t: Tab, dests: List<Dest>) {
        val stack = stacks.getValue(t)
        truncate(stack, 0)
        stack.add(newEntry(t.root, t))
        dests.filter { it != t.root }.forEach { stack.add(newEntry(it, t)) }
        lastAction = NavAction.Replace
        persist()
    }

    /** Resets every tab, e.g. after switching accounts. */
    fun resetAll() {
        Tab.entries.forEach { t -> truncate(stacks.getValue(t), 1) }
        lastAction = NavAction.Replace
        persist()
    }

    fun consumeRemoved(keys: Collection<String>) {
        removedKeys.removeAll(keys.toSet())
    }

    private fun truncate(stack: SnapshotStateList<BackEntry>, size: Int) {
        while (stack.size > size) {
            val removed = stack.removeAt(stack.lastIndex)
            dispose(removed)
        }
    }

    private fun dispose(entry: BackEntry) {
        removedKeys.add(entry.key)
        // Let exit animations finish before the screen's ViewModels go away.
        viewModelScope.launch {
            delay(1_000)
            entry.viewModelStore.clear()
        }
    }

    private fun newEntry(dest: Dest, t: Tab) = BackEntry(UUID.randomUUID().toString(), dest, t)

    private fun persist() {
        val map = stacks.mapValues { (_, list) -> list.map { SavedEntry(it.key, it.dest) } }
        saved[KEY_STACKS] = navJson.encodeToString(stacksSerializer, map)
        saved[KEY_TAB] = tab.name
    }

    override fun onCleared() {
        stacks.values.flatten().forEach { it.viewModelStore.clear() }
    }

    private companion object {
        const val KEY_STACKS = "nav_stacks"
        const val KEY_TAB = "nav_tab"
        val navJson = Json { ignoreUnknownKeys = true }
        val stacksSerializer = MapSerializer(Tab.serializer(), ListSerializer(SavedEntry.serializer()))
    }
}

/** Navigation as seen from one screen: navigations it starts replace whatever was opened from it before. */
class Nav(val navigator: Navigator, val entry: BackEntry?) {
    fun push(dest: Dest) = navigator.navigate(dest, entry)
    fun back() {
        if (entry != null) navigator.backFrom(entry) else navigator.back()
    }

    /** True when this screen is not the root of its tab (it should show a back button). */
    val canGoBack: Boolean get() = entry?.let { e -> navigator.stack(e.tab).indexOfFirst { it.key == e.key } > 0 } ?: false
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }
val LocalBackEntry = staticCompositionLocalOf<BackEntry?> { null }

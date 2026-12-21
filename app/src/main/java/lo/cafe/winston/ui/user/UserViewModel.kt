package lo.cafe.winston.ui.user

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.MixedItem
import lo.cafe.winston.data.api.PostSort
import lo.cafe.winston.data.api.RedditApi.UserContent
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.UserData
import lo.cafe.winston.data.net.RedditApiException
import lo.cafe.winston.ui.search.friendlyError

/** Profile content tabs. The last four only exist for the signed-in user's own profile. */
enum class UserTab(
    val label: String,
    val content: UserContent,
    val sectionTitle: String,
    val selfOnly: Boolean = false,
    val sortable: Boolean = false,
) {
    Overview("Overview", UserContent.Overview, "Latest activity", sortable = true),
    Posts("Posts", UserContent.Posts, "Latest posts", sortable = true),
    Comments("Comments", UserContent.Comments, "Latest comments", sortable = true),
    Saved("Saved", UserContent.Saved, "Saved", selfOnly = true),
    Upvoted("Upvoted", UserContent.Upvoted, "Upvoted", selfOnly = true),
    Downvoted("Downvoted", UserContent.Downvoted, "Downvoted", selfOnly = true),
    Hidden("Hidden", UserContent.Hidden, "Hidden", selfOnly = true),
}

/** Sorts Reddit supports for user listings (`?sort=`). */
val UserSorts = listOf(PostSort.New, PostSort.Hot, PostSort.Top, PostSort.Controversial)

/** One row of a profile's activity list. */
sealed interface UserItem {
    val key: String

    data class Post(val post: PostData) : UserItem {
        override val key: String get() = "p_${post.id}"
    }

    data class Comment(val comment: CommentData) : UserItem {
        override val key: String get() = "c_${comment.id}"
    }
}

/**
 * Port of `UserView`'s data: the profile (`/user/{name}/about`) and its paged activity (`overview`, `submitted`,
 * `comments`, and for yourself `saved`/`upvoted`/`downvoted`/`hidden`). [initial] shows a known profile (yours)
 * immediately while it refreshes.
 */
class UserViewModel(val name: String, initial: UserData? = null) : ViewModel() {
    private val api = appContainer.api

    var user by mutableStateOf(initial); private set
    var userError by mutableStateOf<String?>(null); private set
    var tab by mutableStateOf(UserTab.Overview); private set
    var sort by mutableStateOf(PostSort.New); private set

    val items = mutableStateListOf<UserItem>()
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var reachedEnd by mutableStateOf(false); private set

    private var after: String? = null
    private val keys = HashSet<String>()
    private var job: Job? = null
    private var generation = 0

    init {
        loadUser()
        load(reset = true)
    }

    /** True when the profile is not available at all (deleted, suspended or mistyped name). */
    val profileMissing: Boolean get() = user == null && userError != null

    fun loadUser() {
        if (user == null) userError = null
        viewModelScope.launch {
            try {
                val fetched = api.fetchUser(name)
                if (fetched != null) {
                    user = fetched
                    userError = null
                } else if (user == null) {
                    userError = "Couldn't load u/$name"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (user == null) {
                    userError = when ((e as? RedditApiException)?.code) {
                        404 -> "u/$name doesn't exist"
                        403 -> "u/$name is suspended or private"
                        else -> friendlyError(e, "Couldn't load u/$name")
                    }
                }
            }
        }
    }

    fun selectTab(target: UserTab) {
        if (target == tab) return
        tab = target
        restart()
    }

    fun selectSort(target: PostSort) {
        if (target == sort) return
        sort = target
        restart()
    }

    fun refresh() {
        refreshing = true
        loadUser()
        if (appContainer.session.me.value?.name.equals(name, ignoreCase = true)) {
            viewModelScope.launch { appContainer.session.refreshMe() }
        }
        load(reset = true)
    }

    fun loadMoreIfNeeded() {
        if (loading || reachedEnd || error != null || items.isEmpty()) return
        load(reset = false)
    }

    fun retry() {
        error = null
        if (user == null) loadUser()
        load(reset = items.isEmpty())
    }

    private fun restart() {
        items.clear()
        keys.clear()
        after = null
        reachedEnd = false
        load(reset = true)
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        val gen = ++generation
        loading = true
        error = null
        val content = tab.content
        val sortValue = sort.apiValue.takeIf { tab.sortable }
        val cursor = if (reset) null else after
        job = viewModelScope.launch {
            try {
                val page = api.fetchUserContent(name, content, cursor, sortValue)
                appContainer.posts.put(page.items.filterIsInstance<MixedItem.PostItem>().map { it.post })
                if (reset) {
                    items.clear()
                    keys.clear()
                }
                items.addAll(page.items.map { it.toUserItem() }.filter { keys.add(it.key) })
                after = page.after
                reachedEnd = page.after == null || page.items.isEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) error = friendlyError(e, "Couldn't load this profile's activity")
            } finally {
                if (gen == generation) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    private fun MixedItem.toUserItem(): UserItem = when (this) {
        is MixedItem.PostItem -> UserItem.Post(post)
        is MixedItem.CommentItem -> UserItem.Comment(comment)
    }
}

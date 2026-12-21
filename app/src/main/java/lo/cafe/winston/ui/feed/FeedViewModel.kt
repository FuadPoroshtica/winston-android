package lo.cafe.winston.ui.feed

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.FeedSort
import lo.cafe.winston.data.api.MixedItem
import lo.cafe.winston.data.api.PostSort
import lo.cafe.winston.data.api.TopRange
import lo.cafe.winston.data.db.CachedFilter
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.repo.FlairRepository

/** One row of a feed. Saved feeds mix posts and comments. */
sealed interface FeedItem {
    val key: String

    data class Post(val id: String) : FeedItem {
        override val key: String get() = "p_$id"
    }

    data class Comment(val comment: CommentData) : FeedItem {
        override val key: String get() = "c_${comment.id}"
    }
}

/** The active local filter (port of `ShallowCachedFilter`): flair or text filter over the loaded posts. */
data class ActiveFilter(val type: String, val text: String)

val SPECIAL_FEEDS = setOf("home", "popular", "all", "saved")

/**
 * Port of `SubredditPosts`' loading logic: paging by `chunkLoadSize`, de-duplication, filtered subreddits,
 * per-subreddit sort, in-subreddit search with a cached unfiltered list, flair collection, and end-of-feed.
 * [feedId] is "home"/"popular"/"all"/"saved", a subreddit name, or a multireddit path (starting with "/").
 */
class FeedViewModel(val feedId: String, private val isMulti: Boolean) : ViewModel() {
    private val api = appContainer.api
    private val store = appContainer.posts
    private val settings = appContainer.settings

    val isSpecial = feedId.lowercase() in SPECIAL_FEEDS
    val isSaved = feedId.equals("saved", ignoreCase = true)
    val settingsKey: String = if (isMulti) "" else feedId.lowercase()
    val showSub: Boolean = isSpecial || isMulti

    val items = mutableStateListOf<FeedItem>()
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var reachedEnd by mutableStateOf(false); private set
    var sort by mutableStateOf(if (isMulti) FeedSort(PostSort.Best) else settings.current.feedSortFor(settingsKey)); private set
    var searchQuery by mutableStateOf(""); private set
    var subreddit by mutableStateOf<SubredditData?>(null); private set
    var filter by mutableStateOf<ActiveFilter?>(null)

    private var after: String? = null
    private val loadedIds = HashSet<String>()
    private var unfilteredCache: Triple<List<FeedItem>, String?, Boolean>? = null
    private var job: Job? = null
    private val scrolledPast = HashSet<String>()

    init {
        load(reset = true)
        if (!isSpecial && !isMulti) viewModelScope.launch {
            subreddit = runCatching { api.fetchSubreddit(feedId) }.getOrNull()
        }
    }

    fun refresh() {
        refreshing = true
        load(reset = true)
    }

    fun changeSort(newSort: FeedSort) {
        if (newSort == sort) return
        sort = newSort
        if (!isMulti) settings.update { s ->
            s.copy(subredditFeed = s.subredditFeed.copy(subredditSorts = s.subredditFeed.subredditSorts + (settingsKey to newSort)))
        }
        unfilteredCache = null
        items.clear()
        load(reset = true)
    }

    fun search(query: String) {
        val q = query.trim()
        if (q == searchQuery) return
        if (searchQuery.isEmpty() && q.isNotEmpty()) unfilteredCache = Triple(items.toList(), after, reachedEnd)
        searchQuery = q
        if (q.isEmpty()) {
            val cache = unfilteredCache
            if (cache != null) {
                job?.cancel()
                items.clear(); items.addAll(cache.first)
                loadedIds.clear(); loadedIds.addAll(cache.first.map { it.key })
                after = cache.second
                reachedEnd = cache.third
                loading = false
                unfilteredCache = null
                return
            }
        }
        items.clear()
        load(reset = true)
    }

    /** Called when the list is within 7 items of the end (iOS rule). */
    fun loadMoreIfNeeded() {
        if (loading || reachedEnd || error != null || filter != null) return
        load(reset = false)
    }

    fun loadMore() {
        if (loading || reachedEnd) return
        error = null
        load(reset = false)
    }

    fun retry() {
        error = null
        load(reset = items.isEmpty())
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        loading = true
        error = null
        job = viewModelScope.launch {
            try {
                val limit = settings.current.subredditFeed.chunkLoadSize.coerceIn(10, 100)
                val cursor = if (reset) null else after
                val username = appContainer.session.me.value?.name ?: appContainer.credentials.selected.value?.userName
                val newItems: List<FeedItem>
                val nextAfter: String?
                if (isSaved) {
                    val user = username ?: appContainer.session.refreshMe()?.name ?: throw IllegalStateException("Log in to see saved posts")
                    val page = api.fetchSaved(user, cursor, limit)
                    val posts = page.items.filterIsInstance<MixedItem.PostItem>().map { it.post }
                    store.put(posts)
                    newItems = page.items.map { item ->
                        when (item) {
                            is MixedItem.PostItem -> FeedItem.Post(item.post.id)
                            is MixedItem.CommentItem -> FeedItem.Comment(item.comment)
                        }
                    }
                    nextAfter = page.after ?: page.items.lastOrNull()?.fullname?.takeIf { page.items.isNotEmpty() }
                    if (page.items.isEmpty()) reachedEnd = true
                } else {
                    val page = if (searchQuery.isNotEmpty()) {
                        api.searchPosts(feedId.takeIf { !isSpecial || it == "all" }, searchQuery, settings.current.subredditFeed.preferredSearchSort, cursor, limit, username)
                    } else {
                        api.fetchPosts(feedId, sort, cursor, limit, username)
                    }
                    val filteredSubs = settings.current.filteredSubreddits.map { it.lowercase() }.toSet()
                    val posts = page.items.filter { it.subreddit.lowercase() !in filteredSubs || !isSpecial }
                    store.put(posts)
                    store.loadSeen(posts.map { it.id })
                    if (!isSpecial && !isMulti || feedId != "saved") {
                        if (reset && (isSpecial || isMulti)) appContainer.flairs.resetFlairs(flairKey)
                        appContainer.flairs.recordFlairs(flairKey, posts)
                    }
                    newItems = posts.map { FeedItem.Post(it.id) }
                    nextAfter = page.after
                }
                if (reset) {
                    items.clear()
                    loadedIds.clear()
                    reachedEnd = false
                }
                val fresh = newItems.filter { loadedIds.add(it.key) }
                items.addAll(fresh)
                after = nextAfter
                if (nextAfter == null && !reset) reachedEnd = true
                if (nextAfter == null && reset && items.isNotEmpty()) reachedEnd = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load posts"
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    val flairKey: String get() = if (isMulti) "multi:$feedId" else feedId.lowercase()

    fun matches(post: PostData, active: ActiveFilter): Boolean = when (active.type) {
        "flair" -> FlairRepository.matchesFlair(post, active.text)
        "filter" -> post.title.contains(active.text, ignoreCase = true) || post.selftext.contains(active.text, ignoreCase = true)
        else -> true
    }

    fun visibleItems(): List<FeedItem> {
        val active = filter ?: return items
        return items.filter { item ->
            when (item) {
                is FeedItem.Post -> store.get(item.id)?.let { matches(it, active) } ?: false
                is FeedItem.Comment -> false
            }
        }
    }

    fun selectFilter(f: CachedFilter?) {
        filter = if (f == null || (filter?.type == f.type && filter?.text == f.text)) null else ActiveFilter(f.type, f.text)
        if (filter?.type == "search") {
            val q = filter!!.text
            filter = null
            search(q)
        }
    }

    /** Port of read-on-scroll / hide-on-read: cards that scrolled above the viewport. */
    fun onScrolledPast(postIds: List<String>) {
        val s = settings.current.postLink
        if (!s.readOnScroll && !s.hideOnRead) return
        postIds.forEach { id ->
            if (scrolledPast.add(id)) {
                if (s.readOnScroll && !store.isSeen(id)) store.setSeen(id, true)
                if (s.hideOnRead) store.setHidden(id, true)
            }
        }
    }

    fun setTopRange(range: TopRange) = changeSort(FeedSort(PostSort.Top, range))
}

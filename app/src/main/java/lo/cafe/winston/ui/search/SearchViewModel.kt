package lo.cafe.winston.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.SearchSort
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.UserData

/** Port of `SearchType`. */
enum class SearchScope(val label: String, val placeholder: String) {
    Subreddit("Subreddit", "Search subreddits"),
    User("User", "Search users"),
    Post("Post", "Search posts"),
}

/**
 * Port of `Search`: typing searches after 250 ms (`DebouncedText(delay: 0.25)`), submitting or switching scope
 * searches right away. Each scope keeps its own results; post results page.
 */
@OptIn(FlowPreview::class)
class SearchViewModel : ViewModel() {
    private val api = appContainer.api

    var query by mutableStateOf(""); private set
    var scope by mutableStateOf(SearchScope.Subreddit); private set
    var postSort by mutableStateOf(appContainer.settings.current.subredditFeed.preferredSearchSort); private set

    val subreddits = mutableStateListOf<SubredditData>()
    val users = mutableStateListOf<UserData>()
    val posts = mutableStateListOf<PostData>()

    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var postsReachedEnd by mutableStateOf(false); private set

    /** The query each scope's current results belong to. */
    private val resultQuery = mutableStateMapOf<SearchScope, String>()
    private var postsAfter: String? = null
    private var job: Job? = null
    private var generation = 0
    private val typed = MutableStateFlow("")

    init {
        viewModelScope.launch {
            typed.map { it.trim() }
                .debounce(250)
                .distinctUntilChanged()
                .collect { search(it, force = false) }
        }
    }

    val trimmedQuery: String get() = query.trim()

    /** The results of the current scope are for what's typed now (so "no results" can be trusted). */
    val resultsAreCurrent: Boolean get() = resultQuery[scope] == trimmedQuery

    val currentCount: Int
        get() = when (scope) {
            SearchScope.Subreddit -> subreddits.size
            SearchScope.User -> users.size
            SearchScope.Post -> posts.size
        }

    fun onQueryChange(value: String) {
        query = value
        typed.value = value
        if (value.isBlank()) search("", force = true)
    }

    fun submit() = search(trimmedQuery, force = true)

    fun selectScope(target: SearchScope) {
        if (target == scope) return
        scope = target
        error = null
        if (resultQuery[target] != trimmedQuery) clear(target)
        search(trimmedQuery, force = false)
    }

    fun selectPostSort(target: SearchSort) {
        if (target == postSort) return
        postSort = target
        resultQuery.remove(SearchScope.Post)
        if (scope == SearchScope.Post) {
            clear(SearchScope.Post)
            search(trimmedQuery, force = true)
        }
    }

    fun refresh() {
        if (trimmedQuery.isEmpty()) return
        refreshing = true
        search(trimmedQuery, force = true)
    }

    private fun clear(target: SearchScope) {
        when (target) {
            SearchScope.Subreddit -> subreddits.clear()
            SearchScope.User -> users.clear()
            SearchScope.Post -> {
                posts.clear()
                postsAfter = null
                postsReachedEnd = false
            }
        }
    }

    private fun search(q: String, force: Boolean) {
        val target = scope
        if (q.isEmpty()) {
            job?.cancel()
            generation++
            SearchScope.entries.forEach(::clear)
            resultQuery.clear()
            loading = false
            refreshing = false
            error = null
            return
        }
        if (!force && resultQuery[target] == q) return
        launchSearch(target) {
            when (target) {
                SearchScope.Subreddit -> {
                    val found = api.searchSubreddits(q)
                    subreddits.clear()
                    subreddits.addAll(found.distinctBy { it.fullname })
                }
                SearchScope.User -> {
                    val found = api.searchUsers(q)
                    users.clear()
                    users.addAll(found.distinctBy { it.name.lowercase() })
                }
                SearchScope.Post -> {
                    val page = api.searchPosts(null, q, postSort, null, PAGE_SIZE, null)
                    appContainer.posts.put(page.items)
                    posts.clear()
                    posts.addAll(page.items.distinctBy { it.id })
                    postsAfter = page.after
                    postsReachedEnd = page.after == null
                }
            }
            resultQuery[target] = q
        }
    }

    /** Next page of post results (iOS showed only the first page). */
    fun loadMorePosts() {
        if (scope != SearchScope.Post || loading || postsReachedEnd || error != null || posts.isEmpty()) return
        val q = resultQuery[SearchScope.Post] ?: return
        val cursor = postsAfter ?: return
        launchSearch(SearchScope.Post) {
            val page = api.searchPosts(null, q, postSort, cursor, PAGE_SIZE, null)
            appContainer.posts.put(page.items)
            val known = posts.mapTo(HashSet()) { it.id }
            posts.addAll(page.items.filter { known.add(it.id) })
            postsAfter = page.after
            postsReachedEnd = page.after == null || page.items.isEmpty()
        }
    }

    fun retry() {
        error = null
        if (scope == SearchScope.Post && posts.isNotEmpty()) loadMorePosts() else search(trimmedQuery, force = true)
    }

    private fun launchSearch(target: SearchScope, block: suspend () -> Unit) {
        job?.cancel()
        val gen = ++generation
        loading = true
        error = null
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation && target == scope) error = friendlyError(e, "Search failed")
            } finally {
                if (gen == generation) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 25
    }
}

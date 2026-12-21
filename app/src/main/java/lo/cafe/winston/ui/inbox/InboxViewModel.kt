package lo.cafe.winston.ui.inbox

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.model.MessageData
import lo.cafe.winston.ui.nav.Dest
import lo.cafe.winston.ui.search.friendlyError
import lo.cafe.winston.util.RedditRoute
import lo.cafe.winston.util.normalizeRedditUrl
import lo.cafe.winston.util.parseRedditUrl

/** A private message (t4_) rather than a comment notification. */
val MessageData.isPrivateMessage: Boolean get() = name.startsWith("t4_")

/**
 * iOS only lists messages that have an author, a subreddit and a parent (comment replies and mentions). Private
 * messages with an author are kept as well on Android, since the inbox can compose them.
 */
val MessageData.isDisplayable: Boolean
    get() = !author.isNullOrBlank() && (isPrivateMessage || (!subreddit.isNullOrBlank() && !parentId.isNullOrBlank()))

/**
 * Where tapping a comment notification goes: its post, focused on the comment with three levels of context (what
 * the message's `context` link means). Null for private messages.
 */
fun MessageData.postDestination(): Dest.Post? {
    if (isPrivateMessage) return null
    val link = context?.takeIf { it.isNotBlank() } ?: return null
    val route = parseRedditUrl(link) as? RedditRoute.Post ?: return null
    val depth = runCatching { Uri.parse(normalizeRedditUrl(link)).getQueryParameter("context")?.toIntOrNull() }.getOrNull()
    // Bare ids: the post page passes this straight to the comments endpoint.
    val commentId = route.commentId?.removePrefix("t1_")
        ?: id.takeIf { name.startsWith("t1_") }
        ?: parentId?.takeIf { it.startsWith("t1_") }?.removePrefix("t1_")
    return Dest.Post(route.postId, route.subreddit ?: subreddit, highlightCommentId = commentId, context = depth ?: 3)
}

/** Port of `Inbox`: paged `/message/inbox`, optimistic read/unread toggles and "mark all as read". */
class InboxViewModel : ViewModel() {
    private val api = appContainer.api

    val messages = mutableStateListOf<MessageData>()
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var reachedEnd by mutableStateOf(false); private set

    private var after: String? = null
    private var job: Job? = null
    private var generation = 0
    private var accountId: String? = null
    private var loadedAt = 0L
    private var badgeJob: Job? = null

    /**
     * Called with the signed-in account whenever the screen appears. A different account clears the list (like the
     * iOS credential observer); coming back to a list older than a minute refreshes it in place.
     */
    fun bind(credentialId: String?) {
        if (credentialId == accountId) {
            val stale = System.currentTimeMillis() - loadedAt > STALE_MS
            if (credentialId != null && stale && !loading && messages.isNotEmpty()) load(reset = true)
            return
        }
        accountId = credentialId
        job?.cancel()
        generation++
        messages.clear()
        after = null
        reachedEnd = false
        error = null
        loading = false
        refreshing = false
        if (credentialId != null) load(reset = true)
    }

    fun refresh() {
        if (accountId == null) return
        refreshing = true
        load(reset = true)
    }

    fun loadMoreIfNeeded() {
        if (loading || reachedEnd || error != null || messages.isEmpty()) return
        load(reset = false)
    }

    fun retry() {
        error = null
        load(reset = messages.isEmpty())
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        val gen = ++generation
        loading = true
        error = null
        val start = if (reset) null else after
        job = viewModelScope.launch {
            try {
                // Some pages contain only notifications we don't list (mod mail, system messages); keep going a
                // little so the list doesn't stall with nothing new to show.
                val collected = mutableListOf<MessageData>()
                var cursor = start
                var pages = 0
                do {
                    val page = api.fetchInbox(after = cursor)
                    collected += page.items.filter { it.isDisplayable }
                    cursor = page.after
                    pages++
                } while (cursor != null && collected.size < MIN_PAGE && pages < MAX_PAGES)
                if (reset) messages.clear()
                val known = messages.mapTo(HashSet()) { it.name }
                messages.addAll(collected.filter { known.add(it.name) })
                after = cursor
                reachedEnd = cursor == null
                loadedAt = System.currentTimeMillis()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) error = friendlyError(e, "Couldn't load your inbox")
            } finally {
                if (gen == generation) {
                    loading = false
                    refreshing = false
                }
            }
        }
    }

    /** Port of `Message.toggleRead()`: optimistic flip, reverted when Reddit refuses. */
    fun toggleRead(message: MessageData, notify: (String) -> Unit) = setRead(message, read = message.isNew, notify)

    /** Opening a message marks it as read. */
    fun markRead(message: MessageData, notify: (String) -> Unit) {
        if (message.isNew) setRead(message, read = true, notify)
    }

    private fun setRead(message: MessageData, read: Boolean, notify: (String) -> Unit) {
        if (!replace(message.name) { it.copy(isNew = !read) }) return
        viewModelScope.launch {
            try {
                api.markMessageRead(message.name, read)
                refreshBadgeSoon()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                replace(message.name) { it.copy(isNew = read) }
                notify(if (read) "Couldn't mark the message as read" else "Couldn't mark the message as unread")
            }
        }
    }

    fun markAllRead(notify: (String) -> Unit) {
        val unread = messages.filter { it.isNew }.map { it.name }.toSet()
        unread.forEach { name -> replace(name) { it.copy(isNew = false) } }
        viewModelScope.launch {
            try {
                api.markAllRead()
                notify("All messages marked as read")
                // Reddit processes this in the background; give it a moment before refreshing the tab badge.
                refreshBadgeSoon(1_500)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                unread.forEach { name -> replace(name) { it.copy(isNew = true) } }
                notify("Couldn't mark your messages as read")
            }
        }
    }

    private fun replace(name: String, transform: (MessageData) -> MessageData): Boolean {
        val index = messages.indexOfFirst { it.name == name }
        if (index < 0) return false
        messages[index] = transform(messages[index])
        return true
    }

    /** The tab badge shows `inbox_count` from `/api/v1/me`, so refetch it after read state changes. */
    private fun refreshBadgeSoon(delayMs: Long = 600) {
        badgeJob?.cancel()
        badgeJob = viewModelScope.launch {
            delay(delayMs)
            appContainer.session.refreshMe()
        }
    }

    private companion object {
        const val STALE_MS = 60_000L
        const val MIN_PAGE = 8
        const val MAX_PAGES = 4
    }
}

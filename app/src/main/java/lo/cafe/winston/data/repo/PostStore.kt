package lo.cafe.winston.data.repo

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lo.cafe.winston.data.api.RedditApi
import lo.cafe.winston.data.api.VoteDirection
import lo.cafe.winston.data.db.SeenPost
import lo.cafe.winston.data.db.WinstonDatabase
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.settings.PostInBox
import lo.cafe.winston.data.settings.SettingsRepository

/** Seen state of a post: whether it was opened, and how many comments it had then. */
data class SeenInfo(val seen: Boolean, val numComments: Int?, val seenComments: Set<String>?)

/**
 * App-wide post cache and post actions, so a vote in the post page shows up in the feed card and vice versa.
 * Port of the `Post` entity behaviours: `vote`, `saveToggle`, `hide`, `toggleSeen`, `saveCommentsCount`,
 * `saveSeenComments`, `toggleFilterSubreddit`, and the Posts Box helpers.
 */
class PostStore(
    private val api: RedditApi,
    private val db: WinstonDatabase,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val _posts = MutableStateFlow<Map<String, PostData>>(emptyMap())
    val posts: StateFlow<Map<String, PostData>> = _posts.asStateFlow()

    private val _seen = MutableStateFlow<Map<String, SeenInfo>>(emptyMap())
    val seen: StateFlow<Map<String, SeenInfo>> = _seen.asStateFlow()

    private val order = ArrayDeque<String>()

    fun put(list: Collection<PostData>) {
        if (list.isEmpty()) return
        _posts.update { current ->
            val next = HashMap(current)
            list.forEach { post ->
                if (post.id.isEmpty()) return@forEach
                if (!next.containsKey(post.id)) order.addLast(post.id)
                next[post.id] = post
            }
            while (order.size > 3000) next.remove(order.removeFirst())
            next
        }
        scope.launch { loadSeen(list.map { it.id }) }
    }

    fun put(post: PostData) = put(listOf(post))

    fun get(id: String): PostData? = _posts.value[id.removePrefix("t3_")]

    fun observe(id: String): Flow<PostData?> = posts.map { it[id.removePrefix("t3_")] }.distinctUntilChanged()

    private fun mutate(id: String, transform: (PostData) -> PostData): PostData? {
        var before: PostData? = null
        _posts.update { current ->
            val post = current[id] ?: return@update current
            before = post
            current + (id to transform(post))
        }
        return before
    }

    // region votes & saves
    /** Tri-state vote with Winston's optimistic math (`Post.vote`). */
    fun vote(id: String, up: Boolean) {
        val post = get(id) ?: return
        val action = if (up) VoteDirection.Up else VoteDirection.Down
        val target: Boolean = up
        val old = post.likes
        val sign = if (up) 1 else -1
        val (newLikes, newScore, apiDir) = if (old == target) {
            Triple(null, post.score - sign, VoteDirection.None)
        } else {
            Triple(target, post.score + sign * (if (old == null) 1 else 2), action)
        }
        mutate(post.id) { it.copy(likes = newLikes, score = newScore, ups = newScore) }
        scope.launch {
            try {
                api.vote(post.fullname, apiDir)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w("PostStore", "vote failed", e)
                mutate(post.id) { it.copy(likes = old, score = post.score, ups = post.ups) }
            }
        }
    }

    fun toggleSave(id: String) {
        val post = get(id) ?: return
        val target = !post.saved
        mutate(post.id) { it.copy(saved = target) }
        scope.launch {
            try {
                api.save(target, post.fullname)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                mutate(post.id) { it.copy(saved = !target) }
            }
        }
    }

    fun setHidden(id: String, hidden: Boolean) {
        val post = get(id)
        if (post != null) mutate(post.id) { it.copy(hidden = hidden) }
        val fullname = post?.fullname ?: "t3_${id.removePrefix("t3_")}"
        scope.launch { runCatching { api.hide(hidden, listOf(fullname)) } }
    }

    fun delete(id: String, onDone: (Boolean) -> Unit = {}) {
        val post = get(id) ?: return
        scope.launch {
            val ok = runCatching { api.delete(post.fullname) }.isSuccess
            if (ok) mutate(post.id) { it.copy(author = "[deleted]", selftext = "[deleted]") }
            onDone(ok)
        }
    }
    // endregion

    // region seen state
    suspend fun loadSeen(ids: List<String>) {
        val missing = ids.filter { it.isNotEmpty() && !_seen.value.containsKey(it) }
        if (missing.isEmpty()) return
        val rows = runCatching { missing.chunked(500).flatMap { db.seen().find(it) } }.getOrDefault(emptyList())
        val byId = rows.associateBy { it.postId }
        _seen.update { current ->
            current + missing.associateWith { id ->
                byId[id]?.let { SeenInfo(true, it.numComments, it.seenComments?.split(',')?.filter(String::isNotBlank)?.toSet()) }
                    ?: SeenInfo(false, null, null)
            }
        }
    }

    fun isSeen(id: String): Boolean = _seen.value[id]?.seen == true

    /** Port of `toggleSeen(seen:optimistic:)`. Pass null to toggle. */
    fun setSeen(id: String, seen: Boolean?) {
        val previous = _seen.value[id]
        val target = seen ?: !(previous?.seen ?: false)
        if (previous?.seen == target) return
        _seen.update { it + (id to (previous ?: SeenInfo(false, null, null)).copy(seen = target)) }
        scope.launch {
            if (target) {
                val existing = db.seen().find(id)
                if (existing == null) db.seen().upsert(SeenPost(id, get(id)?.numComments ?: 0))
            } else {
                db.seen().delete(id)
                _seen.update { it + (id to SeenInfo(false, null, null)) }
            }
        }
    }

    /** Port of `saveCommentsCount`: remembers the comment count so the feed can show "(N)" new comments. */
    fun saveCommentsCount(id: String, count: Int) {
        val previous = _seen.value[id]
        _seen.update { it + (id to SeenInfo(true, count, previous?.seenComments)) }
        scope.launch {
            val existing = db.seen().find(id)
            db.seen().upsert((existing ?: SeenPost(id)).copy(numComments = count, seenAt = System.currentTimeMillis()))
        }
    }

    /** Returns the comment ids seen on the previous visit (snapshot), before recording [ids] as seen. */
    suspend fun seenCommentsSnapshot(id: String): Set<String>? =
        db.seen().find(id)?.seenComments?.split(',')?.filter(String::isNotBlank)?.toSet()

    fun recordSeenComments(id: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        scope.launch {
            val existing = db.seen().find(id) ?: SeenPost(id, get(id)?.numComments ?: 0)
            val merged = (existing.seenComments?.split(',')?.filter(String::isNotBlank).orEmpty() + ids).toSet()
            db.seen().upsert(existing.copy(seenComments = merged.joinToString(",")))
            _seen.update { it + (id to SeenInfo(true, existing.numComments, merged)) }
        }
    }

    fun newCommentsCount(post: PostData): Int {
        val seenCount = _seen.value[post.id]?.numComments ?: return 0
        return (post.numComments - seenCount).coerceAtLeast(0)
    }
    // endregion

    // region filtered subreddits & posts box
    fun isSubredditFiltered(name: String): Boolean = settings.current.filteredSubreddits.any { it == name }

    fun toggleFilterSubreddit(name: String) = settings.update { s ->
        val list = s.filteredSubreddits
        s.copy(filteredSubreddits = if (name in list) list - name else list + name)
    }

    fun isInBox(id: String): Boolean = settings.current.postsInBox.any { it.id == id }

    fun toggleInBox(post: PostData) = settings.update { s ->
        val exists = s.postsInBox.any { it.id == post.id }
        if (exists) s.copy(postsInBox = s.postsInBox.filterNot { it.id == post.id })
        else s.copy(
            postsInBox = s.postsInBox + PostInBox(
                id = post.id,
                fullname = post.fullname,
                title = post.title,
                body = post.selftext.take(400),
                subredditIconURL = post.srDetail?.communityIcon?.takeIf { it.isNotBlank() } ?: post.srDetail?.iconImg,
                img = lo.cafe.winston.data.media.MediaExtractor.extract(post)
                    .let { it as? lo.cafe.winston.data.media.ExtractedMedia.Images }?.images?.firstOrNull()?.feedUrl(),
                subredditName = post.subreddit,
                authorName = post.author,
                subColor = post.srDetail?.keyColor,
                score = post.score,
                commentsCount = post.numComments,
                newCommentsCount = 0,
                createdAt = post.createdUtc,
                lastUpdatedAt = System.currentTimeMillis() / 1000.0,
            )
        )
    }

    fun removeFromBox(id: String) = settings.update { s -> s.copy(postsInBox = s.postsInBox.filterNot { it.id == id }) }

    /** Port of `updatePostsInBox` (fixed: actually stores the refreshed score/count and timestamp). */
    suspend fun refreshPostsInBox(force: Boolean = false) {
        val now = System.currentTimeMillis() / 1000.0
        val box = settings.current.postsInBox
        val stale = box.filter { force || it.lastUpdatedAt == null || now - (it.lastUpdatedAt ?: 0.0) >= 120 }
        if (stale.isEmpty()) return
        val fresh = runCatching { api.fetchPostsByFullname(stale.map { it.fullname }) }.getOrNull() ?: return
        put(fresh)
        val seenRows = runCatching { db.seen().find(fresh.map { it.id }) }.getOrDefault(emptyList()).associateBy { it.postId }
        val byId = fresh.associateBy { it.id }
        settings.update { s ->
            s.copy(postsInBox = s.postsInBox.map { item ->
                val p = byId[item.id] ?: return@map item
                val seenCount = seenRows[item.id]?.numComments
                item.copy(
                    score = p.score,
                    commentsCount = p.numComments,
                    newCommentsCount = seenCount?.let { (p.numComments - it).coerceAtLeast(0) } ?: 0,
                    lastUpdatedAt = now,
                    title = p.title,
                )
            })
        }
    }
    // endregion

    fun clearMemory() {
        _posts.value = emptyMap()
        _seen.value = emptyMap()
        order.clear()
    }
}

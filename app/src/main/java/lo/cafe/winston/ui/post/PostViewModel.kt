package lo.cafe.winston.ui.post

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.api.CommentChild
import lo.cafe.winston.data.api.CommentSort
import lo.cafe.winston.data.api.VoteDirection
import lo.cafe.winston.data.db.CollapsedComment
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.model.MoreData
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.repliesListing

/** A comment in the tree. Mutable fields are snapshot state so only the affected row recomposes. */
@Stable
class CommentNode(data: CommentData, val depth: Int, var parent: CommentNode?) {
    var data by mutableStateOf(data)
    var collapsed by mutableStateOf(false)
    val children = mutableListOf<TreeItem>()
}

sealed interface TreeItem {
    data class Node(val node: CommentNode) : TreeItem
    data class More(val more: MoreData, val depth: Int, val parent: CommentNode?) : TreeItem
}

/** One visible row of the comment list. */
sealed interface CommentRowItem {
    val key: String
    val depth: Int
    /** Thread-line continuation per ancestor level (1..depth): true if a later sibling exists at that level. */
    val lines: List<Boolean>
    val threadIndex: Int
    val firstInThread: Boolean
    var lastInThread: Boolean

    data class Comment(
        val node: CommentNode,
        override val depth: Int,
        override val lines: List<Boolean>,
        override val threadIndex: Int,
        override val firstInThread: Boolean,
        override var lastInThread: Boolean = false,
        val isLastChild: Boolean,
    ) : CommentRowItem {
        override val key: String get() = "c_${node.data.id}"
    }

    data class More(
        val more: MoreData,
        val parent: CommentNode?,
        override val depth: Int,
        override val lines: List<Boolean>,
        override val threadIndex: Int,
        override val firstInThread: Boolean,
        override var lastInThread: Boolean = false,
    ) : CommentRowItem {
        override val key: String get() = "m_${more.id}_${more.parentId}"
        val isContinueThread: Boolean get() = more.id == "_" || (more.count == 0 && more.children.isEmpty())
    }
}

/**
 * Port of `PostView` + `PostReplies` loading: post + comment tree, comment sort (per post), "load more", collapse
 * persistence, seen/new comments, highlighted comment, and local updates after replying/editing/deleting.
 */
class PostViewModel(
    val postId: String,
    private val subredditHint: String?,
    val highlightCommentId: String?,
    private val contextDepth: Int?,
) : ViewModel() {
    private val api = appContainer.api
    private val store = appContainer.posts
    private val settings = appContainer.settings
    private val json = appContainer.json

    var post by mutableStateOf(store.get(postId)); private set
    var loading by mutableStateOf(true); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var sort by mutableStateOf(settings.current.commentSortFor(postId)); private set
    var rows by mutableStateOf<List<CommentRowItem>>(emptyList()); private set
    var focused by mutableStateOf(highlightCommentId != null); private set
    var loadingMore by mutableStateOf<Set<String>>(emptySet()); private set

    /** Comment ids seen before this visit; anything else gets the "new" dot. Empty on the first visit. */
    var seenBefore: Set<String>? = null; private set

    private val roots = mutableListOf<TreeItem>()
    private var job: Job? = null
    private val autoCollapsedOnce = HashSet<String>()

    init {
        load()
    }

    fun refresh() {
        refreshing = true
        load()
    }

    fun changeSort(newSort: CommentSort) {
        if (newSort == sort) return
        sort = newSort
        settings.update { s -> s.copy(postPage = s.postPage.copy(postSorts = s.postPage.postSorts + (postId to newSort))) }
        load(silent = true)
    }

    /** "View full conversation": reload without the focused comment. */
    fun showFullConversation() {
        focused = false
        load()
    }

    private fun load(silent: Boolean = false) {
        job?.cancel()
        if (!silent && rows.isEmpty()) loading = true
        error = null
        job = viewModelScope.launch {
            try {
                if (seenBefore == null) seenBefore = store.seenCommentsSnapshot(postId) ?: emptySet()
                val result = api.fetchPostWithComments(
                    postId,
                    post?.subreddit ?: subredditHint,
                    sort,
                    commentId = if (focused) highlightCommentId else null,
                    context = if (focused) (contextDepth ?: 3) else null,
                )
                result.post?.let {
                    store.put(it)
                    post = it
                    store.setSeen(it.id, true)
                    store.saveCommentsCount(it.id, it.numComments)
                }
                roots.clear()
                roots.addAll(buildTree(result.comments, null, 0))
                applyCollapsed()
                rebuildRows()
                store.recordSeenComments(postId, allCommentIds())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load the post"
            } finally {
                loading = false
                refreshing = false
            }
        }
    }

    private fun buildTree(children: List<CommentChild>, parent: CommentNode?, depth: Int): List<TreeItem> = children.map { child ->
        when (child) {
            is CommentChild.Comment -> {
                val node = CommentNode(child.data, depth, parent)
                val replies = child.data.replies.repliesListing(json)
                if (replies != null) {
                    node.children.addAll(buildTree(api.decodeChildren(replies).mapNotNull(api::decodeCommentChild), node, depth + 1))
                }
                TreeItem.Node(node)
            }
            is CommentChild.More -> TreeItem.More(child.data, depth, parent)
        }
    }

    private suspend fun applyCollapsed() {
        val nodes = allNodes()
        val ids = nodes.map { it.data.id }
        val collapsed = runCatching { ids.chunked(500).flatMap { appContainer.db.collapsed().findCollapsed(it) } }.getOrDefault(emptyList()).toSet()
        val collapseAutoMod = settings.current.commentsSection.collapseAutoModerator
        nodes.forEach { node ->
            node.collapsed = node.data.id in collapsed
            if (collapseAutoMod && node.depth == 0 && node.data.author == "AutoModerator" && autoCollapsedOnce.add(node.data.id)) {
                node.collapsed = true
            }
        }
    }

    private fun allNodes(): List<CommentNode> {
        val out = mutableListOf<CommentNode>()
        fun walk(items: List<TreeItem>) {
            items.forEach {
                if (it is TreeItem.Node) {
                    out += it.node
                    walk(it.node.children)
                }
            }
        }
        walk(roots)
        return out
    }

    private fun allCommentIds(): List<String> = allNodes().map { it.data.id }

    /** Flattens the visible tree into rows with thread-line info. */
    private fun rebuildRows() {
        val out = mutableListOf<CommentRowItem>()
        roots.forEachIndexed { threadIndex, root ->
            val start = out.size
            fun visit(item: TreeItem, lines: List<Boolean>, isLast: Boolean) {
                val first = out.size == start
                when (item) {
                    is TreeItem.Node -> {
                        val node = item.node
                        out += CommentRowItem.Comment(node, node.depth, lines, threadIndex, first, isLastChild = isLast)
                        if (!node.collapsed) {
                            val visible = node.children.filter { it !is TreeItem.More || it.more.count > 0 || it.more.id == "_" || it.more.children.isNotEmpty() }
                            visible.forEachIndexed { i, child ->
                                val last = i == visible.lastIndex
                                visit(child, lines + !last, last)
                            }
                        }
                    }
                    is TreeItem.More -> out += CommentRowItem.More(item.more, item.parent, item.depth, lines, threadIndex, first)
                }
            }
            visit(root, emptyList(), true)
            out.lastOrNull()?.lastInThread = true
        }
        rows = out
    }

    fun toggleCollapse(node: CommentNode) {
        node.collapsed = !node.collapsed
        val id = node.data.id
        val collapsed = node.collapsed
        viewModelScope.launch {
            runCatching {
                if (collapsed) appContainer.db.collapsed().insert(CollapsedComment(id)) else appContainer.db.collapsed().delete(id)
            }
        }
        rebuildRows()
    }

    /** Port of `CommentLinkMore`: loads up to 25 children in place; the row stays with the remaining count. */
    fun loadMore(row: CommentRowItem.More) {
        val more = row.more
        if (more.id in loadingMore) return
        val batch = more.children.take(25)
        val remaining = more.children.drop(25)
        loadingMore = loadingMore + more.id
        viewModelScope.launch {
            try {
                val fullname = post?.fullname ?: "t3_$postId"
                val loaded = api.fetchMoreChildren(fullname, batch, sort, more.id)
                val parentList = row.parent?.children ?: roots
                val index = parentList.indexOfFirst { it is TreeItem.More && it.more.id == more.id && it.more.parentId == more.parentId }
                if (index < 0) return@launch
                val byFullname = HashMap<String, CommentNode>()
                row.parent?.let { byFullname[it.data.fullname] = it }
                val topLevel = mutableListOf<TreeItem>()
                loaded.forEach { child ->
                    val parentFullname = when (child) {
                        is CommentChild.Comment -> child.data.parentId
                        is CommentChild.More -> child.data.parentId
                    }
                    val parentNode = parentFullname?.let { byFullname[it] }
                    val isTop = parentNode == null || parentNode == row.parent
                    val depth = if (isTop) row.depth else parentNode!!.depth + 1
                    val item: TreeItem = when (child) {
                        is CommentChild.Comment -> {
                            val node = CommentNode(child.data, depth, if (isTop) row.parent else parentNode)
                            byFullname[child.data.fullname] = node
                            TreeItem.Node(node)
                        }
                        is CommentChild.More -> TreeItem.More(child.data, depth, if (isTop) row.parent else parentNode)
                    }
                    if (isTop) topLevel += item else parentNode!!.children += item
                }
                parentList.removeAt(index)
                parentList.addAll(index, topLevel)
                if (remaining.isNotEmpty()) {
                    parentList.add(index + topLevel.size, TreeItem.More(more.copy(children = remaining, count = (more.count - batch.size).coerceAtLeast(remaining.size)), row.depth, row.parent))
                }
                applyCollapsed()
                rebuildRows()
                store.recordSeenComments(postId, loaded.filterIsInstance<CommentChild.Comment>().map { it.data.id })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message
            } finally {
                loadingMore = loadingMore - more.id
            }
        }
    }

    fun vote(node: CommentNode, up: Boolean) {
        val old = node.data
        val target = if (old.likes == up) null else up
        val delta = (if (target == true) 1 else if (target == false) -1 else 0) - (if (old.likes == true) 1 else if (old.likes == false) -1 else 0)
        node.data = old.copy(likes = target, score = old.score + delta, ups = old.ups + delta)
        viewModelScope.launch {
            val dir = when (target) { true -> VoteDirection.Up; false -> VoteDirection.Down; null -> VoteDirection.None }
            if (runCatching { api.vote(old.fullname, dir) }.isFailure) node.data = old
        }
    }

    fun toggleSave(node: CommentNode) {
        val old = node.data
        node.data = old.copy(saved = !old.saved)
        viewModelScope.launch {
            if (runCatching { api.save(!old.saved, old.fullname) }.isFailure) node.data = old
        }
    }

    fun delete(node: CommentNode, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching { api.delete(node.data.fullname) }.isSuccess
            if (ok) {
                val list = node.parent?.children ?: roots
                list.removeAll { it is TreeItem.Node && it.node === node }
                rebuildRows()
            }
            onResult(ok)
        }
    }

    fun applyEdit(node: CommentNode, updated: CommentData?, text: String) {
        node.data = updated ?: node.data.copy(body = text)
    }

    /** Adds a freshly posted reply under [parent] (or at the top for replies to the post). */
    fun addReply(parent: CommentNode?, reply: CommentData) {
        val withVote = reply.copy(likes = true, score = maxOf(1, reply.score))
        if (parent == null) {
            roots.add(0, TreeItem.Node(CommentNode(withVote, 0, null)))
        } else {
            parent.collapsed = false
            parent.children.add(0, TreeItem.Node(CommentNode(withVote, parent.depth + 1, parent)))
        }
        rebuildRows()
    }

    fun findNode(fullname: String): CommentNode? = allNodes().firstOrNull { it.data.fullname == fullname || it.data.id == fullname }

    fun topLevelIndices(): List<Int> = rows.mapIndexedNotNull { i, row -> if (row.depth == 0 && row is CommentRowItem.Comment) i else null }

    fun isNew(comment: CommentData): Boolean {
        val before = seenBefore ?: return false
        return before.isNotEmpty() && comment.id !in before
    }

    fun postOrNull(): PostData? = post
}

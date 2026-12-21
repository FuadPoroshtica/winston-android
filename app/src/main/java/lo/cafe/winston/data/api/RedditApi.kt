package lo.cafe.winston.data.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import lo.cafe.winston.data.auth.Credential
import lo.cafe.winston.data.model.CommentData
import lo.cafe.winston.data.model.Flair
import lo.cafe.winston.data.model.Listing
import lo.cafe.winston.data.model.MessageData
import lo.cafe.winston.data.model.MoreData
import lo.cafe.winston.data.model.MultiContainer
import lo.cafe.winston.data.model.MultiData
import lo.cafe.winston.data.model.PartialUser
import lo.cafe.winston.data.model.PostData
import lo.cafe.winston.data.model.SubredditData
import lo.cafe.winston.data.model.SubredditRules
import lo.cafe.winston.data.model.Thing
import lo.cafe.winston.data.model.UserData
import lo.cafe.winston.data.net.RedditHttp

/** Sort options for post listings. Port of `SubListingSortOption`. */
@Serializable
enum class PostSort(val apiValue: String, val label: String) {
    Best("best", "Best"),
    Hot("hot", "Hot"),
    New("new", "New"),
    Top("top", "Top"),
    Controversial("controversial", "Controversial"),
    Rising("rising", "Rising"),
}

@Serializable
enum class TopRange(val apiValue: String, val label: String) {
    Hour("hour", "Hour"),
    Day("day", "Day"),
    Week("week", "Week"),
    Month("month", "Month"),
    Year("year", "Year"),
    All("all", "All time"),
}

@Serializable
data class FeedSort(val sort: PostSort = PostSort.Best, val range: TopRange = TopRange.Day) {
    val label: String get() = if (sort == PostSort.Top || sort == PostSort.Controversial) "${sort.label} · ${range.label}" else sort.label
}

/** Comment sort options. Port of `CommentSortOption`. */
@Serializable
enum class CommentSort(val apiValue: String, val label: String) {
    Confidence("confidence", "Best"),
    Top("top", "Top"),
    New("new", "New"),
    Controversial("controversial", "Controversial"),
    Old("old", "Old"),
    QA("qa", "Q&A"),
}

@Serializable
enum class SearchSort(val apiValue: String, val label: String) {
    Relevance("relevance", "Relevance"),
    Hot("hot", "Hot"),
    Top("top", "Top"),
    New("new", "New"),
    Comments("comments", "Comments"),
}

enum class VoteDirection(val apiValue: String) { Up("1"), None("0"), Down("-1") }

/** Post or comment in a mixed listing (saved items, user overview). */
sealed interface MixedItem {
    val fullname: String
    data class PostItem(val post: PostData) : MixedItem { override val fullname get() = post.fullname }
    data class CommentItem(val comment: CommentData) : MixedItem { override val fullname get() = comment.fullname }
}

/** A child in a comment listing: either a real comment or a "load more" stub. */
sealed interface CommentChild {
    data class Comment(val data: CommentData) : CommentChild
    data class More(val data: MoreData) : CommentChild
}

data class Page<T>(val items: List<T>, val after: String?)

data class PostWithComments(val post: PostData?, val comments: List<CommentChild>)

/** All Reddit endpoints Winston uses. Each function mirrors a file in `winston/models/RedditAPI/`. */
class RedditApi(private val http: RedditHttp) {
    private val json get() = http.json

    // region decoding helpers
    fun decodeChildren(listing: Listing?): List<Thing> = listing?.data?.children.orEmpty()

    fun decodePost(thing: Thing): PostData? = thing.data?.let { runCatching { json.decodeFromJsonElement(PostData.serializer(), it) }.getOrNull() }

    fun decodeCommentChild(thing: Thing): CommentChild? {
        val data = thing.data ?: return null
        return when (thing.kind) {
            "t1" -> runCatching { CommentChild.Comment(json.decodeFromJsonElement(CommentData.serializer(), data)) }.getOrNull()
            "more" -> runCatching { CommentChild.More(json.decodeFromJsonElement(MoreData.serializer(), data)) }.getOrNull()
            else -> null
        }
    }

    fun decodeMixed(thing: Thing): MixedItem? {
        val data = thing.data ?: return null
        return when (thing.kind) {
            "t3" -> runCatching { MixedItem.PostItem(json.decodeFromJsonElement(PostData.serializer(), data)) }.getOrNull()
            "t1" -> runCatching { MixedItem.CommentItem(json.decodeFromJsonElement(CommentData.serializer(), data)) }.getOrNull()
            else -> null
        }
    }

    fun decodeListing(element: JsonElement): Listing = json.decodeFromJsonElement(Listing.serializer(), element)
    // endregion

    // region user
    suspend fun fetchMe(credential: Credential? = null): UserData =
        http.get("/api/v1/me", deserializer = UserData.serializer(), credential = credential)

    suspend fun fetchUser(name: String): UserData? {
        val thing = http.get("/user/$name/about.json", deserializer = Thing.serializer())
        return thing.data?.let { runCatching { json.decodeFromJsonElement(UserData.serializer(), it) }.getOrNull() }
    }

    enum class UserContent(val path: String) { Overview("overview"), Posts("submitted"), Comments("comments"), Saved("saved"), Upvoted("upvoted"), Downvoted("downvoted"), Hidden("hidden") }

    suspend fun fetchUserContent(name: String, content: UserContent, after: String? = null, sort: String? = null): Page<MixedItem> {
        val listing = http.get(
            "/user/$name/${content.path}.json",
            mapOf("after" to after, "limit" to "25", "sort" to sort, "sr_detail" to "1"),
            Listing.serializer(),
        )
        return Page(decodeChildren(listing).mapNotNull(::decodeMixed), listing.data?.after)
    }

    /** Batch avatar lookup. Port of `fetchUsers` (`/api/user_data_by_account_ids`). */
    suspend fun fetchUsersByFullnames(fullnames: List<String>): Map<String, PartialUser> {
        if (fullnames.isEmpty()) return emptyMap()
        return http.get(
            "/api/user_data_by_account_ids",
            mapOf("ids" to fullnames.joinToString(",")),
            MapSerializer(String.serializer(), PartialUser.serializer()),
        )
    }

    suspend fun searchUsers(query: String): List<UserData> {
        val listing = http.get("/users/search", mapOf("q" to query, "limit" to "25", "sort" to "relevance", "typeahead_active" to "true"), Listing.serializer())
        return decodeChildren(listing).mapNotNull { thing ->
            thing.data?.let { runCatching { json.decodeFromJsonElement(UserData.serializer(), it) }.getOrNull() }
        }.filter { it.isSuspended != true && it.name.isNotEmpty() }
    }
    // endregion

    // region subreddits
    /** Fetches every subscribed subreddit (paginated 100 at a time). Port of `fetchSubs`. */
    suspend fun fetchSubscriptions(): List<SubredditData> {
        val result = mutableListOf<SubredditData>()
        var after: String? = null
        var pages = 0
        do {
            val listing = http.get(
                "/subreddits/mine/subscriber.json",
                mapOf("limit" to "100", "after" to after, "count" to result.size.toString(), "sr_detail" to "1"),
                Listing.serializer(),
            )
            decodeChildren(listing).forEach { thing ->
                thing.data?.let { runCatching { json.decodeFromJsonElement(SubredditData.serializer(), it) }.getOrNull() }?.let(result::add)
            }
            after = listing.data?.after
            pages++
        } while (after != null && pages < 30)
        return result
    }

    suspend fun fetchSubreddit(name: String): SubredditData? {
        val thing = http.get("/r/$name/about.json", deserializer = Thing.serializer())
        return thing.data?.let { runCatching { json.decodeFromJsonElement(SubredditData.serializer(), it) }.getOrNull() }
    }

    suspend fun fetchSubredditRules(name: String): SubredditRules =
        http.get("/r/$name/about/rules.json", deserializer = SubredditRules.serializer())

    suspend fun fetchFlairs(name: String): List<Flair> =
        runCatching { http.get("/r/$name/api/link_flair_v2", deserializer = ListSerializer(Flair.serializer())) }.getOrDefault(emptyList())

    suspend fun searchSubreddits(query: String, includeNsfw: Boolean = true): List<SubredditData> {
        val listing = http.get(
            "/subreddits/search",
            mapOf("q" to query, "limit" to "25", "sort" to "relevance", "include_over_18" to if (includeNsfw) "on" else null, "typeahead_active" to "true"),
            Listing.serializer(),
        )
        return decodeChildren(listing).mapNotNull { thing ->
            thing.data?.let { runCatching { json.decodeFromJsonElement(SubredditData.serializer(), it) }.getOrNull() }
        }
    }

    suspend fun subscribe(subscribe: Boolean, subredditFullname: String) {
        http.post(
            "/api/subscribe",
            mapOf("action" to if (subscribe) "sub" else "unsub", "sr" to subredditFullname, "skip_initial_defaults" to "true", "action_source" to "o"),
        )
    }

    suspend fun subscribeByName(subscribe: Boolean, names: List<String>) {
        http.post(
            "/api/subscribe",
            mapOf("action" to if (subscribe) "sub" else "unsub", "sr_name" to names.joinToString(","), "skip_initial_defaults" to "true", "action_source" to "o"),
        )
    }

    suspend fun favorite(favorite: Boolean, subredditName: String) {
        http.post("/api/favorite", mapOf("make_favorite" to favorite.toString(), "sr_name" to subredditName))
    }
    // endregion

    // region posts
    /**
     * Port of `fetchSubPosts`/`buildSubID`. [feedId] is "home" (front page), "popular", "all",
     * "saved", a subreddit name, or a full path such as `/user/x/m/multi`.
     */
    suspend fun fetchPosts(feedId: String, sort: FeedSort, after: String?, limit: Int, username: String?): Page<PostData> {
        val base = feedBasePath(feedId, username)
        val listing = http.get(
            "$base${sort.sort.apiValue}.json",
            mapOf(
                "limit" to limit.toString(),
                "after" to after,
                "t" to if (sort.sort == PostSort.Top || sort.sort == PostSort.Controversial) sort.range.apiValue else null,
                "sr_detail" to "1",
            ),
            Listing.serializer(),
        )
        return Page(decodeChildren(listing).mapNotNull(::decodePost), listing.data?.after)
    }

    suspend fun fetchSaved(username: String, after: String?, limit: Int): Page<MixedItem> {
        val listing = http.get("/user/$username/saved.json", mapOf("limit" to limit.toString(), "after" to after, "sr_detail" to "1"), Listing.serializer())
        return Page(decodeChildren(listing).mapNotNull(::decodeMixed), listing.data?.after)
    }

    suspend fun searchPosts(feedId: String?, query: String, sort: SearchSort, after: String?, limit: Int, username: String?): Page<PostData> {
        val restrict = feedId != null && feedId !in setOf("home", "popular", "all", "")
        val base = if (feedId == null || !restrict) "/" else feedBasePath(feedId, username)
        val listing = http.get(
            "${base}search.json",
            mapOf(
                "q" to query,
                "restrict_sr" to if (restrict) "on" else null,
                "sort" to sort.apiValue,
                "limit" to limit.toString(),
                "after" to after,
                "type" to "link",
                "sr_detail" to "1",
            ),
            Listing.serializer(),
        )
        return Page(decodeChildren(listing).mapNotNull(::decodePost), listing.data?.after)
    }

    private fun feedBasePath(feedId: String, username: String?): String = when {
        feedId == "home" || feedId.isEmpty() -> "/"
        feedId == "saved" -> "/user/${username ?: "me"}/saved/"
        feedId.startsWith("/") -> feedId.trimEnd('/') + "/"
        else -> "/r/$feedId/"
    }

    suspend fun fetchPostsByFullname(fullnames: List<String>): List<PostData> {
        if (fullnames.isEmpty()) return emptyList()
        val listing = http.get("/api/info", mapOf("id" to fullnames.joinToString(",")), Listing.serializer())
        return decodeChildren(listing).mapNotNull(::decodePost)
    }

    /** Port of `fetchPost` (comments endpoint). [commentId] focuses a single thread (with context). */
    suspend fun fetchPostWithComments(postId: String, subreddit: String?, sort: CommentSort, commentId: String? = null, context: Int? = null): PostWithComments {
        val id = postId.removePrefix("t3_")
        val focus = commentId?.removePrefix("t1_")?.let { "/comment/$it" }.orEmpty()
        val prefix = if (subreddit.isNullOrBlank()) "" else "/r/$subreddit"
        val raw = http.getRaw(
            "$prefix/comments/$id$focus.json",
            mapOf("sort" to sort.apiValue, "limit" to "100", "depth" to "15", "context" to context?.toString(), "sr_detail" to "1"),
        )
        val array = json.parseToJsonElement(raw).jsonArray
        val postListing = array.getOrNull(0)?.let(::decodeListing)
        val commentListing = array.getOrNull(1)?.let(::decodeListing)
        val post = decodeChildren(postListing).firstOrNull()?.let(::decodePost)
        val comments = decodeChildren(commentListing).mapNotNull(::decodeCommentChild)
        return PostWithComments(post, comments)
    }

    @Serializable
    private data class MoreChildrenResponse(val json: MoreChildrenJson? = null)

    @Serializable
    private data class MoreChildrenJson(val errors: JsonArray? = null, val data: MoreChildrenData? = null)

    @Serializable
    private data class MoreChildrenData(val things: List<Thing> = emptyList())

    /** Port of `fetchMoreReplies` (`/api/morechildren`). Returns a flat list; callers rebuild the tree via parent ids. */
    suspend fun fetchMoreChildren(postFullname: String, children: List<String>, sort: CommentSort, moreId: String?): List<CommentChild> {
        if (children.isEmpty()) return emptyList()
        val response = http.get(
            "/api/morechildren.json",
            mapOf(
                "api_type" to "json",
                "children" to children.take(100).joinToString(","),
                "link_id" to postFullname,
                "sort" to sort.apiValue,
                "limit_children" to "false",
                "depth" to "35",
                "id" to moreId,
            ),
            MoreChildrenResponse.serializer(),
        )
        return response.json?.data?.things.orEmpty().mapNotNull(::decodeCommentChild)
    }

    suspend fun hide(hide: Boolean, fullnames: List<String>) {
        if (fullnames.isEmpty()) return
        http.post(if (hide) "/api/hide" else "/api/unhide", mapOf("id" to fullnames.joinToString(",")))
    }

    @Serializable
    data class SubmitResult(val url: String? = null, val id: String? = null, val name: String? = null)

    @Serializable
    private data class SubmitResponse(val json: SubmitJson? = null)

    @Serializable
    private data class SubmitJson(val errors: JsonArray? = null, val data: SubmitResult? = null)

    enum class SubmitKind(val apiValue: String) { Text("self"), Link("link"), Image("image"), Video("video") }

    suspend fun submitPost(
        subreddit: String,
        title: String,
        kind: SubmitKind,
        text: String? = null,
        url: String? = null,
        flairId: String? = null,
        flairText: String? = null,
        nsfw: Boolean = false,
        spoiler: Boolean = false,
        sendReplies: Boolean = true,
    ): SubmitResult {
        val response = http.post(
            "/api/submit",
            mapOf(
                "api_type" to "json",
                "sr" to subreddit,
                "title" to title,
                "kind" to kind.apiValue,
                "text" to text,
                "url" to url,
                "flair_id" to flairId,
                "flair_text" to flairText,
                "nsfw" to nsfw.toString(),
                "spoiler" to spoiler.toString(),
                "sendreplies" to sendReplies.toString(),
                "resubmit" to "true",
            ),
            SubmitResponse.serializer(),
        )
        apiErrors(response.json?.errors)?.let { throw java.io.IOException(it) }
        return response.json?.data ?: SubmitResult()
    }
    // endregion

    // region shared actions
    suspend fun vote(fullname: String, direction: VoteDirection) {
        http.post("/api/vote", mapOf("dir" to direction.apiValue, "id" to fullname, "api_type" to "json"))
    }

    suspend fun save(save: Boolean, fullname: String) {
        http.post(if (save) "/api/save" else "/api/unsave", mapOf("id" to fullname))
    }

    suspend fun delete(fullname: String) {
        http.post("/api/del", mapOf("id" to fullname))
    }

    @Serializable
    private data class ThingsResponse(val json: ThingsJson? = null)

    @Serializable
    private data class ThingsJson(val errors: JsonArray? = null, val data: ThingsData? = null)

    @Serializable
    private data class ThingsData(val things: List<Thing> = emptyList())

    /** Port of `newReply`. Returns the created comment so the UI can insert it immediately. */
    suspend fun reply(parentFullname: String, text: String): CommentData? {
        val response = http.post(
            "/api/comment",
            mapOf("api_type" to "json", "text" to text, "thing_id" to parentFullname),
            ThingsResponse.serializer(),
        )
        apiErrors(response.json?.errors)?.let { throw java.io.IOException(it) }
        val thing = response.json?.data?.things?.firstOrNull() ?: return null
        return thing.data?.let { runCatching { json.decodeFromJsonElement(CommentData.serializer(), it) }.getOrNull() }
    }

    /** Port of `edit` (`/api/editusertext`). */
    suspend fun edit(fullname: String, text: String) {
        val response = http.post(
            "/api/editusertext",
            mapOf("api_type" to "json", "text" to text, "thing_id" to fullname),
            ThingsResponse.serializer(),
        )
        apiErrors(response.json?.errors)?.let { throw java.io.IOException(it) }
    }

    /** Reddit reports failures as `json.errors`, a list of `[CODE, message, field]` arrays, with HTTP 200. */
    private fun apiErrors(errors: JsonArray?): String? = errors?.takeIf { it.isNotEmpty() }?.joinToString("; ") { error ->
        ((error as? JsonArray)?.getOrNull(1) as? JsonPrimitive)?.contentOrNull ?: error.toString()
    }

    suspend fun report(fullname: String, reason: String) {
        http.post("/api/report", mapOf("api_type" to "json", "thing_id" to fullname, "reason" to reason))
    }
    // endregion

    // region inbox
    suspend fun fetchInbox(after: String? = null, markRead: Boolean = false): Page<MessageData> {
        val listing = http.get(
            "/message/inbox.json",
            mapOf("mark" to markRead.toString(), "limit" to "25", "show" to "all", "sr_detail" to "1", "after" to after),
            Listing.serializer(),
        )
        val messages = decodeChildren(listing).mapNotNull { thing ->
            thing.data?.let { runCatching { json.decodeFromJsonElement(MessageData.serializer(), it) }.getOrNull() }
        }
        return Page(messages, listing.data?.after)
    }

    suspend fun markMessageRead(fullname: String, read: Boolean) {
        http.post(if (read) "/api/read_message" else "/api/unread_message", mapOf("id" to fullname))
    }

    suspend fun markAllRead() {
        http.post("/api/read_all_messages")
    }

    suspend fun sendMessage(to: String, subject: String, text: String) {
        val response = http.post(
            "/api/compose",
            mapOf("api_type" to "json", "to" to to, "subject" to subject, "text" to text),
            ThingsResponse.serializer(),
        )
        apiErrors(response.json?.errors)?.let { throw java.io.IOException(it) }
    }
    // endregion

    // region multis
    suspend fun fetchMyMultis(): List<MultiData> =
        http.get("/api/multi/mine", mapOf("expand_srs" to "true"), ListSerializer(MultiContainer.serializer())).mapNotNull { it.data }

    suspend fun fetchMulti(path: String): MultiData? =
        http.get("/api/multi${path.trimEnd('/')}", mapOf("expand_srs" to "true"), MultiContainer.serializer()).data

    suspend fun deleteMulti(path: String) {
        http.delete("/api/multi${path.trimEnd('/')}")
    }

    suspend fun copyMulti(username: String, from: String, to: String) {
        http.post("/api/multi/copy", mapOf("from" to "/user/$username/m/$from", "to" to "/user/$username/m/$to"))
    }

    suspend fun updateMulti(username: String, name: String, displayName: String, subreddits: List<String>, description: String = "", keyColor: String? = null, visibility: String = "private") {
        val model: JsonObject = buildJsonObject {
            put("description_md", description)
            put("display_name", displayName)
            if (keyColor != null) put("key_color", keyColor)
            put("visibility", visibility)
            put("subreddits", buildJsonArray { subreddits.forEach { add(buildJsonObject { put("name", it) }) } })
        }
        http.put("/api/multi/user/$username/m/$name", mapOf("model" to model.toString()))
    }

    suspend fun addSubredditToMulti(multiPath: String, subreddit: String) {
        val model = buildJsonObject { put("name", subreddit) }
        http.put("/api/multi${multiPath.trimEnd('/')}/r/$subreddit", mapOf("model" to model.toString()))
    }
    // endregion

    // region raw element helpers used by tests
    fun parseArray(raw: String): JsonArray = json.parseToJsonElement(raw).jsonArray
    fun parseObject(raw: String): JsonObject = json.parseToJsonElement(raw).jsonObject
    // endregion
}

package lo.cafe.winston.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * JSON models for the Reddit API. Fields mirror the ones Winston (iOS) reads.
 * Everything is nullable or defaulted because Reddit omits fields freely.
 * Requests are made with `raw_json=1`, so strings are not HTML-escaped.
 */

@Serializable
data class Thing(
    val kind: String? = null,
    val data: JsonElement? = null,
)

@Serializable
data class Listing(
    val kind: String? = null,
    val data: ListingData? = null,
)

@Serializable
data class ListingData(
    val after: String? = null,
    val before: String? = null,
    val dist: Int? = null,
    val children: List<Thing> = emptyList(),
)

@Serializable
data class ImageSource(
    val url: String = "",
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class PreviewImage(
    val source: ImageSource? = null,
    val resolutions: List<ImageSource> = emptyList(),
    val variants: PreviewVariants? = null,
    val id: String? = null,
)

@Serializable
data class PreviewVariants(
    val gif: PreviewImage? = null,
    val mp4: PreviewImage? = null,
    val nsfw: PreviewImage? = null,
    val obfuscated: PreviewImage? = null,
)

@Serializable
data class Preview(
    val images: List<PreviewImage> = emptyList(),
    val enabled: Boolean? = null,
    @SerialName("reddit_video_preview") val redditVideoPreview: RedditVideo? = null,
)

@Serializable
data class RedditVideo(
    @SerialName("fallback_url") val fallbackUrl: String? = null,
    @SerialName("hls_url") val hlsUrl: String? = null,
    @SerialName("dash_url") val dashUrl: String? = null,
    @SerialName("scrubber_media_url") val scrubberMediaUrl: String? = null,
    val height: Int? = null,
    val width: Int? = null,
    val duration: Int? = null,
    @SerialName("is_gif") val isGif: Boolean? = null,
)

@Serializable
data class OEmbed(
    @SerialName("provider_name") val providerName: String? = null,
    @SerialName("provider_url") val providerUrl: String? = null,
    val title: String? = null,
    val type: String? = null,
    val html: String? = null,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    @SerialName("thumbnail_width") val thumbnailWidth: Int? = null,
    @SerialName("thumbnail_height") val thumbnailHeight: Int? = null,
    @SerialName("author_name") val authorName: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class Media(
    @SerialName("reddit_video") val redditVideo: RedditVideo? = null,
    val oembed: OEmbed? = null,
    val type: String? = null,
)

@Serializable
data class MediaMetadataSource(
    val u: String? = null,
    val gif: String? = null,
    val mp4: String? = null,
    val x: Int? = null,
    val y: Int? = null,
)

@Serializable
data class MediaMetadata(
    val status: String? = null,
    val e: String? = null,
    val m: String? = null,
    val s: MediaMetadataSource? = null,
    val p: List<MediaMetadataSource> = emptyList(),
    val id: String? = null,
)

@Serializable
data class GalleryItem(
    @SerialName("media_id") val mediaId: String = "",
    val id: Long? = null,
    val caption: String? = null,
    @SerialName("outbound_url") val outboundUrl: String? = null,
)

@Serializable
data class GalleryData(
    val items: List<GalleryItem> = emptyList(),
)

@Serializable
data class FlairRichtext(
    val e: String? = null,
    val t: String? = null,
    val u: String? = null,
    val a: String? = null,
)

@Serializable
data class SubredditDetail(
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("icon_img") val iconImg: String? = null,
    @SerialName("community_icon") val communityIcon: String? = null,
    @SerialName("key_color") val keyColor: String? = null,
    @SerialName("primary_color") val primaryColor: String? = null,
)

@Serializable
data class PostData(
    val id: String = "",
    val name: String = "",
    val title: String = "",
    val subreddit: String = "",
    @SerialName("subreddit_id") val subredditId: String? = null,
    @SerialName("subreddit_name_prefixed") val subredditNamePrefixed: String? = null,
    val author: String = "",
    @SerialName("author_fullname") val authorFullname: String? = null,
    @SerialName("author_flair_text") val authorFlairText: String? = null,
    @SerialName("created_utc") val createdUtc: Double = 0.0,
    val score: Int = 0,
    val ups: Int = 0,
    val downs: Int = 0,
    @SerialName("upvote_ratio") val upvoteRatio: Double? = null,
    @SerialName("num_comments") val numComments: Int = 0,
    val likes: Boolean? = null,
    val saved: Boolean = false,
    val hidden: Boolean = false,
    val clicked: Boolean = false,
    val visited: Boolean = false,
    @SerialName("over_18") val over18: Boolean = false,
    val spoiler: Boolean = false,
    val stickied: Boolean = false,
    val pinned: Boolean = false,
    val locked: Boolean = false,
    val archived: Boolean = false,
    @SerialName("is_self") val isSelf: Boolean = false,
    @SerialName("is_video") val isVideo: Boolean = false,
    @SerialName("is_gallery") val isGallery: Boolean? = null,
    val selftext: String = "",
    @SerialName("selftext_html") val selftextHtml: String? = null,
    val url: String? = null,
    @SerialName("url_overridden_by_dest") val urlOverriddenByDest: String? = null,
    val domain: String? = null,
    val permalink: String = "",
    val thumbnail: String? = null,
    @SerialName("thumbnail_width") val thumbnailWidth: Int? = null,
    @SerialName("thumbnail_height") val thumbnailHeight: Int? = null,
    val preview: Preview? = null,
    val media: Media? = null,
    @SerialName("secure_media") val secureMedia: Media? = null,
    @SerialName("media_metadata") val mediaMetadata: Map<String, MediaMetadata>? = null,
    @SerialName("gallery_data") val galleryData: GalleryData? = null,
    @SerialName("crosspost_parent_list") val crosspostParentList: List<PostData>? = null,
    @SerialName("crosspost_parent") val crosspostParent: String? = null,
    @SerialName("link_flair_text") val linkFlairText: String? = null,
    @SerialName("link_flair_background_color") val linkFlairBackgroundColor: String? = null,
    @SerialName("link_flair_text_color") val linkFlairTextColor: String? = null,
    @SerialName("link_flair_richtext") val linkFlairRichtext: List<FlairRichtext>? = null,
    @SerialName("link_flair_template_id") val linkFlairTemplateId: String? = null,
    val distinguished: String? = null,
    val edited: JsonElement? = null,
    val gilded: Int = 0,
    @SerialName("total_awards_received") val totalAwardsReceived: Int = 0,
    @SerialName("num_crossposts") val numCrossposts: Int = 0,
    @SerialName("removed_by_category") val removedByCategory: String? = null,
    @SerialName("sr_detail") val srDetail: SubredditDetail? = null,
    @SerialName("post_hint") val postHint: String? = null,
    @SerialName("suggested_sort") val suggestedSort: String? = null,
) {
    val fullname: String get() = name.ifEmpty { "t3_$id" }
    val editedAt: Double? get() = edited.asEditedTimestamp()
    val isNsfwOrSpoiler: Boolean get() = over18 || spoiler
    val destinationUrl: String? get() = urlOverriddenByDest ?: url
    val permalinkUrl: String get() = "https://www.reddit.com$permalink"
    val effectiveMedia: Media? get() = secureMedia ?: media
}

@Serializable
data class MoreData(
    val count: Int = 0,
    val name: String = "",
    val id: String = "",
    @SerialName("parent_id") val parentId: String = "",
    val depth: Int = 0,
    val children: List<String> = emptyList(),
)

@Serializable
data class CommentData(
    val id: String = "",
    val name: String = "",
    val author: String = "",
    @SerialName("author_fullname") val authorFullname: String? = null,
    @SerialName("author_flair_text") val authorFlairText: String? = null,
    @SerialName("author_flair_richtext") val authorFlairRichtext: List<FlairRichtext>? = null,
    val body: String = "",
    @SerialName("body_html") val bodyHtml: String? = null,
    @SerialName("created_utc") val createdUtc: Double = 0.0,
    val score: Int = 0,
    val ups: Int = 0,
    val likes: Boolean? = null,
    val saved: Boolean = false,
    @SerialName("score_hidden") val scoreHidden: Boolean = false,
    val stickied: Boolean = false,
    val locked: Boolean = false,
    val archived: Boolean = false,
    val distinguished: String? = null,
    @SerialName("is_submitter") val isSubmitter: Boolean = false,
    val edited: JsonElement? = null,
    val depth: Int? = null,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("link_id") val linkId: String? = null,
    val permalink: String? = null,
    val replies: JsonElement? = null,
    val collapsed: Boolean = false,
    @SerialName("collapsed_reason") val collapsedReason: String? = null,
    val controversiality: Int = 0,
    val gilded: Int = 0,
    val subreddit: String? = null,
    @SerialName("subreddit_id") val subredditId: String? = null,
    @SerialName("subreddit_name_prefixed") val subredditNamePrefixed: String? = null,
    @SerialName("link_title") val linkTitle: String? = null,
    @SerialName("link_permalink") val linkPermalink: String? = null,
    @SerialName("link_author") val linkAuthor: String? = null,
    @SerialName("link_url") val linkUrl: String? = null,
    @SerialName("num_comments") val numComments: Int? = null,
    @SerialName("over_18") val over18: Boolean = false,
) {
    val fullname: String get() = name.ifEmpty { "t1_$id" }
    val editedAt: Double? get() = edited.asEditedTimestamp()
    val isDeleted: Boolean get() = author == "[deleted]" && (body == "[deleted]" || body == "[removed]")
    /** Post id (without t3_ prefix) this comment belongs to. */
    val postId: String? get() = linkId?.removePrefix("t3_")
}

@Serializable
data class SubredditData(
    val id: String = "",
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    @SerialName("display_name_prefixed") val displayNamePrefixed: String? = null,
    val title: String? = null,
    @SerialName("public_description") val publicDescription: String? = null,
    val description: String? = null,
    @SerialName("description_html") val descriptionHtml: String? = null,
    val subscribers: Int? = null,
    @SerialName("active_user_count") val activeUserCount: Int? = null,
    @SerialName("accounts_active") val accountsActive: Int? = null,
    @SerialName("icon_img") val iconImg: String? = null,
    @SerialName("community_icon") val communityIcon: String? = null,
    @SerialName("banner_img") val bannerImg: String? = null,
    @SerialName("banner_background_image") val bannerBackgroundImage: String? = null,
    @SerialName("mobile_banner_image") val mobileBannerImage: String? = null,
    @SerialName("header_img") val headerImg: String? = null,
    @SerialName("key_color") val keyColor: String? = null,
    @SerialName("primary_color") val primaryColor: String? = null,
    @SerialName("banner_background_color") val bannerBackgroundColor: String? = null,
    val over18: Boolean? = null,
    @SerialName("user_is_subscriber") val userIsSubscriber: Boolean? = null,
    @SerialName("user_has_favorited") val userHasFavorited: Boolean? = null,
    @SerialName("user_is_moderator") val userIsModerator: Boolean? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    val url: String? = null,
    @SerialName("subreddit_type") val subredditType: String? = null,
    @SerialName("submission_type") val submissionType: String? = null,
    @SerialName("allow_images") val allowImages: Boolean? = null,
    @SerialName("allow_galleries") val allowGalleries: Boolean? = null,
    @SerialName("allow_videos") val allowVideos: Boolean? = null,
    @SerialName("link_flair_enabled") val linkFlairEnabled: Boolean? = null,
) {
    val fullname: String get() = name.ifEmpty { "t5_$id" }
    val iconUrl: String? get() = (communityIcon?.takeIf { it.isNotBlank() } ?: iconImg?.takeIf { it.isNotBlank() })
    val bannerUrl: String? get() = (bannerBackgroundImage?.takeIf { it.isNotBlank() }
        ?: mobileBannerImage?.takeIf { it.isNotBlank() }
        ?: bannerImg?.takeIf { it.isNotBlank() })
    val activeUsers: Int? get() = activeUserCount ?: accountsActive
    val color: String? get() = keyColor?.takeIf { it.isNotBlank() } ?: primaryColor?.takeIf { it.isNotBlank() }
}

@Serializable
data class UserSubreddit(
    @SerialName("display_name") val displayName: String? = null,
    val title: String? = null,
    @SerialName("public_description") val publicDescription: String? = null,
    @SerialName("icon_img") val iconImg: String? = null,
    @SerialName("banner_img") val bannerImg: String? = null,
    val subscribers: Int? = null,
    val over18: Boolean? = null,
)

@Serializable
data class UserData(
    val id: String? = null,
    val name: String = "",
    @SerialName("icon_img") val iconImg: String? = null,
    @SerialName("snoovatar_img") val snoovatarImg: String? = null,
    @SerialName("total_karma") val totalKarma: Int? = null,
    @SerialName("link_karma") val linkKarma: Int? = null,
    @SerialName("comment_karma") val commentKarma: Int? = null,
    @SerialName("awarder_karma") val awarderKarma: Int? = null,
    @SerialName("awardee_karma") val awardeeKarma: Int? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    @SerialName("is_gold") val isGold: Boolean? = null,
    @SerialName("is_mod") val isMod: Boolean? = null,
    @SerialName("is_employee") val isEmployee: Boolean? = null,
    @SerialName("has_verified_email") val hasVerifiedEmail: Boolean? = null,
    @SerialName("is_suspended") val isSuspended: Boolean? = null,
    @SerialName("inbox_count") val inboxCount: Int? = null,
    @SerialName("has_mail") val hasMail: Boolean? = null,
    val subreddit: UserSubreddit? = null,
    @SerialName("is_friend") val isFriend: Boolean? = null,
    @SerialName("accept_followers") val acceptFollowers: Boolean? = null,
) {
    val avatarUrl: String? get() = listOf(subreddit?.iconImg, iconImg, snoovatarImg)
        .firstOrNull { !it.isNullOrBlank() }
        ?.let { cleanImageUrl(it) }
    val bannerUrl: String? get() = subreddit?.bannerImg?.takeIf { it.isNotBlank() }?.let { cleanImageUrl(it) }
}

@Serializable
data class MessageData(
    val id: String = "",
    val name: String = "",
    val author: String? = null,
    val subject: String? = null,
    val body: String = "",
    @SerialName("body_html") val bodyHtml: String? = null,
    @SerialName("created_utc") val createdUtc: Double = 0.0,
    @SerialName("new") val isNew: Boolean = false,
    @SerialName("was_comment") val wasComment: Boolean = false,
    val context: String? = null,
    @SerialName("link_title") val linkTitle: String? = null,
    val subreddit: String? = null,
    @SerialName("subreddit_name_prefixed") val subredditNamePrefixed: String? = null,
    val dest: String? = null,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("first_message_name") val firstMessageName: String? = null,
    val type: String? = null,
    val distinguished: String? = null,
    val likes: Boolean? = null,
    val score: Int? = null,
    @SerialName("num_comments") val numComments: Int? = null,
    @SerialName("sr_detail") val srDetail: SubredditDetail? = null,
)

@Serializable
data class MultiSubreddit(
    val name: String = "",
    val data: SubredditData? = null,
)

@Serializable
data class MultiData(
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val path: String = "",
    @SerialName("icon_url") val iconUrl: String? = null,
    @SerialName("key_color") val keyColor: String? = null,
    val subreddits: List<MultiSubreddit> = emptyList(),
    @SerialName("description_md") val descriptionMd: String? = null,
    val visibility: String? = null,
    @SerialName("can_edit") val canEdit: Boolean? = null,
    @SerialName("num_subscribers") val numSubscribers: Int? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    val owner: String? = null,
    val over18: Boolean? = null,
)

@Serializable
data class MultiContainer(
    val kind: String? = null,
    val data: MultiData? = null,
)

@Serializable
data class Flair(
    val id: String = "",
    val type: String? = null,
    val text: String? = null,
    @SerialName("text_editable") val textEditable: Boolean? = null,
    @SerialName("text_color") val textColor: String? = null,
    @SerialName("background_color") val backgroundColor: String? = null,
    @SerialName("mod_only") val modOnly: Boolean? = null,
    @SerialName("css_class") val cssClass: String? = null,
)

@Serializable
data class SubredditRule(
    val kind: String? = null,
    val description: String? = null,
    @SerialName("short_name") val shortName: String? = null,
    @SerialName("violation_reason") val violationReason: String? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    val priority: Int? = null,
)

@Serializable
data class SubredditRules(
    val rules: List<SubredditRule> = emptyList(),
    @SerialName("site_rules") val siteRules: List<String> = emptyList(),
)

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val scope: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    val error: String? = null,
)

@Serializable
data class PartialUser(
    val name: String? = null,
    @SerialName("created_utc") val createdUtc: Double? = null,
    @SerialName("link_karma") val linkKarma: Int? = null,
    @SerialName("comment_karma") val commentKarma: Int? = null,
    @SerialName("profile_img") val profileImg: String? = null,
    @SerialName("profile_color") val profileColor: String? = null,
    @SerialName("profile_over_18") val profileOver18: Boolean? = null,
)

/** `edited` is `false` or an epoch timestamp. */
fun JsonElement?.asEditedTimestamp(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    if (p.booleanOrNull != null) return null
    return p.doubleOrNull
}

/** Reddit sometimes returns image URLs with query strings that break caching or with HTML-escaped ampersands. */
fun cleanImageUrl(url: String): String = url.replace("&amp;", "&")

/** Strips the query string. Used for avatars, like Winston's `rootURL`. */
fun rootUrl(url: String): String = url.substringBefore('?')

fun JsonElement?.repliesListing(json: kotlinx.serialization.json.Json): Listing? {
    val obj = this as? JsonObject ?: return null
    return runCatching { json.decodeFromJsonElement(Listing.serializer(), obj) }.getOrNull()
}

fun JsonElement?.isJsonArray(): Boolean = this is JsonArray

fun JsonElement.objOrNull(): JsonObject? = runCatching { this.jsonObject }.getOrNull()

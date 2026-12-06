package kz.siva.app.feature.social

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kz.siva.app.net.ApiJson

/* «Студент ағыны» API shapes (studenthub-platform docs/api/social.md, backend/internal/social feed.go, comments.go,
   polls.go, mutes.go). Parsed leniently with the app's ApiJson: unknown keys ignored, a missing field reads as its
   default. Field names are the server's snake_case. */

@Serializable data class SocialTopic(
    val slug: String = "", @SerialName("title_kk") val titleKk: String = "", @SerialName("title_ru") val titleRu: String = "",
    val icon: String = "", val followed: Boolean = false, @SerialName("post_count") val postCount: Int = 0,
)

@Serializable data class SocialTopicRef(
    val slug: String = "", @SerialName("title_kk") val titleKk: String = "", @SerialName("title_ru") val titleRu: String = "",
)

@Serializable data class SocialAuthor(
    val type: String = "user", val name: String = "", val handle: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null, val verified: Boolean = false,
)

@Serializable data class SocialImage(val url: String = "", val w: Int = 0, val h: Int = 0)
@Serializable data class SocialLink(val url: String = "", val title: String = "", val domain: String = "")
@Serializable data class PostCounts(val up: Int = 0, val down: Int = 0, val likes: Int = 0, val comments: Int = 0)
@Serializable data class PostMy(val vote: Int = 0, val liked: Boolean = false, val saved: Boolean = false, @SerialName("is_author") val isAuthor: Boolean = false)
@Serializable data class SocialAlsoIn(val name: String = "", val handle: String? = null, val url: String? = null)
@Serializable data class PostWhy(val code: String = "", @SerialName("text_kk") val textKk: String = "", @SerialName("text_ru") val textRu: String = "")

/** what the author of a held or removed item sees (Deviation 31) */
@Serializable data class SocialModeration(
    val hold: String? = null, val reason: String? = null, val appeal: String = "none", @SerialName("can_appeal") val canAppeal: Boolean = false,
)

/** votes and total are null while the viewer may not see the results */
@Serializable data class PollOption(val id: Long = 0, val text: String = "", val votes: Int? = null)
@Serializable data class SocialPoll(
    val options: List<PollOption> = emptyList(), val total: Int? = null, @SerialName("closes_at") val closesAt: String = "",
    val closed: Boolean = false, @SerialName("my_choice") val myChoice: Long? = null,
)

@Serializable data class SocialPost(
    val id: String = "", val kind: String = "student", val author: SocialAuthor = SocialAuthor(), val topic: SocialTopicRef = SocialTopicRef(),
    val title: String? = null, val body: String = "", val images: List<SocialImage> = emptyList(), val link: SocialLink? = null,
    @SerialName("source_url") val sourceUrl: String? = null, val deadline: String? = null, @SerialName("created_at") val createdAt: String = "",
    val counts: PostCounts = PostCounts(), val my: PostMy = PostMy(), val status: String = "published",
    @SerialName("also_in") val alsoIn: List<SocialAlsoIn> = emptyList(), val poll: SocialPoll? = null,
    val why: PostWhy? = null, val moderation: SocialModeration? = null,
)

@Serializable data class CommentCounts(val up: Int = 0, val down: Int = 0, val likes: Int = 0)
@Serializable data class CommentMy(val vote: Int = 0, val liked: Boolean = false, @SerialName("is_author") val isAuthor: Boolean = false)

@Serializable data class SocialComment(
    val id: String = "", @SerialName("post_id") val postId: String = "", @SerialName("parent_id") val parentId: String? = null,
    val depth: Int = 0, val author: SocialAuthor = SocialAuthor(), val body: String = "", @SerialName("created_at") val createdAt: String = "",
    val counts: CommentCounts = CommentCounts(), val my: CommentMy = CommentMy(), val status: String = "published",
    val muted: Boolean = false, val moderation: SocialModeration? = null,
)

@Serializable data class SocialMute(
    val id: String = "", val type: String = "user", val name: String = "", val handle: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null, @SerialName("created_at") val createdAt: String = "",
)

@Serializable data class FeedPage(
    val posts: List<SocialPost> = emptyList(), @SerialName("next_cursor") val nextCursor: String? = null,
    @SerialName("reaction_variant") val reactionVariant: String? = null, val personalized: Boolean? = null,
    @SerialName("session_id") val sessionId: String? = null,
)

@Serializable data class TopicsAnswer(val topics: List<SocialTopic> = emptyList())
@Serializable data class PostAnswer(val post: SocialPost? = null, @SerialName("reaction_variant") val reactionVariant: String? = null)
@Serializable data class CommentsAnswer(val comments: List<SocialComment> = emptyList(), @SerialName("reaction_variant") val reactionVariant: String? = null)
@Serializable data class CommentAnswer(val comment: SocialComment? = null)
@Serializable data class FollowAnswer(val followed: Boolean = false)
@Serializable data class PollAnswer(val poll: SocialPoll? = null)
@Serializable data class MutesAnswer(val mutes: List<SocialMute> = emptyList())
@Serializable data class MuteAnswer(val mute: SocialMute? = null)
@Serializable data class HideAnswer(val hidden: Boolean = false)
@Serializable data class UploadedImage(val id: String = "", val url: String = "", val w: Int = 0, val h: Int = 0)
/** the reply of /vote, /like, /save: counts and «my» as the server now has them (post: PostCounts/PostMy, comment: without comments/saved) */
@Serializable data class ReactAnswer(val counts: PostCounts? = null, val my: PostMy? = null)

@Serializable data class SocialLimits(
    @SerialName("posts_per_day") val postsPerDay: Int = 0, @SerialName("comments_per_day") val commentsPerDay: Int = 0,
    @SerialName("posts_left") val postsLeft: Int = 0, @SerialName("comments_left") val commentsLeft: Int = 0,
    val links: Boolean = true, val images: Boolean = true,
)
@Serializable data class NextLevelHint(
    val level: Int = 0, @SerialName("days_left") val daysLeft: Int = 0, @SerialName("comments_left") val commentsLeft: Int = 0,
    @SerialName("activity_left") val activityLeft: Int = 0, @SerialName("reactions_left") val reactionsLeft: Int = 0,
    @SerialName("clean_days_left") val cleanDaysLeft: Int = 0,
)
@Serializable data class SocialMe(
    @SerialName("trust_level") val trustLevel: Int = 0, val limits: SocialLimits = SocialLimits(),
    @SerialName("next_level_hint") val nextLevelHint: NextLevelHint? = null, @SerialName("demoted_until") val demotedUntil: String? = null,
    @SerialName("posts_held") val postsHeld: Boolean = false,
)

/** What the feature needs of GET /api/config. The app's AppConfig has no `socialWrite`, so the feature reads its own
    copy. Mirrors lib/config.ts: a missing `features.social_feed` is not «off» (`!== false`), `socialWrite !== false`,
    `social_rec === true`. */
data class SocialConfig(val socialFeed: Boolean = true, val socialRec: Boolean = false, val socialWrite: Boolean = true) {
    companion object {
        fun parse(body: String): SocialConfig {
            val root = ApiJson.parseToJsonElement(body) as? JsonObject ?: error("unexpected shape")
            val f = root["features"] as? JsonObject
            fun flag(k: String): Boolean? = runCatching { f?.get(k)?.jsonPrimitive?.booleanOrNull }.getOrNull()
            val write = runCatching { root["socialWrite"]?.jsonPrimitive?.booleanOrNull }.getOrNull()
            return SocialConfig(socialFeed = flag("social_feed") != false, socialRec = flag("social_rec") == true, socialWrite = write != false)
        }
    }
}

object Variants {
    const val VOTES = "votes"
    const val LIKES = "likes"
    fun isVariant(v: String?) = v == VOTES || v == LIKES
}

package kz.siva.app.feature.social

import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.data.CacheBlob
import kz.siva.app.data.CacheDao
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.nowMs
import kz.siva.app.platform.urlEncode

/** Every call of «Студент ағыны» to /api/social (docs/api/social.md), the twin of lib/social-api.ts. Goes through the
    app's shared [Api], so the session cookie, `Origin` on writes, `Accept-Language` and the error shape apply as
    everywhere else. An interface so ViewModels are tested against a fake. */
interface SocialSource {
    suspend fun config(): SocialConfig
    suspend fun me(): SocialMe
    suspend fun topics(): TopicsAnswer
    suspend fun follow(slug: String, on: Boolean): FollowAnswer
    suspend fun feed(q: FeedQuery): FeedPage
    suspend fun post(id: String): PostAnswer
    suspend fun create(body: JsonObject): PostAnswer
    suspend fun remove(id: String)
    suspend fun vote(id: String, value: Int): ReactAnswer
    suspend fun like(id: String, liked: Boolean): ReactAnswer
    suspend fun save(id: String, saved: Boolean): ReactAnswer
    suspend fun pollVote(id: String, optionId: Long): PollAnswer
    suspend fun comments(postId: String, sort: String): CommentsAnswer
    suspend fun comment(postId: String, body: String, parentId: String?): CommentAnswer
    suspend fun removeComment(id: String)
    suspend fun commentVote(id: String, value: Int): ReactAnswer
    suspend fun commentLike(id: String, liked: Boolean): ReactAnswer
    suspend fun report(target: String, id: String, reason: String, note: String)
    suspend fun appeal(target: String, id: String, note: String)
    suspend fun mutes(): MutesAnswer
    /** exactly one of postId / commentId */
    suspend fun mute(postId: String?, commentId: String?): MuteAnswer
    suspend fun unmute(id: String)
    suspend fun hide(id: String, on: Boolean): HideAnswer
    suspend fun upload(bytes: ByteArray, name: String, mime: String): UploadedImage
    /** POST /api/social/impressions; failures are swallowed by the caller (a background log) */
    suspend fun impressions(sessionId: String, items: List<ImpressionItem>, surface: String? = null)
}

class SocialApi(private val api: Api) : SocialSource {
    private fun <T> parse(s: KSerializer<T>, body: String): T =
        runCatching { ApiJson.decodeFromString(s, body) }.getOrElse { throw ApiException(200, "bad_shape", "Bad answer") }
    private fun enc(s: String) = urlEncode(s)
    private suspend fun <T> post(s: KSerializer<T>, path: String, body: JsonElement): T = parse(s, api.post(path, body))

    override suspend fun config(): SocialConfig = runCatching { SocialConfig.parse(api.get("/api/config")) }
        .getOrElse { e -> if (e is ApiException) throw e else throw ApiException(200, "bad_shape", "Bad answer") }
    override suspend fun me() = parse(SocialMe.serializer(), api.get("/api/social/me"))
    override suspend fun topics() = parse(TopicsAnswer.serializer(), api.get("/api/social/topics"))
    override suspend fun follow(slug: String, on: Boolean): FollowAnswer {
        val p = "/api/social/topics/${enc(slug)}/follow"
        return parse(FollowAnswer.serializer(), if (on) api.post(p) else api.delete(p))
    }
    override suspend fun feed(q: FeedQuery) = parse(FeedPage.serializer(), api.get(feedPath(q)))
    override suspend fun post(id: String) = parse(PostAnswer.serializer(), api.get("/api/social/posts/${enc(id)}"))
    override suspend fun create(body: JsonObject) = post(PostAnswer.serializer(), "/api/social/posts", body)
    override suspend fun remove(id: String) { api.delete("/api/social/posts/${enc(id)}") }
    override suspend fun vote(id: String, value: Int) = post(ReactAnswer.serializer(), "/api/social/posts/${enc(id)}/vote", buildJsonObject { put("value", value) })
    override suspend fun like(id: String, liked: Boolean) = post(ReactAnswer.serializer(), "/api/social/posts/${enc(id)}/like", buildJsonObject { put("liked", liked) })
    override suspend fun save(id: String, saved: Boolean) = post(ReactAnswer.serializer(), "/api/social/posts/${enc(id)}/save", buildJsonObject { put("saved", saved) })
    override suspend fun pollVote(id: String, optionId: Long) = post(PollAnswer.serializer(), "/api/social/posts/${enc(id)}/poll", buildJsonObject { put("option_id", optionId) })
    override suspend fun comments(postId: String, sort: String) = parse(CommentsAnswer.serializer(), api.get("/api/social/posts/${enc(postId)}/comments?sort=$sort"))
    override suspend fun comment(postId: String, body: String, parentId: String?) = post(CommentAnswer.serializer(), "/api/social/posts/${enc(postId)}/comments",
        buildJsonObject { put("body", body); if (parentId != null) put("parent_id", parentId) })
    override suspend fun removeComment(id: String) { api.delete("/api/social/comments/${enc(id)}") }
    override suspend fun commentVote(id: String, value: Int) = post(ReactAnswer.serializer(), "/api/social/comments/${enc(id)}/vote", buildJsonObject { put("value", value) })
    override suspend fun commentLike(id: String, liked: Boolean) = post(ReactAnswer.serializer(), "/api/social/comments/${enc(id)}/like", buildJsonObject { put("liked", liked) })
    override suspend fun report(target: String, id: String, reason: String, note: String) {
        api.post("/api/social/report", buildJsonObject { put("target", target); put("id", id); put("reason", reason); if (note.isNotEmpty()) put("note", note) })
    }
    override suspend fun appeal(target: String, id: String, note: String) {
        api.post("/api/social/appeal", buildJsonObject { put("target", target); put("id", id); if (note.isNotEmpty()) put("note", note) })
    }
    override suspend fun mutes() = parse(MutesAnswer.serializer(), api.get("/api/social/mutes"))
    override suspend fun mute(postId: String?, commentId: String?) = post(MuteAnswer.serializer(), "/api/social/mutes",
        buildJsonObject { if (postId != null) put("post_id", postId) else put("comment_id", commentId) })
    override suspend fun unmute(id: String) { api.delete("/api/social/mutes", buildJsonObject { put("id", id) }) }
    override suspend fun hide(id: String, on: Boolean): HideAnswer {
        val p = "/api/social/posts/${enc(id)}/hide"
        return parse(HideAnswer.serializer(), if (on) api.post(p) else api.delete(p))
    }
    override suspend fun upload(bytes: ByteArray, name: String, mime: String): UploadedImage {
        val body = MultiPartFormDataContent(formData {
            append("file", bytes, Headers.build { append(HttpHeaders.ContentType, mime); append(HttpHeaders.ContentDisposition, "filename=\"${name.replace("\"", "")}\"") })
        })
        return parse(UploadedImage.serializer(), api.send("/api/social/images", HttpMethod.Post, body))
    }
    override suspend fun impressions(sessionId: String, items: List<ImpressionItem>, surface: String?) {
        if (items.isEmpty()) return
        api.post("/api/social/impressions", buildJsonObject {
            put("session_id", sessionId)
            if (surface != null) put("surface", surface)
            put("items", buildJsonArray { items.forEach { i -> add(buildJsonObject { put("post_id", i.postId); put("dwell_ms", i.dwellMs); put("opened", i.opened) }) } })
        })
    }
}

/** where the feature keeps what it shows offline (the app's Room `cache` table under its own keys; a map in tests).
    LocalRepository.wipe() clears the table, so an account deletion takes these too. */
interface SocialCache {
    suspend fun get(key: String): String?
    suspend fun put(key: String, json: String)
    /** drops every entry whose key starts with [prefix] (sign-out) */
    suspend fun removePrefix(prefix: String)
}

class RoomSocialCache(private val dao: CacheDao) : SocialCache {
    override suspend fun get(key: String): String? = runCatching { dao.get(key)?.json }.getOrNull()
    override suspend fun put(key: String, json: String) { runCatching { dao.put(CacheBlob(key, json, nowMs())) } }
    override suspend fun removePrefix(prefix: String) { runCatching { dao.deletePrefix(prefix) } }
}

object SocialKeys {
    /** the last common feed page (topic=all, sort=hot) as JSON, shown offline */
    const val FEED = "social.feed.v1"
    const val TOPICS = "social.topics.v1"
    const val CONFIG = "social.config.v1"
    /** «Саған сай» seen marks (id -> time), the web's S.seen */
    const val SEEN = "social.foryou.seen.v1"
    const val HIDE_SEEN = "social.foryou.hideSeen.v1"
}

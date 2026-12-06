package kz.siva.app.feature.social

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens

/** a fake server: "METHOD /path?query" -> (status, body); unknown routes answer 404 like the preview does */
class Router(private val routes: MutableMap<String, Pair<Int, String>> = mutableMapOf()) {
    val requests = mutableListOf<HttpRequestData>()
    /** a route held until its gate is completed (to see the optimistic state before the answer) */
    val holds = mutableMapOf<String, CompletableDeferred<Unit>>()
    operator fun set(route: String, answer: Pair<Int, String>) { routes[route] = answer }
    val engine = MockEngine { req ->
        requests += req
        val path = req.url.encodedPath + (req.url.encodedQuery.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: "")
        holds["${req.method.value} ${req.url.encodedPath}"]?.await()
        val (status, body) = routes["${req.method.value} $path"] ?: routes["${req.method.value} ${req.url.encodedPath}"] ?: (404 to NOT_FOUND_REAL)
        if (status == 0) throw RuntimeException("no network")
        respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))
    }
    fun bodyOf(route: String): JsonObject? = requests.lastOrNull { "${it.method.value} ${it.url.encodedPath}" == route }
        ?.let { (it.body as? TextContent)?.text }?.let { Json.parseToJsonElement(it).jsonObject }
}

fun socialApi(r: Router, signedIn: Boolean = true) = SocialApi(Api(FakeTokens(if (signedIn) "tok" else null), FakeEnv("http://127.0.0.1:8080"), r.engine))

class SocialParseTest {
    @Test fun realConfigTurnsTheFeatureOn() {
        assertEquals(SocialConfig(socialFeed = true, socialRec = true, socialWrite = true), SocialConfig.parse(CONFIG_REAL))
        // lib/config.ts: a missing flag is not «off», socialWrite !== false, social_rec === true
        assertEquals(SocialConfig(true, false, true), SocialConfig.parse("""{"features":{}}"""))
        assertEquals(SocialConfig(false, false, false), SocialConfig.parse("""{"features":{"social_feed":false},"socialWrite":false}"""))
    }

    @Test fun topicsOutsideThePreviewAreA404WithTheServerMessage() = runTest {
        val e = assertFailsWith<ApiException> { socialApi(Router(), signedIn = false).topics() }
        assertEquals(404, e.status)
        assertEquals("not_found", e.code)
        assertEquals("Мұндай бет жоқ.", e.message)
    }

    @Test fun feedPageParsesEveryField() = runTest {
        val r = Router(); r["GET /api/social/feed?topic=all&sort=hot&limit=20"] = 200 to FEED_JSON
        val page = socialApi(r).feed(FeedQuery())
        assertEquals("likes", page.reactionVariant)
        assertEquals("eyJzIjoiaG90In0=", page.nextCursor)
        val (ch, st) = page.posts
        assertEquals("channel", ch.author.type)
        assertEquals("studygrants", ch.author.handle)
        assertEquals(listOf(SocialImage("/api/social/images/a1.jpg", 1280, 720)), ch.images)
        assertEquals("daad.de", ch.link?.domain)
        assertEquals("2026-12-20", ch.deadline)
        assertEquals(PostCounts(7, 1, 9, 3), ch.counts)
        assertEquals(PostMy(1, false, true, false), ch.my)
        assertEquals("follow_topic", ch.why?.code)
        assertEquals(listOf(AlsoInLink("Grants KZ", "https://t.me/grantskz/1")), alsoInLinks(ch))
        assertNull(ch.poll)
        assertEquals("pending", st.status)
        assertTrue(st.my.isAuthor)
        assertEquals("trust", st.moderation?.hold)
        assertEquals(listOf(11L, 12L), st.poll?.options?.map { it.id })
        assertTrue(pollView(st.poll!!) is PollView.Choose)
    }

    @Test fun personalizedPageCarriesSessionAndVariant() = runTest {
        val r = Router(); r["GET /api/social/feed?topic=foryou&limit=20"] = 200 to FEED_FORYOU_JSON
        val page = socialApi(r).feed(FeedQuery(topic = "foryou"))
        assertEquals(true, page.personalized)
        assertEquals("votes", page.reactionVariant)
        assertEquals("7d1e2c4a-0000-4000-8000-000000000001", page.sessionId)
        assertNull(page.nextCursor)
    }

    @Test fun commentsAndTree() = runTest {
        val r = Router(); r["GET /api/social/posts/p1/comments?sort=top"] = 200 to COMMENTS_JSON
        val a = socialApi(r).comments("p1", "top")
        assertEquals("votes", a.reactionVariant)
        val t = buildTree(a.comments)
        assertEquals(1, t.size)
        assertEquals(2, countReplies(t[0]))
        assertTrue(isDeletedComment(a.comments[1]))
        assertFalse(isDeletedComment(a.comments[2]), "the author's view of a removal keeps the text")
        assertTrue(a.comments[2].muted)
        assertTrue(a.comments[2].moderation!!.canAppeal)
    }

    @Test fun meMutesTopicsPost() = runTest {
        val r = Router()
        r["GET /api/social/me"] = 200 to ME_JSON
        r["GET /api/social/mutes"] = 200 to MUTES_JSON
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/posts/x1"] = 200 to POST_ANSWER_JSON
        val api = socialApi(r)
        val me = api.me()
        assertEquals(TrustLock(false, 2, 3, links = true, images = false), trustLock(me))
        assertTrue(me.postsHeld)
        assertEquals("StudyGrants", api.mutes().mutes.single().name)
        assertEquals(listOf("grants", "qa"), api.topics().topics.map { it.slug })
        assertEquals(12, api.topics().topics[0].postCount)
        val p = api.post("x1")
        assertEquals("votes", p.reactionVariant)
        assertEquals("0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c", p.post?.id)
    }

    @Test fun writesSendTheDocumentedBodies() = runTest {
        val r = Router()
        r["POST /api/social/posts/p1/vote"] = 200 to """{"counts":{"up":4,"down":1,"likes":5,"comments":2},"my":{"vote":1,"liked":false,"saved":false,"is_author":false}}"""
        r["POST /api/social/posts/p1/poll"] = 200 to """{"poll":{"options":[{"id":1,"text":"А","votes":1}],"total":1,"closes_at":"2026-12-08T00:00:00Z","closed":false,"my_choice":1}}"""
        r["POST /api/social/posts/p1/comments"] = 200 to """{"comment":{"id":"c9","post_id":"p1","parent_id":"c1","depth":1,"body":"ok","status":"published"}}"""
        r["POST /api/social/report"] = 200 to """{"ok":true}"""
        r["POST /api/social/mutes"] = 200 to """{"mute":{"id":"m2","type":"user","name":"Студент"}}"""
        r["POST /api/social/impressions"] = 200 to """{"ok":true}"""
        val api = socialApi(r)
        assertEquals(4, api.vote("p1", 1).counts?.up)
        assertEquals(1, r.bodyOf("POST /api/social/posts/p1/vote")!!["value"]!!.jsonPrimitive.int)
        assertEquals(1L, api.pollVote("p1", 1).poll?.myChoice)
        assertEquals(1, r.bodyOf("POST /api/social/posts/p1/poll")!!["option_id"]!!.jsonPrimitive.int)
        assertEquals("c9", api.comment("p1", "ok", "c1").comment?.id)
        assertEquals("c1", r.bodyOf("POST /api/social/posts/p1/comments")!!["parent_id"]!!.jsonPrimitive.content)
        api.report("post", "p1", "spam", "")
        assertEquals(setOf("target", "id", "reason"), r.bodyOf("POST /api/social/report")!!.keys)
        assertEquals("m2", api.mute(null, "c3").mute?.id)
        assertEquals("c3", r.bodyOf("POST /api/social/mutes")!!["comment_id"]!!.jsonPrimitive.content)
        api.impressions("s1", listOf(ImpressionItem("p1", 1500, true)), "post")
        val imp = r.bodyOf("POST /api/social/impressions")!!
        assertEquals("post", imp["surface"]!!.jsonPrimitive.content)
        assertTrue(imp["items"]!!.jsonArray[0].jsonObject["opened"]!!.jsonPrimitive.boolean)
        // every write went with the session cookie and the Origin guard (shared Api)
        assertTrue(r.requests.filter { it.method.value == "POST" }.all { it.headers["Origin"] != null && it.headers["Cookie"]?.contains("sh_session=tok") == true })
    }

    @Test fun aServerErrorKeepsItsMessage() = runTest {
        val r = Router(); r["POST /api/social/posts/p1/comments"] = 429 to """{"error":{"code":"daily_limit","message":"Бүгінгі лимит бітті."}}"""
        val e = assertFailsWith<ApiException> { socialApi(r).comment("p1", "x", null) }
        assertEquals(429, e.status); assertEquals("daily_limit", e.code)
    }
}

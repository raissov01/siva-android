package kz.siva.app.feature.social

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.siva.app.core.Lang
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private fun sfAwait(timeoutMs: Long = 5000, cond: () -> Boolean) {
    val end = System.currentTimeMillis() + timeoutMs
    while (!cond()) { check(System.currentTimeMillis() < end) { "timed out" }; Thread.sleep(10) }
}

class MapCache : SocialCache {
    val m = mutableMapOf<String, String>()
    override suspend fun get(key: String) = m[key]
    override suspend fun put(key: String, json: String) { m[key] = json }
    override suspend fun removePrefix(prefix: String) { m.keys.removeAll { it.startsWith(prefix) } }
}

private const val CONFIG_NO_WRITE = """{"features":{"social_feed":true,"social_rec":true},"socialWrite":false}"""
private const val CONFIG_FEED_OFF = """{"features":{"social_feed":false},"socialWrite":true}"""

/** the ViewModels against a fake server (Ktor MockEngine routed by path): nothing here talks to production */
@OptIn(ExperimentalCoroutinesApi::class)
class SocialViewModelTest {
    private val r = Router()
    private val cache = MapCache()

    @Before fun up() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun down() { Dispatchers.resetMain() }

    private fun repo(signedIn: Boolean = false, router: Router = r): SocialRepository {
        val tokens = FakeTokens(if (signedIn) "tok" else null)
        return SocialRepository(SocialApi(Api(tokens, FakeEnv("http://127.0.0.1:8080"), router.engine)), cache, tokens.signedIn)
    }
    private fun feedVm(repo: SocialRepository) = SocialFeedViewModel(repo) { Lang.KK }.also { it.start() }
    private fun onAnon() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/feed?topic=all&sort=hot&limit=20"] = 200 to FEED_JSON
    }

    @Test fun topics404MeansTheFeedIsOffNotACrash() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.avail != SocialAvail.Unknown }
        assertEquals(SocialAvail.Off, vm.ui.value.avail)
        assertNull(vm.ui.value.list)
    }

    @Test fun theSwitchOffSkipsTheProbe() {
        r["GET /api/config"] = 200 to CONFIG_FEED_OFF
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.avail != SocialAvail.Unknown }
        assertEquals(SocialAvail.Off, vm.ui.value.avail)
        assertTrue(r.requests.none { it.url.encodedPath == "/api/social/topics" })
    }

    @Test fun aServerErrorIsAnErrorStateWithItsMessage() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 503 to """{"error":{"code":"unavailable","message":"Сервер бос емес."}}"""
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.avail != SocialAvail.Unknown }
        val a = vm.ui.value.avail
        assertTrue(a is SocialAvail.Error)
        assertEquals("Сервер бос емес.", (a as SocialAvail.Error).e.message)
    }

    @Test fun anonymousReaderGetsTheCommonFeedWithTheServersVariant() {
        onAnon()
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.list?.posts?.isNotEmpty() == true }
        val u = vm.ui.value
        assertEquals("all", u.topic)
        assertFalse(u.rec)
        assertEquals("likes", u.variant)
        assertEquals(listOf("grants", "qa"), u.topics.map { it.slug })
        assertEquals("eyJzIjoiaG90In0=", u.list?.next)
        assertNull(u.list?.session)
    }

    @Test fun signedInStudentLandsOnTheirPersonalizedTab() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/feed?topic=foryou&limit=20"] = 200 to FEED_FORYOU_JSON
        val vm = feedVm(repo(signedIn = true))
        sfAwait { vm.ui.value.list != null }
        val u = vm.ui.value
        assertEquals("foryou", u.topic)
        assertTrue(u.list!!.personalized)
        assertEquals("votes", u.variant)
        assertEquals("7d1e2c4a-0000-4000-8000-000000000001", u.list!!.session)
    }

    @Test fun offlineShowsTheLastFeedSavedOnTheDevice() {
        onAnon()
        val first = feedVm(repo())
        sfAwait { first.ui.value.list?.posts?.isNotEmpty() == true && cache.m.keys.any { it.startsWith(SocialKeys.FEED) } }
        val dead = Router(mutableMapOf("GET /api/config" to (0 to ""), "GET /api/social/topics" to (0 to ""), "GET /api/social/feed" to (0 to "")))
        val vm = feedVm(repo(router = dead))
        sfAwait { vm.ui.value.list != null }
        val u = vm.ui.value
        assertTrue(u.avail is SocialAvail.On && (u.avail as SocialAvail.On).offline)
        assertTrue(u.list!!.cached)
        assertEquals(2, u.list!!.posts.size)
        assertEquals("likes", u.variant)
    }

    @Test fun likeIsOptimisticAndRolledBackWithTheServerMessage() {
        onAnon()
        r["POST /api/social/posts/0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c/like"] = 403 to """{"error":{"code":"forbidden","message":"Бұл әрекетке рұқсат жоқ."}}"""
        val vm = feedVm(repo(signedIn = false))
        sfAwait { vm.ui.value.list?.posts?.isNotEmpty() == true }
        val p = vm.ui.value.list!!.posts[0]
        vm.react(p, ReactAction.Like(true))
        sfAwait { vm.actions.toast.value != null }
        assertEquals("Бұл әрекетке рұқсат жоқ.", vm.actions.toast.value!!.text)
        val back = vm.ui.value.list!!.posts[0]
        assertEquals(9, back.counts.likes)
        assertFalse(back.my.liked)
    }

    @Test fun likeTakesTheServerCounts() {
        onAnon()
        r["POST /api/social/posts/0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c/like"] = 200 to """{"counts":{"up":7,"down":1,"likes":42,"comments":3},"my":{"vote":1,"liked":true,"saved":true,"is_author":false}}"""
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        r.holds["POST /api/social/posts/0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c/like"] = gate
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.list?.posts?.isNotEmpty() == true }
        vm.react(vm.ui.value.list!!.posts[0], ReactAction.Like(true))
        assertEquals(10, vm.ui.value.list!!.posts[0].counts.likes)
        gate.complete(Unit)
        sfAwait { vm.ui.value.list!!.posts[0].counts.likes == 42 }
        assertTrue(vm.ui.value.list!!.posts[0].my.liked)
    }

    @Test fun writingPausedByTheKillSwitch() {
        r["GET /api/config"] = 200 to CONFIG_NO_WRITE
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/feed?topic=all&sort=hot&limit=20"] = 200 to FEED_JSON
        val vm = feedVm(repo())
        sfAwait { vm.ui.value.list != null }
        assertFalse(vm.ui.value.writable)
    }

    @Test fun composerHeldPostShowsThePendingStateAndLimitsAreVerbatim() {
        onAnon()
        r["GET /api/social/me"] = 200 to ME_JSON
        r["POST /api/social/posts"] = 201 to """{"post":$POST_STUDENT_JSON}"""
        val vm = feedVm(repo(signedIn = true))
        sfAwait { vm.ui.value.avail is SocialAvail.On }
        vm.openComposer()
        sfAwait { vm.composer.value.me != null }
        vm.submitPost()
        assertTrue(vm.composer.value.tried)
        assertNull(r.bodyOf("POST /api/social/posts"))
        vm.editDraft { it.copy(topic = "qa", body = "Кітапхана сенбіде ашық па?", link = "https://a.kz") }
        vm.submitPost()
        sfAwait { vm.composer.value.pending }
        val sent = r.bodyOf("POST /api/social/posts")!!
        assertNull("links are locked for this account: the link is not sent", sent["link_url"])
        r["POST /api/social/posts"] = 429 to """{"error":{"code":"daily_limit","message":"limit"}}"""
        vm.closeComposer(); vm.openComposer()
        vm.editDraft { it.copy(topic = "qa", body = "Тағы бір сұрақ бар еді") }
        vm.submitPost()
        sfAwait { vm.composer.value.error != null }
        assertEquals("Бүгінгі пост шегіне жеттіңіз. Ертең тағы жаза аласыз.", vm.composer.value.error)
    }

    @Test fun selfHarmReportOpensTheCrisisCard() {
        onAnon()
        r["POST /api/social/report"] = 200 to """{"ok":true}"""
        val vm = feedVm(repo(signedIn = true))
        vm.actions.sendReport("post", "p1", "self_harm", "")
        sfAwait { vm.actions.report.value.crisis }
    }

    @Test fun postPageThreadsCommentsAndSendsOne() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/posts/p1"] = 200 to POST_ANSWER_JSON.replace("0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c", "p1")
        r["GET /api/social/posts/p1/comments?sort=top"] = 200 to COMMENTS_JSON
        r["POST /api/social/posts/p1/comments"] = 201 to """{"comment":{"id":"c9","post_id":"p1","parent_id":"c1","depth":1,"body":"Иә","status":"published","author":{"type":"user","name":"Мен"}}}"""
        val vm = SocialPostViewModel(repo(signedIn = true)) { Lang.KK }
        vm.open("p1")
        sfAwait { vm.ui.value.comments?.items?.isNotEmpty() == true }
        assertEquals("votes", vm.ui.value.variant)
        assertEquals(1, vm.ui.value.comments!!.tree.size)
        var cleared = false
        vm.comment("  Иә  ", "c1") { cleared = true }
        sfAwait { cleared }
        assertEquals("Иә", r.bodyOf("POST /api/social/posts/p1/comments")!!["body"].toString().trim('"'))
        assertEquals(4, vm.ui.value.post!!.counts.comments)
        assertEquals(3, countReplies(vm.ui.value.comments!!.tree[0]))
    }

    @Test fun postPageCommentLimitIsNamedAndAMissingPostIsOff() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/posts/p1"] = 200 to POST_ANSWER_JSON.replace("0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c", "p1")
        r["GET /api/social/posts/p1/comments?sort=top"] = 200 to COMMENTS_JSON
        r["POST /api/social/posts/p1/comments"] = 429 to """{"error":{"code":"daily_limit","message":"x"}}"""
        val vm = SocialPostViewModel(repo(signedIn = true)) { Lang.RU }
        vm.open("p1")
        sfAwait { vm.ui.value.comments != null }
        vm.comment("Привет", null) {}
        sfAwait { vm.ui.value.commentError != null }
        assertEquals("" to "Лимит комментариев на сегодня исчерпан. Продолжите завтра.", vm.ui.value.commentError)

        val gone = SocialPostViewModel(repo(signedIn = true)) { Lang.KK }
        gone.open("nope")
        sfAwait { gone.ui.value.error != null }
        assertTrue(gone.ui.value.off)
        assertNotNull(gone.ui.value.error)
    }

    /** a write refused with consent_required fires the repository's signal (the app opens its consent screen) */
    @Test fun consentRequiredFiresTheSignal() {
        r["GET /api/config"] = 200 to CONFIG_REAL
        r["GET /api/social/topics"] = 200 to TOPICS_JSON
        r["GET /api/social/posts/p1"] = 200 to POST_ANSWER_JSON.replace("0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c", "p1")
        r["GET /api/social/posts/p1/comments?sort=top"] = 200 to COMMENTS_JSON
        r["POST /api/social/posts/p1/comments"] = 403 to """{"error":{"code":"consent_required","message":"x"}}"""
        val repo = repo(signedIn = true)
        val fired = java.util.concurrent.atomic.AtomicInteger(0)
        val job = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch { repo.consentRequired.collect { fired.incrementAndGet() } }
        val vm = SocialPostViewModel(repo) { Lang.KK }
        vm.open("p1")
        sfAwait { vm.ui.value.comments != null }
        vm.comment("Сәлем", null) {}
        sfAwait { vm.ui.value.commentError != null && fired.get() == 1 }
        assertEquals("" to "Алдымен деректерді өңдеуге келісім беріңіз.", vm.ui.value.commentError)
        job.cancel()
    }

    /** sign-out: the kept feed pages and topics go, the next screen probes again; the «Саған сай» seen marks and their
        switch are the device's own and go only with the account's deletion */
    @Test fun clearForgetsTheAccountsDeviceData() {
        onAnon()
        val repo = repo()
        val vm = feedVm(repo)
        sfAwait { vm.ui.value.list?.posts?.isNotEmpty() == true && cache.m.keys.any { it.startsWith(SocialKeys.FEED) } }
        kotlinx.coroutines.runBlocking { repo.putSeen(mapOf("o1" to 1L)); repo.setHideSeen(true) }
        cache.m["other.key"] = "kept"
        repo.clearAccount()
        sfAwait { cache.m.keys.none { it.startsWith(SocialKeys.FEED) || it.startsWith(SocialKeys.TOPICS) } }
        assertEquals("kept", cache.m["other.key"])
        assertEquals(SocialAvail.Unknown, repo.avail.value)
        assertNull(repo.variant.value)
        kotlinx.coroutines.runBlocking { assertEquals(mapOf("o1" to 1L), repo.seen()); assertTrue(repo.hideSeenOn()) }
        repo.clearDevice()
        sfAwait { cache.m.keys.none { it.startsWith("social.") && it != SocialKeys.CONFIG } }
        assertEquals("kept", cache.m["other.key"])
        kotlinx.coroutines.runBlocking { assertTrue(repo.seen().isEmpty()); assertFalse(repo.hideSeenOn()) }
    }
}

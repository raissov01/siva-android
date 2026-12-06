package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kz.siva.app.feature.campus.news.Announcements
import kz.siva.app.feature.campus.news.CampusApi
import kz.siva.app.feature.campus.news.CampusDetail
import kz.siva.app.feature.campus.news.CampusFeed
import kz.siva.app.feature.campus.news.CampusFeedViewModel
import kz.siva.app.feature.campus.news.CampusMe
import kz.siva.app.feature.campus.news.CampusPostViewModel
import kz.siva.app.feature.campus.news.CampusRoute
import kz.siva.app.feature.campus.news.parseCampusRoute
import kz.siva.app.feature.campus.news.pollClosed
import kz.siva.app.feature.campus.news.pollPercent
import kz.siva.app.feature.campus.news.pollShowsResults
import kz.siva.app.net.ApiJson

/** `{"announcements":[]}` is the production answer of GET /api/announcements (2026-12-06); the campus shapes follow campus.go (they need an account). */
class NewsTest {
    private val post = """{"id":8,"kind":"question","topic":"dorm","title":"Жатақханада интернет қашан?","body":"Білетін бар ма","anonymous":true,"author":null,"status":"active","bestAnswerId":2,
        "answers":1,"score":4,"voted":false,"mine":false,"editedByMod":false,"createdAt":"2026-12-04T10:00:00Z","poll":null}"""
    private val poll = """{"id":9,"kind":"poll","topic":"food","title":"Асхана жұмыс уақыты?","body":"","anonymous":false,"author":{"name":"Нұр"},"status":"active","bestAnswerId":null,"answers":0,"score":0,"voted":false,"mine":false,
        "editedByMod":false,"createdAt":"2026-12-04T10:00:00Z","poll":{"options":[{"idx":0,"label":"8:00","votes":null},{"idx":1,"label":"9:00","votes":null}],"total":null,"myVote":null,"closesAt":"2026-12-10T10:00:00Z","closed":false}}"""
    private val feed = """{"posts":[$post],"pinned":$poll,"topics":{"dorm":3,"food":1},"total":4,"university":"KATU","nextBefore":8}"""

    @Test fun parses() {
        assertTrue(ApiJson.decodeFromString(Announcements.serializer(), """{"announcements":[]}""").announcements.isEmpty())
        val a = ApiJson.decodeFromString(Announcements.serializer(), """{"announcements":[{"id":"a1","university":"KATU","title":{"kk":"Хабар","ru":"Новость"},"body":{"kk":"Мәтін","ru":"Текст"},"url":"https://katu.edu.kz","until":null,"publishedAt":"2026-12-01T00:00:00Z"}]}""").announcements.single()
        assertEquals("Новость", a.title.ru); assertNull(a.until)
        val f = ApiJson.decodeFromString(CampusFeed.serializer(), feed)
        assertEquals(3, f.topics["dorm"]); assertEquals(9L, f.pinned?.id); assertEquals(8L, f.nextBefore); assertNull(f.posts.single().author); assertTrue(f.posts.single().anonymous)
        val d = ApiJson.decodeFromString(CampusDetail.serializer(), """{"post":$post,"answers":[{"id":2,"body":"Дүйсенбіде","anonymous":false,"author":{"name":"Аян"},"score":2,"voted":false,"mine":false,"best":true,"editedByMod":false,"createdAt":"2026-12-05T10:00:00Z"}]}""")
        assertTrue(d.answers.single().best); assertEquals(2L, d.post.bestAnswerId)
        val me = ApiJson.decodeFromString(CampusMe.serializer(), """{"signedIn":true,"university":"KATU","member":true,"verified":false,"canPost":false,"block":"unverified","rulesAccepted":false,"recent":0,"limits":{"postsPerDay":5,"answersPerHour":10}}""")
        assertEquals("unverified", me.block); assertFalse(me.canPost)
    }

    @Test fun routesAndPolls() {
        assertEquals(CampusRoute.Feed(""), parseCampusRoute("")); assertEquals(CampusRoute.Feed("dorm"), parseCampusRoute("t:dorm")); assertEquals(CampusRoute.Post(12), parseCampusRoute("12"))
        assertEquals(CampusRoute.Bad, parseCampusRoute("t:nope")); assertEquals(CampusRoute.Bad, parseCampusRoute("0"))
        val p = ApiJson.decodeFromString(kz.siva.app.feature.campus.news.CampusPost.serializer(), poll).poll!!
        assertFalse(pollShowsResults(p)); assertFalse(pollClosed(p, Instant.parse("2026-12-05T00:00:00Z"))); assertTrue(pollClosed(p, Instant.parse("2026-12-11T00:00:00Z")))
        val voted = p.copy(total = 4, myVote = 1, options = listOf(p.options[0].copy(votes = 1), p.options[1].copy(votes = 3)))
        assertTrue(pollShowsResults(voted)); assertEquals(75, pollPercent(3, 4)); assertEquals(0, pollPercent(null, 4))
    }

    @Test fun feedLoadsFiltersAndPages() = runTest {
        val s = Server()
        val vm = CampusFeedViewModel(CampusApi(s.api), signedIn())
        s.script.answer(body = feed); vm.loadFeed()
        assertEquals("/api/campus/posts", s.path()); assertEquals(1, vm.posts.value.size); assertTrue(vm.hasMore.value)
        s.script.answer(body = """{"posts":[${post.replace("\"id\":8", "\"id\":7")}],"topics":{},"total":4}""")
        vm.moreNow()
        assertEquals("/api/campus/posts?before=8", s.path()); assertEquals(listOf(8L, 7L), vm.posts.value.map { it.id }); assertFalse(vm.hasMore.value)
        vm.setTop(true)
    }

    @Test fun topFeedPagesByPageNumber() = runTest {
        val s = Server()
        val vm = CampusFeedViewModel(CampusApi(s.api), signedIn())
        vm.start0("dorm", top = true)
        s.script.answer(body = """{"posts":[$post],"topics":{},"total":1,"nextPage":2}"""); vm.loadFeed()
        assertEquals("/api/campus/posts?topic=dorm&sort=top", s.path())
        s.script.answer(body = """{"posts":[],"topics":{},"total":1}""")
        vm.moreNow()
        assertEquals("/api/campus/posts?topic=dorm&sort=top&page=2", s.path())
    }

    @Test fun errorsKeepTheServerWords() = runTest {
        val s = Server()
        val vm = CampusFeedViewModel(CampusApi(s.api), signedIn())
        s.script.answer(403, errorJson("no_university", "Университетіңізді көрсетіңіз")); vm.loadMe()
        assertEquals("Университетіңізді көрсетіңіз", vm.me.value.error?.message)
        val pv = CampusPostViewModel(CampusApi(s.api), signedIn())
        pv.select(5); s.script.answer(404, errorJson("not_found", "Табылмады")); pv.load()
        assertEquals("not_found", pv.state.value.error?.code)
        s.script.answer(body = """{"post":$post,"answers":[]}""")
        pv.load()
        assertEquals("/api/campus/posts/5", s.path()); assertEquals(8L, pv.state.value.data?.post?.id)
    }
}

package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kz.siva.app.feature.campus.roommates.RmDraft
import kz.siva.app.feature.campus.roommates.RmListings
import kz.siva.app.feature.campus.roommates.RmMe
import kz.siva.app.feature.campus.roommates.RmNewViewModel
import kz.siva.app.feature.campus.roommates.RmRequests
import kz.siva.app.feature.campus.roommates.RmRequestsViewModel
import kz.siva.app.feature.campus.roommates.RmRoute
import kz.siva.app.feature.campus.roommates.RoommatesApi
import kz.siva.app.feature.campus.roommates.RoommatesHomeViewModel
import kz.siva.app.feature.campus.roommates.parseRmRoute
import kz.siva.app.feature.campus.roommates.rmProblem
import kz.siva.app.net.ApiJson
import kz.siva.app.net.text

/** Shapes: frontend/src/lib/community.ts + backend/internal/community/roommates.go (the endpoints need an account, so no live sample). */
class RoommatesTest {
    private val listing = """{"id":4,"kind":"have_room","housing":"flat","district":"Сарыарқа","budgetMin":30000,"budgetMax":60000,"moveIn":"2026-12-20","habits":["quiet","tidy"],
        "about":"Тыныш бөлме","sameGender":true,"gender":"f","university":"KATU","status":"active","createdAt":"2026-12-01T10:00:00Z","expiresAt":"2026-12-31T10:00:00Z",
        "mine":false,"myRequest":null,"common":2}"""
    private val today = LocalDate.parse("2026-12-06")
    private val ok = RmDraft(district = "Сарыарқа", budgetMin = "30000", budgetMax = "70000", moveIn = "2026-12-20")

    @Test fun parsesListingsAndRequests() {
        val l = ApiJson.decodeFromString(RmListings.serializer(), """{"listings":[$listing],"needListing":false}""")
        assertEquals(2, l.listings.single().common); assertEquals("f", l.listings.single().gender); assertNull(l.listings.single().myRequest)
        val r = ApiJson.decodeFromString(RmRequests.serializer(), """{"requests":[{"id":9,"listingId":4,"status":"accepted","createdAt":"x","incoming":true,"course":2,"university":"KATU",
            "listing":$listing,"contact":{"name":"Аян","username":"ayan_k","telegramUrl":"https://t.me/ayan_k","email":null}}]}""")
        assertEquals("ayan_k", r.requests.single().contact?.username); assertEquals(4L, r.requests.single().listing?.id)
        assertEquals(10, ApiJson.decodeFromString(RmMe.serializer(), """{"gender":null,"listing":null,"requestsToday":1,"blockers":[]}""").dailyLimit)
    }

    @Test fun routes() {
        assertEquals(RmRoute.Home, parseRmRoute("")); assertEquals(RmRoute.New, parseRmRoute("new")); assertEquals(RmRoute.Requests, parseRmRoute("requests"))
        assertEquals(RmRoute.Listing(5), parseRmRoute("5")); assertEquals(RmRoute.Unknown, parseRmRoute("zzz"))
    }

    @Test fun problemsAsTheSite() {
        assertEquals("", rmProblem(ok, null, today))
        assertEquals("bad_text", rmProblem(ok.copy(district = "а"), null, today))
        assertEquals("has_contact", rmProblem(ok.copy(about = "пиши @ayan_kk"), null, today))
        assertEquals("has_contact", rmProblem(ok.copy(about = "8 701 123 45 67"), null, today))
        assertEquals("bad_budget", rmProblem(ok.copy(budgetMax = "1000"), null, today))
        assertEquals("bad_budget", rmProblem(ok.copy(budgetMin = "90000"), null, today))
        assertEquals("bad_move_in", rmProblem(ok.copy(moveIn = "2026-12-01"), null, today))
        assertEquals("bad_move_in", rmProblem(ok.copy(moveIn = "2027-07-01"), null, today))
        assertEquals("bad_move_in", rmProblem(ok.copy(moveIn = "soon"), null, today))
        assertEquals("need_gender", rmProblem(ok.copy(sameGender = true), null, today))
        assertEquals("", rmProblem(ok.copy(sameGender = true), "f", today))
        assertEquals("30 000 ₸", tenge(30000)); assertEquals("1 000 000 ₸", tenge(1_000_000))
    }

    @Test fun homeLoadsMeAndListWithFilters() = runTest {
        val s = Server()
        val vm = RoommatesHomeViewModel(RoommatesApi(s.api), signedIn())
        s.script.answer(body = """{"gender":"f","listing":null,"requestsToday":0,"dailyLimit":10,"blockers":[]}"""); s.script.answer(body = """{"listings":[$listing]}""")
        vm.load()
        assertEquals("/api/roommates/me", s.path(0)); assertEquals("/api/roommates/listings", s.path(1)); assertEquals(1, vm.list.value.data?.listings?.size)
        vm.filters(kind = "looking", housing = "dorm")
        s.script.answer(body = """{"gender":"f"}"""); s.script.answer(body = """{"listings":[]}""")
        vm.load()
        assertEquals("/api/roommates/listings?kind=looking&housing=dorm", s.path())
        vm.filters(match = true)
        s.script.answer(body = """{"gender":"f"}"""); s.script.answer(body = """{"listings":[],"needListing":true}""")
        vm.load()
        assertEquals("/api/roommates/listings?match=1", s.path()); assertTrue(vm.list.value.data!!.needListing)
    }

    @Test fun requestSendsAndServerErrorsPropagate() = runTest {
        val s = Server()
        val vm = RoommatesHomeViewModel(RoommatesApi(s.api), signedIn())
        s.script.answer(201, "{}"); s.script.answer(body = """{}"""); s.script.answer(body = """{"listings":[]}""")
        vm.request(4)
        assertEquals("POST", s.script.requests[0].method.value); assertEquals("/api/roommates/listings/4/requests", s.path(0))
        s.script.answer(429, errorJson("rate_limited", "Күніне 10 сұрау"))
        val e = runCatching { vm.request(4) }.exceptionOrNull() as kz.siva.app.net.ApiException
        assertEquals("Күніне 10 сұрау", e.message)
    }

    @Test fun closeAndGender() = runTest {
        val s = Server()
        val vm = RoommatesHomeViewModel(RoommatesApi(s.api), signedIn())
        repeat(2) { s.script.answer(body = "{}") }; s.script.answer(body = "{}"); s.script.answer(body = """{"listings":[]}""")
        vm.setGenderNow(null)
        assertEquals("""{"gender":null}""", s.script.requests[0].text())
    }

    @Test fun createSendsTheDraftOnlyWhenValid() = runTest {
        val s = Server()
        val vm = RmNewViewModel(RoommatesApi(s.api), signedIn())
        vm.edit { it.copy(district = " Сарыарқа ", moveIn = "2999-01-01") }
        assertTrue(!vm.send()); assertEquals(0, s.script.requests.size); assertTrue(vm.tried.value)
        val soon = kz.siva.app.logic.AlmatyDate.today().toString()
        vm.edit { it.copy(moveIn = soon, habits = listOf("quiet")) }
        s.script.answer(201, "{}")
        assertTrue(vm.send())
        assertEquals("/api/roommates/listings", s.path())
        val b = s.last.text()
        assertTrue("\"district\":\"Сарыарқа\"" in b); assertTrue("\"budgetMin\":30000" in b); assertTrue("\"habits\":[\"quiet\"]" in b); assertTrue("\"sameGender\":false" in b)
        s.script.answer(409, errorJson("already_active", "Белсенді хабарландыру бар"))
        assertTrue(!vm.send()); assertEquals("Белсенді хабарландыру бар", vm.error.value)
    }

    @Test fun decideReloads() = runTest {
        val s = Server()
        val vm = RmRequestsViewModel(RoommatesApi(s.api), signedIn())
        s.script.answer(body = "{}"); s.script.answer(body = """{"requests":[]}""")
        vm.decideNow(9, true)
        assertEquals("""{"accept":true}""", s.script.requests[0].text()); assertEquals("/api/roommates/requests/9/decide", s.path(0)); assertEquals("/api/roommates/requests", s.path(1))
        s.script.answer(404, errorJson("not_found", "Сұрау табылмады"))
        vm.decideNow(9, false)
        assertEquals("Сұрау табылмады", vm.message.value)
    }
}

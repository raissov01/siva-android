package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.feature.campus.market.MarketApi
import kz.siva.app.feature.campus.market.MarketGridViewModel
import kz.siva.app.feature.campus.market.MarketItem
import kz.siva.app.feature.campus.market.MarketItemViewModel
import kz.siva.app.feature.campus.market.MarketList
import kz.siva.app.feature.campus.market.MarketMe
import kz.siva.app.feature.campus.market.MarketMineViewModel
import kz.siva.app.feature.campus.market.MarketPublishViewModel
import kz.siva.app.feature.campus.market.MarketRoute
import kz.siva.app.feature.campus.market.PublishStep
import kz.siva.app.feature.campus.market.parseMarketRoute
import kz.siva.app.feature.campus.market.publishStepOf
import kz.siva.app.net.ApiJson
import kz.siva.app.net.User
import kz.siva.app.net.MeResp
import kz.siva.app.net.text

/** The production list is empty (the first sample is its real answer); the items follow docs/api/market.md, the Go code's own sample. */
class MarketTest {
    private val emptyList = """{"items":[],"season":null,"university":"all"}"""
    private val item = """{"id":17,"title":"Физика оқулығы","desc":"1-курсқа","category":"books","condition":"good","university":"ENU",
        "photos":["/api/market/photos/3f9c.jpg"],"status":"active","createdAt":"2026-12-01T10:00:00Z","expiresAt":"2026-12-31T10:00:00Z","daysAgo":2,"mine":false,
        "pickup":"4-корпус, кіреберіс","pickupHint":"university","author":{"name":"Айгерім","username":"aigerim_k","telegramUrl":"https://t.me/aigerim_k"}}"""
    private val anon = """{"id":18,"title":"Шам","desc":"","category":"dorm","condition":"new","university":"ENU","photos":[],"status":"reserved","createdAt":"2026-12-01T10:00:00Z",
        "expiresAt":"2026-12-31T10:00:00Z","daysAgo":0,"mine":false,"pickup":null,"pickupHint":"university","author":null}"""
    private val minor = """{"id":19,"title":"Қайшы","category":"other","condition":"used","status":"active","daysAgo":1,"pickup":null,"author":{"name":"Нұр","username":null,"telegramUrl":null},"contactHidden":"minor"}"""
    private fun list(vararg i: String, extra: String = "") = """{"items":[${i.joinToString(",")}],"university":"ENU","season":{"from":"2026-12-15","to":"2027-01-31","active":true}$extra}"""

    @Test fun parsesEmptyItemsAnonymousAndMinor() {
        assertTrue(ApiJson.decodeFromString(MarketList.serializer(), emptyList).items.isEmpty())
        val l = ApiJson.decodeFromString(MarketList.serializer(), list(item, anon, minor, extra = ""","nextBefore":5"""))
        assertEquals(3, l.items.size); assertEquals(5L, l.nextBefore); assertTrue(l.season!!.active)
        assertEquals("https://t.me/aigerim_k", l.items[0].author?.telegramUrl)
        assertNull(l.items[1].author); assertNull(l.items[1].pickup); assertEquals("reserved", l.items[1].status)
        assertEquals("minor", l.items[2].contactHidden); assertNull(l.items[2].author?.telegramUrl)
    }

    @Test fun routes() {
        assertEquals(MarketRoute.Grid, parseMarketRoute("")); assertEquals(MarketRoute.New, parseMarketRoute("new"))
        assertEquals(MarketRoute.Mine, parseMarketRoute("mine")); assertEquals(MarketRoute.Item(17), parseMarketRoute("17"))
        assertEquals(MarketRoute.Unknown, parseMarketRoute("x1"))
    }

    @Test fun publishStepsFollowTheSiteOrder() {
        fun me(vararg b: String) = MarketMe(blockers = b.toList(), dailyLimit = 3)
        assertEquals(PublishStep.Rules, publishStepOf(me("no_rules")))
        assertEquals(PublishStep.Rules, publishStepOf(me("no_rules", "daily_limit")))
        assertEquals("no_username", (publishStepOf(me("no_username", "no_rules")) as PublishStep.Blocked).code)
        assertEquals("daily_limit", (publishStepOf(me("daily_limit")) as PublishStep.Blocked).code)
        assertTrue(publishStepOf(me()) is PublishStep.Form)
    }

    @Test fun gridScopeFiltersAndPaging() = runTest {
        val s = Server()
        val vm = MarketGridViewModel(MarketApi(s.api), signedIn())  // a signed-in student without a university sees all
        s.script.answer(body = list(item, extra = ""","nextBefore":17"""))
        vm.load()
        assertEquals("/api/market/items?university=all", s.path()); assertEquals(17L, vm.nextBefore.value); assertTrue(vm.season.value!!.active)
        s.script.answer(body = list(anon))
        vm.more()
        assertEquals("/api/market/items?university=all&before=17", s.path()); assertEquals(2, vm.state.value.data?.size)
        val own = MarketGridViewModel(MarketApi(s.api), FakeSession(MeResp(user = User(id = 7, university = "ENU"))))
        s.script.answer(body = emptyList); own.load()
        assertEquals("/api/market/items", s.path())
        own.setCategory0("books"); own.setCondition0("good")
        s.script.answer(body = emptyList); own.load()
        assertEquals("/api/market/items?category=books&condition=good", s.path())
    }

    @Test fun gridErrorKeepsServerWords() = runTest {
        val s = Server()
        val vm = MarketGridViewModel(MarketApi(s.api), signedOut)
        s.script.answer(404, errorJson("not_found", "Бет табылмады"))
        vm.load()
        assertEquals("Бет табылмады", vm.state.value.error?.message)
    }

    @Test fun itemLoadsAndReports() = runTest {
        val s = Server()
        val vm = MarketItemViewModel(MarketApi(s.api), signedIn())
        vm.select(17)
        s.script.answer(body = """{"item":$item}""")
        vm.load()
        assertEquals("/api/market/items/17?u=7", s.path()); assertEquals("Физика оқулығы", vm.state.value.data?.title)
        s.script.answer(body = """{"alreadyReported":true,"hidden":false}""")
        assertTrue(vm.report("scam", " text ").alreadyReported)
        assertEquals("""{"reason":"scam","text":"text"}""", s.last.text()); assertEquals("/api/market/items/17/report", s.path())
    }

    @Test fun itemNotFound() = runTest {
        val s = Server()
        val vm = MarketItemViewModel(MarketApi(s.api), signedOut)
        vm.select(1)
        s.script.answer(404, errorJson("item_not_found", "Зат табылмады"))
        vm.load()
        assertEquals("item_not_found", vm.state.value.error?.code); assertNull(vm.state.value.data)
    }

    @Test fun publishRulesThenForm() = runTest {
        val s = Server()
        val vm = MarketPublishViewModel(MarketApi(s.api), signedIn())
        s.script.answer(body = """{"canPublish":false,"blockers":["no_rules"],"rulesAccepted":false,"hasUsername":true,"banUntil":null,"today":0,"dailyLimit":3}""")
        vm.load()
        assertEquals(PublishStep.Rules, vm.step.value)
        s.script.answer(body = """{"ok":true}"""); s.script.answer(body = """{"canPublish":true,"blockers":[],"today":1,"dailyLimit":3}""")
        vm.acceptNow()
        assertEquals("/api/market/rules/accept", s.path(1)); assertTrue(vm.step.value is PublishStep.Form)
    }

    @Test fun publishSendsTheSiteBodyAndHandlesPendingAndErrors() = runTest {
        val s = Server()
        val vm = MarketPublishViewModel(MarketApi(s.api), signedIn())
        vm.edit { it.copy(title = " Шам ", category = "dorm", condition = "new", pickup = " 4-корпус ") }
        s.script.answer(201, """{"item":$anon,"pending":false}""")
        assertEquals(18L, vm.send())
        assertEquals("""{"title":"Шам","desc":"","category":"dorm","condition":"new","pickup":"4-корпус","photos":[]}""", s.last.text())
        assertEquals("http://127.0.0.1:8080", s.last.headers["Origin"])
        s.script.answer(201, """{"item":$anon,"pending":true}""")
        assertNull(vm.send()); assertEquals(PublishStep.Pending, vm.step.value)
        s.script.answer(429, errorJson("daily_limit", "Күніне 3 зат")); s.script.answer(body = """{"blockers":["daily_limit"],"dailyLimit":3}""")
        assertNull(vm.send())
        assertEquals("Күніне 3 зат", vm.error.value); assertTrue(vm.step.value is PublishStep.Blocked)
    }

    @Test fun publishNeedsCategoryAndCondition() = runTest {
        val s = Server()
        val vm = MarketPublishViewModel(MarketApi(s.api), signedIn())
        vm.edit { it.copy(title = "Шам") }
        assertNull(vm.send()); assertEquals(0, s.script.requests.size)
    }

    @Test fun mineActions() = runTest {
        val s = Server()
        val vm = MarketMineViewModel(MarketApi(s.api), signedIn())
        val it = ApiJson.decodeFromString(MarketItem.serializer(), item)
        val mineList = """{"items":[$item]}"""
        s.script.answer(body = mineList); vm.load()
        assertEquals("/api/market/mine", s.path()); assertEquals(1, vm.state.value.data?.size)
        s.script.answer(body = """{"item":$item}"""); s.script.answer(body = mineList)
        vm.toggleReservedNow(it)
        assertEquals("PATCH", s.script.requests[1].method.value); assertEquals("""{"status":"reserved"}""", s.script.requests[1].text())
        s.script.answer(body = """{"ok":true,"badgeAwarded":true}"""); s.script.answer(body = mineList)
        vm.giveNow(it, "thanks", "badge")
        assertEquals("badge", vm.message.value); assertEquals("/api/market/items/17/given", s.path(3))
        s.script.answer(body = """{"item":$item}"""); s.script.answer(body = mineList)
        vm.extendNow(it, "ext")
        assertEquals("ext", vm.message.value)
        s.script.answer(body = """{"deleted":true}"""); s.script.answer(body = """{"items":[]}""")
        vm.deleteNow(it, "gone")
        assertEquals("DELETE", s.script.requests[7].method.value); assertEquals("gone", vm.message.value); assertEquals(0, vm.state.value.data?.size)
    }

    @Test fun mineFailureIsShownVerbatim() = runTest {
        val s = Server()
        val vm = MarketMineViewModel(MarketApi(s.api), signedIn())
        val it = ApiJson.decodeFromString(MarketItem.serializer(), item)
        s.script.answer(404, errorJson("item_not_found", "Зат табылмады"))
        vm.extendNow(it, "ext")
        assertEquals("Зат табылмады", vm.message.value); assertFalse(vm.busyId.value != 0L)
    }
}

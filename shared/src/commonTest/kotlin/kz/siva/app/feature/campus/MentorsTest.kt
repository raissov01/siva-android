package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.mentors.MentorPair
import kz.siva.app.feature.campus.mentors.MentorSummary
import kz.siva.app.feature.campus.mentors.MentorsApi
import kz.siva.app.feature.campus.mentors.MentorsHomeViewModel
import kz.siva.app.feature.campus.mentors.MentorsMeViewModel
import kz.siva.app.feature.campus.mentors.MentorsRoute
import kz.siva.app.feature.campus.mentors.MentorNeeds
import kz.siva.app.feature.campus.mentors.Pairs
import kz.siva.app.feature.campus.mentors.labelOf
import kz.siva.app.feature.campus.mentors.parseMentorsRoute
import kz.siva.app.net.ApiJson
import kz.siva.app.net.text

/** Samples are the JSON of docs/api/mentors.md (the Go code's contract); the live summary needs no account but varies, so it is not frozen here. */
class MentorsTest {
    private val summary = """{"university":"ENU","stats":{"university":"ENU","mentors":4,"freeMentors":1,"waiting":7,"typicalDays":5.5},
        "me":{"isAdult":true,"request":null,"mentorStatus":null},"groupMeetings":[{"id":"12","title":"Кеңес сағаты","startsAt":"2026-12-10T15:00","place":"Корпус 1","online":false,"url":""}]}"""
    private val pair = """{"id":3,"role":"mentee","need":"adaptation","university":"ENU","startedAt":"2026-11-10T10:00:00Z","continuedAt":null,"endedAt":null,"endReason":null,"myScore":null,
        "partner":{"id":5,"name":"Айгерім","university":"ENU","faculty":"IT","username":"aigerim_k"},"prompts":[{"kind":"check3","sentAt":"2026-12-01T10:00:00Z","answered":false}],"due":["check3"]}"""
    private val pairObj get() = ApiJson.decodeFromString(MentorPair.serializer(), pair)

    @Test fun parsesSummaryAndPairs() {
        val s = ApiJson.decodeFromString(MentorSummary.serializer(), summary)
        assertEquals(5.5, s.stats?.typicalDays); assertEquals(1, s.stats?.freeMentors); assertNull(s.me?.request); assertEquals("Кеңес сағаты", s.groupMeetings.single().title)
        val anonymous = ApiJson.decodeFromString(MentorSummary.serializer(), """{"university":null,"groupMeetings":[]}""")
        assertNull(anonymous.me); assertNull(anonymous.stats)
        val p = ApiJson.decodeFromString(Pairs.serializer(), """{"pairs":[$pair]}""").pairs.single()
        assertEquals(listOf("check3"), p.due); assertEquals("aigerim_k", p.partner.username)
    }

    @Test fun routesAndLabels() {
        assertEquals(MentorsRoute.Home, parseMentorsRoute("")); assertEquals(MentorsRoute.Me, parseMentorsRoute("me")); assertEquals(MentorsRoute.Become, parseMentorsRoute("become")); assertEquals(MentorsRoute.Unknown, parseMentorsRoute("x"))
        assertEquals("Оқу", labelOf(MentorNeeds, "study", Lang.KK)); assertEquals("Учёба", labelOf(MentorNeeds, "study", Lang.RU)); assertEquals("Study", labelOf(MentorNeeds, "study", Lang.EN))
    }

    @Test fun askSendsNeedGoalAndForcesGroupForMinors() = runTest {
        val s = Server()
        val vm = MentorsHomeViewModel(MentorsApi(s.api), signedIn())
        s.script.answer(body = summary.replace("\"isAdult\":true", "\"isAdult\":false")); vm.load()
        assertEquals("/api/mentors/summary?u=7", s.path())
        vm.setNeed("study"); vm.setGoal("  Қалай оқимын?  "); vm.setExpect("one_on_one")
        s.script.answer(201, """{"request":{"id":12,"need":"study","goal":"x","expect":"group","status":"waiting"},"groupOnly":true,"offerGroup":true}"""); s.script.answer(body = summary)
        vm.submitNow()
        assertEquals("""{"need":"study","goal":"Қалай оқимын?","expect":"group"}""", s.script.requests[1].text())
        assertTrue(vm.after.value!!.groupOnly); assertEquals("http://127.0.0.1:8080", s.script.requests[1].headers["Origin"])
    }

    @Test fun askNeedsAChoiceAndShowsServerErrors() = runTest {
        val s = Server()
        val vm = MentorsHomeViewModel(MentorsApi(s.api), signedIn())
        vm.submitNow(); assertEquals(0, s.script.requests.size)
        vm.setNeed("life")
        s.script.answer(409, errorJson("request_exists", "Сізде ашық сұраныс бар"))
        vm.submitNow()
        assertEquals("Сізде ашық сұраныс бар", vm.error.value); assertFalse(vm.busy.value)
    }

    @Test fun withdrawReloads() = runTest {
        val s = Server()
        val vm = MentorsHomeViewModel(MentorsApi(s.api), signedIn())
        s.script.answer(body = """{"ok":true}"""); s.script.answer(body = summary)
        vm.withdrawNow()
        assertEquals("/api/mentors/requests/close", s.path(0)); assertEquals("POST", s.script.requests[0].method.value); assertEquals("/api/mentors/summary?u=7", s.path(1))
    }

    @Test fun summaryErrorIsKept() = runTest {
        val s = Server()
        val vm = MentorsHomeViewModel(MentorsApi(s.api), signedOut)
        s.script.answer(404, errorJson("not_found", "Бет табылмады"))
        vm.load()
        assertEquals("/api/mentors/summary", s.path()); assertEquals("Бет табылмады", vm.state.value.error?.message)
    }

    @Test fun checkinOffersRematchWhenItWentBadAndRematchOpensARequest() = runTest {
        val s = Server()
        val vm = MentorsMeViewModel(MentorsApi(s.api), signedIn())
        val p = pairObj
        s.script.answer(body = """{"ok":true,"offerRematch":true}""")
        vm.checkin3Now(p, met = false, score = 2, thanks = "thanks")
        assertEquals("""{"kind":"check3","met":false,"score":2}""", s.last.text()); assertEquals("/api/mentors/pairs/3/checkin", s.path()); assertEquals(3L, vm.rematchFor.value); assertEquals("thanks", vm.message.value)
        s.script.answer(body = """{"ok":true}"""); s.script.answer(body = """{"mentor":null}"""); s.script.answer(body = """{"pairs":[]}""")
        vm.rematchNow(p, "new")
        assertEquals("""{"rematch":true}""", s.script.requests[1].text()); assertEquals(0L, vm.rematchFor.value)
    }

    @Test fun monthAnswersAndMessages() = runTest {
        val s = Server()
        val vm = MentorsMeViewModel(MentorsApi(s.api), signedIn())
        val reload = { s.script.answer(body = """{"mentor":null}"""); s.script.answer(body = """{"pairs":[]}""") }
        s.script.answer(body = """{"ok":true,"continued":true}"""); reload()
        vm.monthNow(pairObj, true, "continues", "saved", "closed")
        assertEquals("""{"kind":"month","continue":true}""", s.script.requests[0].text()); assertEquals("continues", vm.message.value)
        s.script.answer(body = """{"ok":true,"ended":true}"""); reload()
        vm.monthNow(pairObj, false, "continues", "saved", "closed")
        assertEquals("closed", vm.message.value)
    }

    @Test fun endScoreAndPause() = runTest {
        val s = Server()
        val vm = MentorsMeViewModel(MentorsApi(s.api), signedIn())
        val reload = { s.script.answer(body = """{"mentor":null}"""); s.script.answer(body = """{"pairs":[]}""") }
        s.script.answer(body = """{"ok":true}"""); reload()
        vm.endNow(pairObj, " busy ", 4, "ended")
        assertEquals("""{"reason":"busy","score":4}""", s.script.requests[0].text())
        s.script.answer(body = """{"ok":true}"""); reload()
        vm.scoreNow(pairObj, 5, "ty")
        assertEquals("""{"score":5}""", s.script.requests[3].text()); assertEquals("/api/mentors/pairs/3/score", s.path(3))
        s.script.answer(body = """{"mentor":{}}"""); reload()
        val m = ApiJson.decodeFromString(kz.siva.app.feature.campus.mentors.MentorProfile.serializer(), """{"userId":5,"status":"paused","areas":["study"]}""")
        vm.togglePauseNow(m, "resumed", "paused")
        assertEquals("PATCH", s.script.requests[6].method.value); assertEquals("""{"status":"approved"}""", s.script.requests[6].text()); assertEquals("resumed", vm.message.value)
    }

    @Test fun reportSendsReasonAndEndPair() = runTest {
        val s = Server()
        val vm = MentorsMeViewModel(MentorsApi(s.api), signedIn())
        s.script.answer(201, """{"submissionId":77}"""); s.script.answer(body = """{"mentor":null}"""); s.script.answer(body = """{"pairs":[]}""")
        vm.report(pairObj, "money", " text ", true)
        assertEquals("""{"reason":"money","text":"text","endPair":true}""", s.script.requests[0].text()); assertEquals("/api/mentors/pairs/3/report", s.path(0))
    }

    @Test fun failureOnPairActionKeepsServerWords() = runTest {
        val s = Server()
        val vm = MentorsMeViewModel(MentorsApi(s.api), signedIn())
        s.script.answer(409, errorJson("too_early", "Әлі ерте"))
        vm.checkin3Now(pairObj, true, 0, "t")
        assertEquals("Әлі ерте", vm.message.value); assertTrue(vm.failed.value); assertEquals(0L, vm.rematchFor.value)
    }
}

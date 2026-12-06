package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.core.Lang
import kz.siva.app.feature.campus.qa.QaAskForm
import kz.siva.app.feature.campus.qa.QaApi
import kz.siva.app.feature.campus.qa.QaAskViewModel
import kz.siva.app.feature.campus.qa.QaDetail
import kz.siva.app.feature.campus.qa.QaList
import kz.siva.app.feature.campus.qa.QaListViewModel
import kz.siva.app.feature.campus.qa.QaRoute
import kz.siva.app.feature.campus.qa.QaThreadViewModel
import kz.siva.app.feature.campus.qa.canSend
import kz.siva.app.feature.campus.qa.parseQaRoute
import kz.siva.app.feature.campus.qa.parseTags
import kz.siva.app.net.ApiJson
import kz.siva.app.net.text

/** Shapes below: the empty list is a real answer of the production API (unauthenticated GET, 2026-12-06); the questions
    and answers are written from backend/internal/community/qa.go (qaQuestion/qaAnswer json tags), as the live list is empty. */
class QaTest {
    private val emptyList = """{"facultyScoped":false,"questions":[],"subjectKey":"","university":""}"""
    private val question = """{"id":12,"subject":"Математика","subjectKey":"математика","facultyOnly":false,"title":"Туындыны қалай табамыз?","body":"Көмектесіңіздер",
        "tags":["туынды","емтихан"],"anonymous":false,"author":{"name":"Айгерім"},"status":"active","locked":false,"lockedReason":null,
        "acceptedAnswerId":31,"answers":2,"score":3,"voted":true,"mine":false,"createdAt":"2026-12-01T10:00:00Z","unknownField":1}"""
    private fun listJson(vararg q: String, next: String = "") = """{"facultyScoped":true,"questions":[${q.joinToString(",")}],"subjectKey":"","university":"KATU"$next}"""
    private fun detailJson(mine: Boolean = false) = """{"question":${question.replace("\"mine\":false", "\"mine\":$mine")},"answers":[
        {"id":31,"body":"Формуланы қолданыңыз","anonymous":true,"author":null,"score":1,"voted":false,"mine":false,"accepted":true,"createdAt":"2026-12-02T10:00:00Z"}]}"""

    @Test fun parsesTheRealEmptyList() {
        val l = ApiJson.decodeFromString(QaList.serializer(), emptyList)
        assertTrue(l.questions.isEmpty()); assertNull(l.nextBefore)
    }

    @Test fun parsesQuestionsAndThread() {
        val l = ApiJson.decodeFromString(QaList.serializer(), listJson(question, next = ""","nextBefore":12"""))
        val q = l.questions.single()
        assertEquals(listOf("туынды", "емтихан"), q.tags); assertEquals(31L, q.acceptedAnswerId); assertEquals("Айгерім", q.author?.name)
        assertNull(q.lockedReason); assertEquals(12L, l.nextBefore)
        val d = ApiJson.decodeFromString(QaDetail.serializer(), detailJson())
        assertTrue(d.answers.single().accepted); assertNull(d.answers.single().author)
    }

    @Test fun routesLikeTheSite() {
        assertEquals(QaRoute.Home, parseQaRoute(""))
        assertEquals(QaRoute.Question(42), parseQaRoute("42"))
        assertEquals(QaRoute.Board("Математика"), parseQaRoute("s:Математика"))
        assertEquals(QaRoute.New(""), parseQaRoute("new"))
        assertEquals(QaRoute.New("Физика"), parseQaRoute("new:Физика"))
        assertEquals(QaRoute.Home, parseQaRoute("junk"))
    }

    @Test fun tagsAndTextRules() {
        assertEquals(listOf("туынды", "емтихан"), parseTags("#Туынды, емтихан,  туынды"))
        assertNull(parseTags("a"))
        assertNull(parseTags("one two three four five six"))
        assertTrue(TextRules.hasPhoneOrHandle("жаз @student_1 осында"))
        assertTrue(TextRules.hasPhoneOrHandle("+7 701 123 45 67"))
        assertFalse(TextRules.hasPhoneOrHandle("https://www.khanacademy.org/math"))
        assertEquals("кеше", agoDays(1, Lang.KK)); assertEquals("5 дней назад", agoDays(5, Lang.RU)); assertEquals("2 дня назад", agoDays(2, Lang.RU))
    }

    @Test fun askFormNeedsHonestyAndLengths() {
        val ok = QaAskForm(subject = "Математика", title = "Туындыны қалай табамыз?", honesty = true)
        assertTrue(ok.canSend())
        assertFalse(ok.copy(honesty = false).canSend())
        assertFalse(ok.copy(title = "қысқа").canSend())
        assertFalse(ok.copy(body = "жазыңыз +77011234567").canSend())
        assertFalse(ok.copy(tags = "x").canSend())
    }

    @Test fun listLoadsFiltersAndShowsServerErrors() = runTest {
        val s = Server()
        val vm = QaListViewModel(QaApi(s.api), signedIn())
        s.script.answer(body = listJson(question, next = ""","nextBefore":12"""))
        vm.load()
        assertEquals(1, vm.state.value.data?.size); assertFalse(vm.state.value.loading); assertEquals(12L, vm.nextBefore.value)
        assertEquals("/api/qa/questions", s.path())
        s.script.answer(body = listJson(question.replace("\"id\":12", "\"id\":5")))
        vm.more()
        assertEquals("/api/qa/questions?before=12", s.path())
        assertEquals(listOf(12L, 5L), vm.state.value.data?.map { it.id }); assertNull(vm.nextBefore.value)
        vm.applySubject("Мат ан")
        s.script.answer(body = emptyList)
        vm.load()
        assertEquals("/api/qa/questions?subject=%D0%9C%D0%B0%D1%82%20%D0%B0%D0%BD", s.path())
        assertEquals(emptyList<Any>(), vm.state.value.data)
        s.script.answer(404, errorJson("not_found", "Бет табылмады"))
        vm.load()
        assertEquals("Бет табылмады", vm.state.value.error?.message)
        assertEquals(emptyList<Any>(), vm.state.value.data)
    }

    @Test fun offlineIsReportedNotThrown() = runTest {
        val s = Server()
        val vm = QaListViewModel(QaApi(s.api), signedOut)
        s.script.fail()
        vm.load()
        assertTrue(vm.state.value.error!!.offline); assertFalse(vm.state.value.loading)
    }

    @Test fun askSendsTheSiteBodyWithOriginAndOpensTheQuestion() = runTest {
        val s = Server()
        val vm = QaAskViewModel(QaApi(s.api), signedIn())
        vm.init("Физика")
        vm.edit { it.copy(title = "Қозғалыс заңы қандай?", tags = "физика, #Ньютон", honesty = true, anonymous = true) }
        s.script.answer(201, """{"question":$question}""")
        assertEquals(12L, vm.send())
        val r = s.last
        assertEquals("POST", r.method.value); assertEquals("/api/qa/questions", s.path()); assertEquals("http://127.0.0.1:8080", r.headers["Origin"]); assertEquals("sh_session=t", r.headers["Cookie"])
        val body = r.text()
        assertTrue(""""subject":"Физика"""" in body); assertTrue(""""tags":["физика","ньютон"]""" in body)
        assertTrue(""""scope":"university"""" in body); assertTrue(""""anonymous":true""" in body); assertTrue(""""honesty":true""" in body)
    }

    @Test fun askKeepsTheServerMessageOnFailure() = runTest {
        val s = Server()
        val vm = QaAskViewModel(QaApi(s.api), signedIn())
        vm.init("Физика"); vm.edit { it.copy(title = "Қозғалыс заңы қандай?", honesty = true) }
        s.script.answer(429, errorJson("rate_limited", "Күніне 5 сұрақ"))
        assertNull(vm.send())
        assertEquals("Күніне 5 сұрақ", vm.error.value); assertFalse(vm.busy.value)
    }

    @Test fun askNeverReachesTheServerWhenInvalid() = runTest {
        val s = Server()
        val vm = QaAskViewModel(QaApi(s.api), signedIn())
        vm.init("Физика"); vm.edit { it.copy(title = "қысқа") }
        assertNull(vm.send()); assertEquals(0, s.script.requests.size)
    }

    @Test fun voteAcceptAndAnswerReloadTheThread() = runTest {
        val s = Server()
        val vm = QaThreadViewModel(QaApi(s.api), signedIn())
        vm.select(12)
        s.script.answer(body = detailJson(mine = true)); vm.load()
        assertEquals("/api/qa/questions/12?u=7", s.path())
        s.script.answer(body = "{}"); s.script.answer(body = detailJson(true))
        assertTrue(vm.voteNow("answer", 31, voted = false))
        assertEquals("""{"kind":"answer","id":31,"up":true}""", s.script.requests[1].text())
        s.script.answer(body = """{"award":null}"""); s.script.answer(body = detailJson(true))
        assertTrue(vm.acceptNow(null))
        assertEquals("""{"answerId":null}""", s.script.requests[3].text())
        s.script.answer(201, "{}"); s.script.answer(body = detailJson(true))
        assertTrue(vm.answerNow("  Жауап осы  ", true))
        assertEquals("""{"body":"Жауап осы","anonymous":true}""", s.script.requests[5].text())
        assertFalse(vm.answerNow("жаз @student_1", false))
        assertEquals(6, s.script.requests.size)
    }

    @Test fun voteFailureShowsTheServerWords() = runTest {
        val s = Server()
        val vm = QaThreadViewModel(QaApi(s.api), signedOut)
        vm.select(12)
        s.script.answer(401, errorJson("unauthorized", "Алдымен кіріңіз"))
        assertFalse(vm.voteNow("question", 12, false))
        assertEquals("Алдымен кіріңіз", vm.message.value)
    }

    @Test fun notFoundThread() = runTest {
        val s = Server()
        val vm = QaThreadViewModel(QaApi(s.api), signedOut)
        vm.select(99)
        s.script.answer(404, errorJson("not_found", "Сұрақ табылмады"))
        vm.load()
        assertNull(vm.state.value.data); assertEquals("not_found", vm.state.value.error?.code)
        assertNotNull(vm.state.value.error)
    }
}

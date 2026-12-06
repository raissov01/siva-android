package kz.siva.app.feature.quiz

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text
import kz.siva.app.ui.await
import org.junit.After
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test

class FakeSession(signed: Boolean = true, override val needsConsent: Boolean = false, private val flags: Map<String, Boolean> = emptyMap()) : QuizSession {
    override val signedIn = MutableStateFlow(signed)
    override fun feature(name: String) = flags[name] ?: true
}

/** ViewModels against a scripted server (Ktor MockEngine) fed with the recorded local-backend responses: no network */
@OptIn(ExperimentalCoroutinesApi::class)
class QuizViewModelsTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private val tokens = FakeTokens("tok")
    private val api = QuizApi(Api(tokens, FakeEnv(base), script.engine))
    private var now = 1_000_000L
    private fun res(name: String) = javaClass.classLoader!!.getResource("quiz/$name")!!.readText()
    private fun body(i: Int): JsonObject = ApiJson.parseToJsonElement(script.requests[i].text()).jsonObject

    @Before fun up() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun down() { Dispatchers.resetMain() }

    /* ---------- library ---------- */

    @Test fun libraryLoadsThenAFailedReloadIsAnErrorStateNotAnEmptyList() {
        script.answer(body = res("browse.json"))
        val vm = QuizListViewModel(api, FakeSession())
        vm.start("discover")
        await { !vm.ui.value.loading }
        assertEquals(1, vm.ui.value.quizzes.size)
        assertTrue(script.requests[0].url.toString().endsWith("/api/quiz/quizzes?q=&page=0"))
        script.fail()
        vm.load()
        await { !vm.ui.value.loading }
        assertTrue(vm.ui.value.error!!.offline)
        assertTrue(vm.ui.value.quizzes.isEmpty())
    }

    @Test fun searchGoesToTheServerAndAnEmptyAnswerIsEmpty() {
        script.answer(body = res("browse.json"))
        script.answer(body = res("browse_empty.json"))
        val vm = QuizListViewModel(api, FakeSession())
        vm.start("discover")
        await { !vm.ui.value.loading }
        vm.setQuery("биология 2")
        vm.submitSearch()
        await { !vm.ui.value.loading && script.requests.size == 2 }
        val url = script.requests[1].url
        assertEquals("биология 2", url.parameters["q"])
        assertEquals("0", url.parameters["page"])
        assertTrue(vm.ui.value.quizzes.isEmpty())
        assertNull(vm.ui.value.error)
    }

    @Test fun accountTabsSignedOutShowTheWallWithoutARequest() {
        val vm = QuizListViewModel(api, FakeSession(signed = false))
        vm.start("mine")
        assertTrue(vm.ui.value.needsAccount)
        vm.selectTab("history")
        assertTrue(vm.ui.value.needsAccount)
        assertEquals(0, script.requests.size)
    }

    @Test fun historyAndHomeworkTabs() {
        script.answer(body = res("history.json"))
        script.answer(body = res("hw_mine.json"))
        val vm = QuizListViewModel(api, FakeSession())
        vm.start("history")
        await { !vm.ui.value.loading }
        assertEquals(60, vm.ui.value.history.single().percentage)
        vm.selectTab("homework")
        await { !vm.ui.value.loading && vm.ui.value.homework != null }
        assertEquals("FYVDJRBWF3", vm.ui.value.homework!!.assigned.single().code)
    }

    @Test fun homeworkTabOffWhenTheFlagIsOff() {
        val vm = QuizListViewModel(api, FakeSession(flags = mapOf("quizhw" to false)))
        vm.start("homework")
        assertNull(vm.ui.value.homework)
        assertFalse(vm.ui.value.loading)
        assertEquals(0, script.requests.size)
    }

    /* ---------- quiz page ---------- */

    @Test fun quizPageByShareCodeAndNotFound() {
        script.answer(body = res("share_play.json"))
        val vm = QuizDetailViewModel(api, FakeSession())
        vm.start("", "pNVvaLdmj2")
        await { !vm.ui.value.loading }
        assertTrue(script.requests[0].url.toString().endsWith("/api/quiz/s/pNVvaLdmj2"))
        assertEquals(12, vm.ui.value.quiz!!.questionCount)
        script.answer(404, res("not_found.json"))
        val vm2 = QuizDetailViewModel(api, FakeSession())
        vm2.start("999999", "")
        await { !vm2.ui.value.loading }
        assertEquals("quiz_not_found", vm2.ui.value.error!!.code)
        assertEquals("Тест табылмады.", vm2.ui.value.error!!.message)
    }

    /* ---------- practice ---------- */

    private fun answerFor(q: PlayQuestion): JsonElement? = when (q.type) {
        "mcq" -> JsonPrimitive(1)
        "true_false" -> JsonPrimitive(true)
        "fill_blank" -> JsonPrimitive("су")
        "reorder" -> null // skipped
        "matching" -> JsonObject(mapOf("Астана" to JsonPrimitive("Қазақстан"), "Париж" to JsonPrimitive("Франция")))
        else -> JsonPrimitive(0)
    }

    @Test fun aFullPracticeRunSubmitsOnceWithEveryAnswer() {
        script.answer(body = res("play.json"))
        val vm = QuizPlayViewModel(api, FakeSession(), clock = { now })
        vm.start(PlayArgs(id = "1"))
        await { vm.ui.value.run != null }
        val run = vm.ui.value.run!!
        assertEquals(12, run.questions.size)
        assertEquals(now + 30_000, run.deadline)
        repeat(12) { i ->
            val q = vm.ui.value.run!!.current!!
            assertEquals(i, vm.ui.value.run!!.index)
            vm.setAnswer(answerFor(q))
            now += 4_000
            if (i < 11) vm.next()
        }
        assertEquals(1, script.requests.size)
        script.answer(201, res("attempt_result.json"))
        vm.next()
        await { vm.ui.value.result != null }
        val req = script.requests[1]
        assertTrue(req.url.toString().endsWith("/api/quiz/quizzes/1/attempts"))
        assertEquals(base, req.headers["Origin"])
        val b = body(1)
        val answers = b["answers"]!!.jsonArray
        assertEquals(12, answers.size)
        assertEquals((1L..12L).toList(), b["questionIds"]!!.jsonArray.map { it.jsonPrimitive.long })
        assertEquals(4, answers[0].jsonObject["timeSpent"]!!.jsonPrimitive.content.toInt())
        assertEquals("null", answers[4].jsonObject["answer"].toString(), "the skipped reorder goes as null")
        assertEquals("pNVvaLdmj2", b["share"]!!.jsonPrimitive.content, "share || quiz.shareCode, like play.tsx")
        assertEquals(0L, b["retryOf"]!!.jsonPrimitive.long)
        assertEquals(60, vm.ui.value.result!!.percentage)
        assertTrue(vm.ui.value.playedHere)
    }

    @Test fun aPartPlaysOnlyItsRangeAndABadRangeSaysSo() {
        script.answer(body = res("play.json"))
        val vm = QuizPlayViewModel(api, FakeSession(), clock = { now })
        vm.start(PlayArgs(id = "1", from = "3", limit = "2"))
        await { vm.ui.value.run != null }
        assertEquals(listOf(3L, 4L), vm.ui.value.run!!.questions.map { it.id })
        script.answer(body = res("play.json"))
        val bad = QuizPlayViewModel(api, FakeSession(), clock = { now })
        bad.start(PlayArgs(id = "1", from = "40", limit = "2"))
        await { !bad.ui.value.loading }
        assertTrue(bad.ui.value.loadError!!.message.contains("аралығы"))
    }

    @Test fun aSubmitErrorKeepsTheRunAndShowsTheServerText() {
        script.answer(body = res("play.json"))
        val vm = QuizPlayViewModel(api, FakeSession(), clock = { now })
        vm.start(PlayArgs(id = "1", from = "1", limit = "1"))
        await { vm.ui.value.run != null }
        script.answer(409, """{"error":{"code":"live_running","message":"Бұл тест қазір тірі ойында жүріп жатыр."}}""")
        vm.next()
        await { !vm.ui.value.busy && vm.ui.value.error != null }
        assertEquals("live_running", vm.ui.value.error!!.code)
        assertNotNull(vm.ui.value.run)
        assertNull(vm.ui.value.result)
    }

    @Test fun retryingTheMistakesOfAStoredAttempt() {
        script.answer(body = res("attempt_get.json"))
        val vm = QuizPlayViewModel(api, FakeSession(), clock = { now })
        vm.start(PlayArgs(id = "1", attempt = "1"))
        await { vm.ui.value.result != null }
        assertFalse(vm.ui.value.playedHere)
        script.answer(body = res("retry.json"))
        vm.retryWrong()
        await { vm.ui.value.run != null }
        assertTrue(script.requests[1].url.toString().endsWith("/api/quiz/attempts/1/retry"))
        assertEquals(5, vm.ui.value.run!!.questions.size)
        assertEquals(1L, vm.ui.value.retryOf)
        repeat(4) { vm.next() }
        script.answer(201, res("attempt_result.json"))
        vm.next()
        await { vm.ui.value.result != null }
        assertEquals(1L, body(2)["retryOf"]!!.jsonPrimitive.long)
        assertEquals(listOf(2L, 4L, 5L, 8L, 10L), body(2)["questionIds"]!!.jsonArray.map { it.jsonPrimitive.long })
    }

    @Test fun guestLinkPlaysWithoutAnAccountAndRetriesLocally() {
        script.answer(body = res("play.json"))
        val vm = QuizPlayViewModel(api, FakeSession(signed = false), clock = { now })
        vm.start(PlayArgs(id = "0", guest = "G".repeat(32)))
        await { vm.ui.value.run != null }
        assertTrue(script.requests[0].url.toString().endsWith("/api/quiz/guest/" + "G".repeat(32)))
        repeat(11) { vm.next() }
        script.answer(200, res("attempt_guest.json"))
        vm.next()
        await { vm.ui.value.result != null }
        assertTrue(script.requests[1].url.toString().endsWith("/attempts"))
        assertTrue(script.requests[1].url.toString().contains("/api/quiz/guest/"))
        assertNull(body(1)["share"], "the guest submit has no share field")
        assertNull(vm.ui.value.result!!.attemptId)
        script.answer(body = res("play.json"))
        vm.retryWrong()
        await { !vm.ui.value.busy && vm.ui.value.result == null && vm.ui.value.run != null }
        assertEquals(listOf(2L), vm.ui.value.run!!.questions.map { it.id }, "only the wrong one of the guest result")
    }

    /* ---------- homework ---------- */

    @Test fun homeworkOpenJoinPlaySubmitAndReload() {
        script.answer(body = res("hw_open.json"))
        script.answer(body = res("hw_join.json"))
        val vm = HomeworkViewModel(api, FakeSession(), clock = { now })
        vm.start("FYVDJRBWF3")
        await { vm.ui.value.homework != null && script.requests.size == 2 }
        assertTrue(script.requests[1].url.toString().endsWith("/api/quiz/hw/FYVDJRBWF3/join"), "a link homework joins the student's list")
        assertEquals(2, QuizLogic.attemptsLeft(vm.ui.value.homework!!))
        vm.begin()
        assertEquals(12, vm.ui.value.run!!.questions.size)
        repeat(11) { vm.setAnswer(JsonPrimitive(0)); vm.next() }
        script.answer(201, res("hw_result.json"))
        script.answer(body = res("hw_open_after.json"))
        script.answer(body = res("hw_join.json"))
        vm.next()
        await { vm.ui.value.homework?.attemptsUsed == 1 }
        assertTrue(script.requests[2].url.toString().endsWith("/api/quiz/hw/FYVDJRBWF3/attempts"))
        assertEquals(12, body(2)["answers"]!!.jsonArray.size)
        assertEquals(1, vm.ui.value.result!!.attemptsLeft)
        assertNull(vm.ui.value.run)
    }

    @Test fun homeworkWithoutAttemptsLeftShowsTheServerMessage() {
        script.answer(body = res("hw_open.json"))
        script.answer(body = res("hw_join.json"))
        val vm = HomeworkViewModel(api, FakeSession(), clock = { now })
        vm.start("FYVDJRBWF3")
        await { vm.ui.value.homework != null && script.requests.size == 2 }
        vm.begin()
        repeat(11) { vm.next() }
        script.answer(409, res("hw_no_attempts.json"))
        vm.next()
        await { vm.ui.value.error != null }
        assertEquals("hw_no_attempts", vm.ui.value.error!!.code)
        assertEquals("Барлық әрекет жұмсалды.", vm.ui.value.error!!.message)
    }

    @Test fun homeworkNeedsAnAccount() {
        val vm = HomeworkViewModel(api, FakeSession(signed = false), clock = { now })
        vm.start("FYVDJRBWF3")
        assertTrue(vm.ui.value.needsAccount)
        assertEquals(0, script.requests.size)
    }

    @Test fun reportAndWithdraw() {
        script.answer(body = res("hw_report.json"))
        val vm = HomeworkReportViewModel(api, FakeSession())
        vm.start("1")
        await { vm.ui.value.report != null }
        assertEquals(1, vm.ui.value.report!!.completed)
        script.answer(body = """{"deleted":true}""")
        vm.remove()
        await { vm.ui.value.gone }
        assertEquals("DELETE", script.requests[1].method.value)
        assertTrue(script.requests[1].url.toString().endsWith("/api/quiz/homework/1"))
    }

    /* ---------- live ---------- */

    class FakeTransport : LiveTransport {
        override val origin = "http://127.0.0.1:8080"
        val incoming = Channel<String>(Channel.UNLIMITED)
        val sent = CopyOnWriteArrayList<String>()
        val urls = CopyOnWriteArrayList<String>()
        override suspend fun run(url: String, sendQueue: ReceiveChannel<String>, onOpen: () -> Unit, onText: suspend (String) -> Unit): Int? = coroutineScope {
            urls += url
            onOpen()
            val j = launch { for (m in sendQueue) sent += m }
            for (f in incoming) { onText(f); if (LiveReducer.isFinal(f)) break }
            j.cancel()
            1000
        }
    }

    @Test fun joinStoresTheIdentity() {
        val ids = LiveIdentityStore()
        script.answer(body = res("live_join.json"))
        val vm = LiveJoinViewModel(api, ids)
        vm.start("09a5651x")
        assertEquals("095651", vm.ui.value.code)
        vm.setNickname("А")
        assertFalse(vm.ui.value.canJoin)
        vm.setNickname("Айгерім")
        vm.join()
        await { vm.ui.value.joined != null }
        assertEquals("ya34DThfvgDvmkvk2snYJwzppjMTank7", ids.read("095651")!!.rejoinKey)
        assertEquals("Айгерім", body(0)["nickname"]!!.jsonPrimitive.content)
    }

    @Test fun livePlayerFollowsTheServerAndAnswersOnce() {
        val ids = LiveIdentityStore().apply { save(LiveIdentity("844233", "Айгерім", "rk")) }
        val t = FakeTransport()
        script.answer(body = res("live_join.json"))
        val vm = LiveViewModel(api, t, ids, FakeEnv(base), clock = { now })
        vm.start("844233")
        await { vm.ui.value.connection == "connected" }
        assertEquals("rk", body(0)["rejoinKey"]!!.jsonPrimitive.content, "a reconnect keeps the same player")
        assertTrue(t.urls.single().startsWith("ws://127.0.0.1:8097/api/quiz/live/ws?token=ey"))
        val frames = (ApiJson.parseToJsonElement(res("live_frames.json")) as JsonArray).map { it.toString() }
        frames.take(3).forEach { t.incoming.trySend(it) }
        await { vm.ui.value.phase == "question" }
        vm.submit()
        assertTrue(t.sent.isEmpty(), "no answer chosen yet")
        vm.setAnswer(JsonPrimitive(1))
        vm.submit()
        await { t.sent.size == 1 }
        assertEquals("""{"type":"answer","index":0,"answer":1}""", t.sent.single())
        assertTrue(vm.ui.value.pending)
        vm.submit()
        t.incoming.trySend(frames[3])
        await { vm.ui.value.acked }
        t.incoming.trySend(frames[4])
        await { vm.ui.value.phase == "reveal" }
        assertEquals(992, vm.ui.value.score)
        assertEquals(1, t.sent.size, "answered once")
        frames.drop(5).take(5).forEach { t.incoming.trySend(it) }
        await { vm.ui.value.connection == "ended" }
        assertTrue(vm.ui.value.ended)
        assertEquals("host", vm.ui.value.endedReason)
    }

    @Test fun liveWithoutAnIdentityAsksToJoin() {
        val vm = LiveViewModel(api, FakeTransport(), LiveIdentityStore(), FakeEnv(base), clock = { now })
        vm.start("111111")
        assertTrue(vm.ui.value.needsJoin)
        assertEquals(0, script.requests.size)
    }

    @Test fun aDeadRoomEndsWithoutRetrying() {
        val ids = LiveIdentityStore().apply { save(LiveIdentity("000000", "Айгерім", "rk")) }
        script.answer(404, res("live_not_found.json"))
        val vm = LiveViewModel(api, FakeTransport(), ids, FakeEnv(base), clock = { now })
        vm.start("000000")
        await { vm.ui.value.connection == "ended" }
        assertEquals("live_not_found", vm.ui.value.errorCode)
        assertEquals(1, script.requests.size)
    }
}

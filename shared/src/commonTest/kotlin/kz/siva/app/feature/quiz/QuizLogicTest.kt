package kz.siva.app.feature.quiz

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kz.siva.app.core.Lang

class QuizLogicTest {
    private val ten = (1..10).toList()

    @Test fun quizRangeLikeTheWeb() {
        assertEquals(ten, QuizLogic.quizRange(ten, null, null), "no params → all")
        assertEquals(listOf(3, 4, 5), QuizLogic.quizRange(ten, "3", "3"))
        assertEquals(listOf(9, 10), QuizLogic.quizRange(ten, "9", "50"), "a part may run past the end")
        assertEquals((1..4).toList(), QuizLogic.quizRange(ten, null, "4"), "from defaults to 1")
        assertEquals((6..10).toList(), QuizLogic.quizRange(ten, "6", null), "limit defaults to all")
        assertEquals((1..10).toList(), QuizLogic.quizRange(ten, "", ""), "empty values fall back like `|| '1'`")
        assertEquals(emptyList(), QuizLogic.quizRange(ten, "11", "1"), "from past the end")
        assertEquals(emptyList(), QuizLogic.quizRange(ten, "0", "1"))
        assertEquals(emptyList(), QuizLogic.quizRange(ten, "2.5", "1"), "not an integer")
        assertEquals(emptyList(), QuizLogic.quizRange(ten, "x", "1"))
        assertEquals(emptyList(), QuizLogic.quizRange(ten, "1", "0"))
        assertEquals(listOf(2), QuizLogic.quizRange(ten, "2.0", "1"), "Number('2.0') is an integer")
    }

    // lib/quizhw.test.ts «attempts left: never negative, 0 once closed»
    @Test fun attemptsLeftNeverNegativeAndZeroWhenClosed() {
        assertEquals(2, QuizLogic.attemptsLeft(2, 0, false))
        assertEquals(0, QuizLogic.attemptsLeft(2, 3, false))
        assertEquals(0, QuizLogic.attemptsLeft(2, 0, true))
    }

    @Test fun answerTextPerShape() {
        val mcq = PlayQuestion(type = "mcq", options = listOf("a", "b", ""))
        assertEquals("Жауап жоқ", QuizLogic.answerText(null, mcq, Lang.KK))
        assertEquals("Нет ответа", QuizLogic.answerText(JsonNull, mcq, Lang.RU))
        assertEquals("No answer", QuizLogic.answerText(JsonPrimitive(""), mcq, Lang.EN))
        assertEquals("b", QuizLogic.answerText(JsonPrimitive(1), mcq, Lang.KK))
        assertEquals("3", QuizLogic.answerText(JsonPrimitive(2), mcq, Lang.KK), "an empty option falls back to its number")
        assertEquals("8", QuizLogic.answerText(JsonPrimitive(7), mcq, Lang.KK))
        assertEquals("Бұрыс", QuizLogic.answerText(JsonPrimitive(false), mcq, Lang.KK))
        assertEquals("a · b", QuizLogic.answerText(JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(1))), mcq, Lang.KK))
        assertEquals("x · y", QuizLogic.answerText(JsonArray(listOf(JsonPrimitive("x"), JsonPrimitive("y"))), mcq, Lang.KK))
        assertEquals("су", QuizLogic.answerText(JsonPrimitive("су"), PlayQuestion(type = "fill_blank"), Lang.KK))
        // "true" as a string stays text (a fill-blank answer), it is not a boolean
        assertEquals("true", QuizLogic.answerText(JsonPrimitive("true"), PlayQuestion(type = "fill_blank"), Lang.KK))
        val hot = PlayQuestion(type = "hotspot", zones = listOf(Zone("z1"), Zone("z2")))
        assertEquals("Area 2", QuizLogic.answerText(JsonPrimitive("z2"), hot, Lang.EN))
        assertEquals("Аймақ 0", QuizLogic.answerText(JsonPrimitive("gone"), hot, Lang.KK), "web: findIndex −1 + 1")
        val comp = PlayQuestion(type = "comprehension", subQuestions = listOf(SubQuestion("s1", "mcq", "Q1", listOf("иә", "жоқ")), SubQuestion("s2", "true_false", "Q2")))
        assertEquals("Q1: жоқ; Q2: Дұрыс; s9: x",
            QuizLogic.answerText(JsonObject(mapOf("s1" to JsonPrimitive(1), "s2" to JsonPrimitive(true), "s9" to JsonPrimitive("x"))), comp, Lang.KK))
    }

    @Test fun optionOrderShufflesOnlyWhenAsked() {
        assertEquals(listOf(0, 1, 2, 3), QuizLogic.optionOrder(4, false))
        val o = QuizLogic.optionOrder(6, true, Random(7))
        assertEquals((0..5).toSet(), o.toSet())
        assertNotEquals((0..5).toList(), o)
    }

    @Test fun timerSecondsRoundUp() {
        assertEquals(30, QuizLogic.secondsLeft(30_000, 0))
        assertEquals(1, QuizLogic.secondsLeft(1_000, 1))
        assertEquals(0, QuizLogic.secondsLeft(1_000, 5_000))
    }

    @Test fun limitFallsBackToTheQuiz() {
        assertEquals(20, QuizLogic.limitOf(PlayQuestion(timeLimit = 20), 30))
        assertEquals(30, QuizLogic.limitOf(PlayQuestion(timeLimit = 0), 30))
    }

    // lib/points.ts awardText + plural
    @Test fun awardText() {
        assertEquals("", QuizLogic.awardText(null, Lang.KK))
        assertEquals("", QuizLogic.awardText(PointsAward(0, 0), Lang.KK))
        assertEquals("+10 XP · +2 монета", QuizLogic.awardText(PointsAward(10, 2), Lang.KK))
        assertEquals("+10 XP · +2 монеты", QuizLogic.awardText(PointsAward(10, 2), Lang.RU))
        assertEquals("+5 монет", QuizLogic.awardText(PointsAward(0, 5), Lang.RU))
        assertEquals("+21 монета", QuizLogic.awardText(PointsAward(0, 21), Lang.RU))
        assertEquals("+11 монет", QuizLogic.awardText(PointsAward(0, 11), Lang.RU))
    }

    @Test fun partsAndPartLinks() {
        assertEquals(listOf(1 to 50, 51 to 50, 101 to 20), QuizLogic.parts(120, 50))
        assertEquals(emptyList(), QuizLogic.parts(120, 0))
        assertEquals(emptyList(), QuizLogic.parts(120, 121))
        val pub = QuizMeta(id = 7, visibility = "public", shareCode = "Ab3dE5fG7h")
        assertEquals("/quiz/7/play?from=51&limit=50", QuizLogic.partPath(pub, "", 51, 50))
        assertEquals("/quiz/7/play?from=1&limit=5&share=Ab3dE5fG7h", QuizLogic.partPath(pub.copy(visibility = "unlisted"), "", 1, 5))
        assertEquals("/quiz/7/play?from=1&limit=5&share=XY", QuizLogic.partPath(pub, "XY", 1, 5))
    }

    @Test fun dueTextOnTheAlmatyClock() {
        assertEquals("20 қараша, 23:00", QuizLogic.dueText("2026-11-20T18:00:00Z", Lang.KK))
        assertEquals("20 ноября, 23:00", QuizLogic.dueText("2026-11-20T18:00:00Z", Lang.RU))
        assertEquals("November 20, 23:00", QuizLogic.dueText("2026-11-20T23:00:00+05:00", Lang.EN))
        assertEquals("nope", QuizLogic.dueText("nope", Lang.KK))
    }

    @Test fun liveSocketUrl() {
        assertEquals("wss://studenthub.studywithraissov.com/api/quiz/live/ws?token=a.b",
            QuizLogic.liveSocketUrl("a.b", "wss://studenthub.studywithraissov.com/api/quiz/live/ws", "https://x"))
        assertEquals("ws://127.0.0.1:8097/api/quiz/live/ws?token=t", QuizLogic.liveSocketUrl("t", "ws://127.0.0.1:8097/api/quiz/live/ws", "https://x"))
        assertEquals("wss://site.kz/api/quiz/live/ws?token=t", QuizLogic.liveSocketUrl("t", "", "https://site.kz/"))
        assertEquals("ws://10.0.2.2:8080/api/quiz/live/ws?token=t", QuizLogic.liveSocketUrl("t", "", "http://10.0.2.2:8080"))
        assertEquals("wss://h/ws?x=1&token=new", QuizLogic.liveSocketUrl("new", "https://h/ws?x=1&token=old", ""))
        assertTrue(QuizLogic.isLiveCode("095651"))
        assertTrue(!QuizLogic.isLiveCode("09565") && !QuizLogic.isLiveCode("09565a"))
    }

    @Test fun pathsToScreens() {
        assertEquals(QuizDest.Library("discover"), QuizLinks.match("/quiz"))
        assertEquals(QuizDest.Library("history"), QuizLinks.match("/quiz?tab=history"))
        assertEquals(QuizDest.Library("discover"), QuizLinks.match("/quiz?tab=bogus"))
        assertEquals(QuizDest.Quiz("12"), QuizLinks.match("/quiz/12"))
        assertEquals(QuizDest.Shared("Ab3dE5fG7h"), QuizLinks.match("/quiz/s/Ab3dE5fG7h"))
        assertEquals(QuizDest.Play("12", share = "XY", from = "51", limit = "50"), QuizLinks.match("/quiz/12/play?from=51&limit=50&share=XY"))
        assertEquals(QuizDest.Play("12", attempt = "5"), QuizLinks.match("/quiz/12/play?attempt=5"))
        assertEquals(QuizDest.Play("12", retry = "9"), QuizLinks.match("/quiz/12/play?retry=9"))
        assertEquals(QuizDest.Guest("abc"), QuizLinks.match("/quiz/guest/abc"))
        assertEquals(QuizDest.Join("482913"), QuizLinks.match("/quiz/join?code=482913"))
        assertEquals(QuizDest.Join("482913"), QuizLinks.match("/quiz/live?code=482913"), "the joinUrl the Go handler emits")
        assertEquals(QuizDest.Live("482913"), QuizLinks.match("/quiz/live/482913"))
        assertEquals(QuizDest.HomeworkTask("FYVDJRBWF3"), QuizLinks.match("/quiz/hw/FYVDJRBWF3"))
        assertEquals(QuizDest.HomeworkReport("4"), QuizLinks.match("/quiz/homework/4"))
        for (p in listOf("/quiz/new", "/quiz/new?ready=1", "/quiz/12/edit", "/quiz/12/host", "/quiz/12/game?share=x")) assertEquals(QuizDest.Web(p), QuizLinks.match(p))
        assertEquals(null, QuizLinks.match("/cafe"))
    }

    @Test fun playRunAdvancesAndTimesLikeTheWeb() {
        val qs = listOf(PlayQuestion(id = 1, timeLimit = 20, options = listOf("a", "b")), PlayQuestion(id = 2, options = listOf("c", "d")))
        var r = PlayRun.start(qs, 30, shuffle = false, now = 1_000)
        assertEquals(21_000, r.deadline)
        assertEquals(listOf(0, 1), r.orders["1"])
        r = r.copy(answer = JsonPrimitive(1))
        val all = r.withCurrent(8_499) // 7.499 s → 7 (Math.round)
        assertEquals(listOf(AnswerInput(1, JsonPrimitive(1), 7)), all)
        r = r.advance(all, 9_000)
        assertEquals(1, r.index); assertEquals(null, r.answer); assertEquals(39_000, r.deadline); assertTrue(r.isLast)
        assertEquals(8, r.withCurrent(16_500).last().timeSpent, "7.5 s rounds up to 8 like Math.round")
        assertEquals(null, r.withCurrent(16_500).last().answer, "skipped")
    }

    @Test fun answersJsonKeepsOnlyTheThreeFields() {
        val j = QuizApi.answersJson(listOf(AnswerInput(41, JsonPrimitive(1), 7), AnswerInput(42, null, 0))).toString()
        assertEquals("""[{"questionId":41,"answer":1,"timeSpent":7},{"questionId":42,"answer":null,"timeSpent":0}]""", j)
    }
}

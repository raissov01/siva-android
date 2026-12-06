package kz.siva.app.feature.quiz

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kz.siva.app.core.Lang
import kz.siva.app.net.ApiJson
import org.junit.Test

/**
 * Real responses of the Go quiz API, recorded from a LOCAL backend (studenthub-platform, FEATURE_QUIZ + FEATURE_QUIZHW,
 * one quiz with all 12 question types, see resources/quiz/_source_quiz.json) — never production. Production's public
 * library was empty on 2026-12-06 (GET /api/quiz/quizzes → {"hasMore":false,"quizzes":[]}, the browse_empty shape).
 */
class QuizParseTest {
    private fun res(name: String) = javaClass.classLoader!!.getResource("quiz/$name")!!.readText()

    @Test fun libraryAndMine() {
        val b = ApiJson.decodeFromString(QuizList.serializer(), res("browse.json"))
        assertEquals(1, b.quizzes.size)
        assertFalse(b.hasMore)
        val q = b.quizzes[0]
        assertEquals("Биология: жасуша", q.title)
        assertEquals(12, q.questionCount)
        assertEquals("public", q.visibility)
        assertTrue(q.shuffle)
        assertEquals(10, q.shareCode!!.length)
        assertTrue(ApiJson.decodeFromString(QuizList.serializer(), res("browse_empty.json")).quizzes.isEmpty())
        assertTrue(ApiJson.decodeFromString(QuizList.serializer(), res("mine.json")).quizzes.single().isMine)
    }

    @Test fun playViewHasEveryTypeAndNoKeys() {
        val p = ApiJson.decodeFromString(QuizPlay.serializer(), res("play.json"))
        assertEquals(QuestionType.ALL.toSet(), p.questions.map { it.type }.toSet())
        assertEquals(12, p.questions.size)
        val byType = p.questions.associateBy { it.type }
        assertEquals(listOf("3", "4", "5"), byType.getValue("mcq").options)
        assertTrue(byType.getValue("mcq_multi").multi)
        assertEquals(20, byType.getValue("true_false").timeLimit)
        assertEquals(setOf("бір", "екі", "үш"), byType.getValue("reorder").items.toSet())
        assertEquals(listOf("Астана", "Париж"), byType.getValue("matching").lefts)
        assertEquals(2, byType.getValue("matching").rights.size)
        assertEquals(listOf("жеміс", "көкөніс"), byType.getValue("categorization").categories)
        assertEquals(3, byType.getValue("comprehension").subQuestions.size)
        assertEquals("Күн — жұлдыз. Ай — серік.", byType.getValue("comprehension").passage)
        val hot = byType.getValue("hotspot")
        assertTrue(hot.imageUrl!!.startsWith("/api/quiz/media/"))
        assertEquals(listOf("z1", "z2"), hot.zones.map { it.id })
        assertEquals(50.0, hot.zones[1].x)
        val lab = byType.getValue("labeling")
        assertNull(lab.zones[0].label, "labels never reach the player")
        assertEquals(setOf("Бас", "Аяқ"), lab.labels.toSet())
        // the raw play view has no key fields at all
        val raw = res("play.json")
        for (k in listOf("correctIndex", "correctIndexes", "correctBool", "\"answers\"", "correctZone", "explanation")) assertFalse(raw.contains(k), k)
        assertEquals(p.questions.size, ApiJson.decodeFromString(QuizPlay.serializer(), res("share_play.json")).questions.size)
    }

    @Test fun signedInResultWithReview() {
        val r = ApiJson.decodeFromString(QuizResult.serializer(), res("attempt_result.json"))
        assertEquals(1L, r.attemptId)
        assertEquals(60, r.percentage)
        assertEquals(6.67, r.score)
        assertEquals(11, r.maxScore) // the poll is not graded
        assertEquals(5, r.wrongCount)
        val poll = r.answers.first { it.type == "poll" }
        assertFalse(poll.graded)
        assertNull(poll.correct.takeIf { it !is kotlinx.serialization.json.JsonNull })
        val skipped = r.answers.first { it.type == "reorder" }
        assertTrue(skipped.given == null || skipped.given is kotlinx.serialization.json.JsonNull)
        assertFalse(skipped.isCorrect)
        val comp = r.answers.first { it.type == "comprehension" }
        assertEquals(0.667, kotlin.math.round(comp.credit * 1000) / 1000)
        assertTrue(comp.correct is JsonObject)
        assertEquals("Қосу", r.answers[0].explanation)
        // the stored copy and the history row
        assertEquals(r.answers.size, ApiJson.decodeFromString(QuizResult.serializer(), res("attempt_get.json")).answers.size)
        val h = ApiJson.decodeFromString(AttemptList.serializer(), res("history.json")).attempts.single()
        assertEquals(60, h.percentage); assertEquals(1L, h.quizId)
    }

    @Test fun guestResultIsNotStored() {
        val r = ApiJson.decodeFromString(QuizResult.serializer(), res("attempt_guest.json"))
        assertNull(r.attemptId)
        assertEquals(3, r.total)
        assertNull(r.points)
    }

    @Test fun retryViewCarriesTheAttempt() {
        val p = ApiJson.decodeFromString(QuizPlay.serializer(), res("retry.json"))
        assertEquals(1L, p.retryOf)
        assertEquals(listOf(2L, 4L, 5L, 8L, 10L), p.questions.map { it.id })
    }

    @Test fun answerTextOfRealResults() {
        val r = ApiJson.decodeFromString(QuizResult.serializer(), res("attempt_result.json"))
        fun given(type: String, lang: Lang = Lang.KK) = r.answers.first { it.type == type }.let { QuizLogic.answerText(it.given, it.view.copy(type = it.type), lang) }
        fun key(type: String, lang: Lang = Lang.KK) = r.answers.first { it.type == type }.let { QuizLogic.answerText(it.correct, it.view.copy(type = it.type), lang) }
        assertEquals("4", given("mcq"))
        assertEquals("4", given("mcq_multi"))
        assertEquals("2 · 5", key("mcq_multi"))
        assertEquals("Дұрыс", given("true_false"))
        assertEquals("Верно", given("true_false", Lang.RU))
        assertEquals("су · water", key("fill_blank"))
        assertEquals("Жауап жоқ", given("reorder"))
        assertEquals("бір · екі · үш", key("reorder"))
        assertEquals("Астана: Қазақстан; Париж: Франция", key("matching"))
        assertEquals("100", key("dropdown"))
        assertEquals("Аймақ 2", key("hotspot"))
        val hot = r.answers.first { it.type == "hotspot" }
        assertEquals("Область 1", QuizLogic.answerText(JsonPrimitive("z1"), hot.view.copy(type = hot.type), Lang.RU))
        assertEquals("a: Бас; b: Аяқ", key("labeling"))
        assertEquals("Күн деген не?: жұлдыз; Ай — серік: Дұрыс; Күн — ...: жұлдыз", key("comprehension"))
    }

    @Test fun homeworkShapes() {
        val o = ApiJson.decodeFromString(HomeworkOpen.serializer(), res("hw_open.json"))
        assertEquals("FYVDJRBWF3", o.homework.code)
        assertNull(o.homework.groupId)
        assertEquals(2, o.homework.maxAttempts)
        assertNull(o.homework.bestPercentage)
        assertEquals(12, o.questions.size)
        assertFalse(o.homework.isOwner)
        assertEquals(0L, o.homework.quizId, "the quiz id is the owner's only")
        val res = ApiJson.decodeFromString(HomeworkResult.serializer(), res("hw_result.json"))
        assertEquals(1, res.attemptsLeft)
        assertEquals(60, res.percentage)
        val after = ApiJson.decodeFromString(HomeworkOpen.serializer(), res("hw_open_after.json")).homework
        assertEquals(1, after.attemptsUsed); assertEquals(60, after.bestPercentage)
        val mine = ApiJson.decodeFromString(HomeworkMine.serializer(), res("hw_mine.json"))
        assertEquals(1, mine.assigned.size); assertTrue(mine.created.isEmpty())
        val owner = ApiJson.decodeFromString(HomeworkOpen.serializer(), res("hw_owner_open.json"))
        assertTrue(owner.homework.isOwner)
        val rep = ApiJson.decodeFromString(HomeworkReport.serializer(), res("hw_report.json"))
        assertEquals(listOf(0, 0, 0, 1, 0), rep.distribution)
        assertEquals(60, rep.average)
        assertEquals(5, rep.hardest.size)
        assertEquals(60, rep.students.single().best)
        // homework results never carry a given answer or a key
        assertFalse(res("hw_result.json").contains("\"correct\":"))
        assertFalse(res("hw_result.json").contains("\"given\""))
    }

    @Test fun liveShapesAndFrames() {
        val info = ApiJson.decodeFromString(LiveInfo.serializer(), res("live_info.json"))
        assertEquals("lobby", info.status); assertEquals(100, info.maxPlayers)
        val t = ApiJson.decodeFromString(LiveTicket.serializer(), res("live_join.json"))
        assertEquals("Айгерім", t.nickname)
        assertEquals(32, t.rejoinKey.length)
        assertTrue(t.wsUrl.endsWith("/api/quiz/live/ws"))
        val frames = ApiJson.parseToJsonElement(res("live_frames.json")) as JsonArray
        var s = LiveUi(code = "844233")
        val now = 1_000_000L
        val seen = mutableListOf<LiveUi>()
        for (f in frames) { s = LiveReducer.reduce(s, f.toString(), now); seen += s }
        // hello → lobby
        assertEquals("Биология: жасуша", seen[0].title); assertEquals(12, seen[0].total); assertEquals("lobby", seen[0].phase)
        assertEquals(listOf("Айгерім"), seen[1].players.map { it.nickname })
        // question: the countdown follows the server's deadline, not a local start
        assertEquals("question", seen[2].phase); assertEquals("2+2?", seen[2].question!!.prompt); assertEquals(now + 30_000, seen[2].deadline)
        assertTrue(seen[3].acked)
        // reveal for the player
        assertEquals("reveal", seen[4].phase)
        assertEquals(true, seen[4].reveal!!.isCorrect); assertEquals(992, seen[4].reveal!!.points); assertEquals(992, seen[4].score); assertEquals(1, seen[4].streak)
        assertEquals("1", (seen[4].reveal!!.correct as JsonPrimitive).content)
        assertEquals("late", seen[5].errorCode)
        assertEquals("mcq_multi", seen[6].question!!.type); assertEquals("", seen[6].errorCode)
        assertEquals(0, seen[7].streak)
        val ended = seen[9]
        assertEquals("ended", ended.phase); assertTrue(ended.ended); assertEquals("host", ended.endedReason); assertEquals(992, ended.leaders.single().score)
        assertTrue(LiveReducer.isFinal(frames[9].toString()))
        assertEquals(ended, seen[10], "pong changes nothing")
    }

    @Test fun errorBodies() {
        for ((f, code) in listOf("not_found.json" to "quiz_not_found", "hw_no_attempts.json" to "hw_no_attempts", "hw_not_found.json" to "hw_not_found",
            "live_join_bad.json" to "bad_nickname", "live_not_found.json" to "live_not_found", "signed_out_mine.json" to "unauthorized")) {
            assertTrue(res(f).contains("\"code\":\"$code\""), f)
        }
    }
}

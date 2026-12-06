package kz.siva.app.feature.quiz

import kotlin.math.ceil
import kotlin.random.Random
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kz.siva.app.core.Lang
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.platform.pad2
import kz.siva.app.platform.urlDecode
import kz.siva.app.platform.urlEncode

/** Pure quiz helpers ported from the web (components/quiz/{answer,play,split-links}.tsx, lib/quizhw.ts, lib/quiz-live.ts, lib/points.ts).
    Grading is NOT here on purpose: the server grades every attempt against keys the client never receives. */
object QuizLogic {

    /**
     * components/quiz/split-links.tsx quizRange: `?from=&limit=` (1-based) picks a part of the quiz. Neither given →
     * all questions; a non-integer or out-of-range value → no questions (the page then says the range is invalid).
     * [from] / [limit] are the raw query values (null = absent), as URLSearchParams gives them.
     */
    fun <T> quizRange(questions: List<T>, from: String?, limit: String?): List<T> {
        if (from == null && limit == null) return questions
        val f = jsNumber(from?.ifEmpty { null } ?: "1")
        val l = jsNumber(limit?.ifEmpty { null } ?: questions.size.toString())
        if (f == null || l == null || f < 1 || l < 1 || f > questions.size) return emptyList()
        val start = (f - 1).toInt()
        val end = minOf(questions.size.toLong(), f - 1 + l).toInt()
        return questions.subList(start, end)
    }

    /** JS Number(s) restricted to integers (Number.isInteger): "2" → 2, "2.0" → 2, "2.5" / "x" → null */
    private fun jsNumber(s: String): Long? {
        val t = s.trim()
        if (t.isEmpty()) return 0
        val d = t.toDoubleOrNull() ?: return null
        if (d.isNaN() || d.isInfinite() || d != kotlin.math.floor(d)) return null
        return d.toLong()
    }

    /** the visual order of options: shuffled only when the quiz says so; answers stay original indexes */
    fun optionOrder(count: Int, shuffle: Boolean, random: Random = Random): List<Int> {
        val idx = MutableList(count) { it }
        if (shuffle) for (i in idx.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val t = idx[i]; idx[i] = idx[j]; idx[j] = t
        }
        return idx
    }

    /** the time a question gets: its own limit, else the quiz's time per question (seconds) */
    fun limitOf(q: PlayQuestion, timePerQuestion: Int): Int = if (q.timeLimit > 0) q.timeLimit else timePerQuestion

    /** seconds left on the timer, rounded up, never negative (answer.tsx Timer) */
    fun secondsLeft(deadlineMs: Long, nowMs: Long): Int = maxOf(0, ceil((deadlineMs - nowMs) / 1000.0).toInt())

    private fun isNull(v: JsonElement?) = v == null || v is JsonNull

    /** components/quiz/answer.tsx answerText: a given or correct answer as text, in the question's terms */
    fun answerText(value: JsonElement?, q: PlayQuestion, lang: Lang): String {
        if (isNull(value)) return lang.t("Жауап жоқ", "Нет ответа", "No answer")
        when (value) {
            is JsonPrimitive -> {
                if (value.isString) {
                    if (value.content.isEmpty()) return lang.t("Жауап жоқ", "Нет ответа", "No answer")
                    if (q.type == QuestionType.HOTSPOT) {
                        val n = q.zones.indexOfFirst { it.id == value.content } + 1
                        return lang.t("Аймақ", "Область", "Area") + " " + n
                    }
                    return value.content
                }
                value.booleanOrNull?.let { return if (it) lang.t("Дұрыс", "Верно", "True") else lang.t("Бұрыс", "Неверно", "False") }
                return numberText(value, q)
            }
            is JsonArray -> return value.joinToString(" · ") { v ->
                if (v is JsonPrimitive && !v.isString && v.booleanOrNull == null) numberText(v, q)
                else if (v is JsonPrimitive) v.content else v.toString()
            }
            is JsonObject -> return value.entries.joinToString("; ") { (k, v) ->
                val sub = q.subQuestions.firstOrNull { it.id == k }
                val view = if (sub != null) PlayQuestion(type = sub.type, prompt = sub.prompt, options = sub.options) else PlayQuestion()
                "${sub?.prompt?.ifEmpty { null } ?: k}: ${answerText(v, view, lang)}"
            }
            else -> return value.toString()
        }
    }

    private fun numberText(v: JsonPrimitive, q: PlayQuestion): String {
        val i = v.intOrNull
        if (i != null) return q.options.getOrNull(i)?.ifEmpty { null } ?: (i + 1).toString()
        val d = v.doubleOrNull ?: return v.content
        return (d + 1).toString()
    }

    /** lib/quizhw.ts attemptsLeft: never negative, 0 once closed */
    fun attemptsLeft(maxAttempts: Int, attemptsUsed: Int, closed: Boolean): Int = if (closed) 0 else maxOf(0, maxAttempts - attemptsUsed)
    fun attemptsLeft(h: Homework): Int = attemptsLeft(h.maxAttempts, h.attemptsUsed, h.closed)

    /** the labels of the report's distribution buckets */
    val BUCKETS = listOf("0–19%", "20–39%", "40–59%", "60–79%", "80–100%")

    private val MONTHS_GEN = mapOf(
        Lang.KK to listOf("қаңтар", "ақпан", "наурыз", "сәуір", "мамыр", "маусым", "шілде", "тамыз", "қыркүйек", "қазан", "қараша", "желтоқсан"),
        Lang.RU to listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"),
        Lang.EN to listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"),
    )

    /** a homework deadline on the Almaty wall clock: «9 желтоқсан, 17:10» (the web's toLocaleString day/month/hour/minute) */
    fun dueText(dueAt: String, lang: Lang): String {
        val at = AlmatyDate.parseInstant(dueAt) ?: return dueAt
        val t = at.toLocalDateTime(AlmatyDate.ZONE)
        val m = MONTHS_GEN.getValue(lang)[t.date.month.ordinal]
        val hm = pad2(t.hour) + ":" + pad2(t.minute)
        return if (lang == Lang.EN) "$m ${t.date.day}, $hm" else "${t.date.day} $m, $hm"
    }

    /** a short date of an attempt («6 жел» / «6 дек»), the web's toLocaleDateString */
    fun shortDate(iso: String, lang: Lang): String {
        val at: Instant = AlmatyDate.parseInstant(iso) ?: return iso.take(10)
        return AlmatyDate.fDate(at.toLocalDateTime(AlmatyDate.ZONE).date, lang)
    }

    /** lib/points.ts awardText: «+10 XP · +2 монета», empty when nothing was earned */
    fun awardText(a: PointsAward?, lang: Lang): String {
        if (a == null || (a.xp <= 0 && a.coins <= 0)) return ""
        val parts = mutableListOf<String>()
        if (a.xp > 0) parts += "+${a.xp} XP"
        if (a.coins > 0) parts += lang.t("+${a.coins} монета", "+${a.coins} ${plural(a.coins, "монета", "монеты", "монет")}",
            "+${a.coins} " + if (a.coins == 1) "coin" else "coins")
        return parts.joinToString(" · ")
    }

    fun plural(n: Int, one: String, few: String, many: String): String {
        val m10 = n % 10; val m100 = n % 100
        if (m10 == 1 && m100 != 11) return one
        if (m10 in 2..4 && (m100 < 10 || m100 >= 20)) return few
        return many
    }

    /** split-links.tsx: the parts of [count] questions by [size]; empty when the size is not 1…count */
    fun parts(count: Int, size: Int): List<Pair<Int, Int>> {
        if (size < 1 || size > count) return emptyList()
        return (0 until (count + size - 1) / size).map { i -> (i * size + 1) to minOf(size, count - i * size) }
    }

    /** /quiz/{id}/play?from=&limit=&share= — the link of a part (share kept for unlisted quizzes) */
    fun partPath(quiz: QuizMeta, share: String, start: Int, count: Int): String {
        val code = share.ifEmpty { if (quiz.visibility == "unlisted") quiz.shareCode.orEmpty() else "" }
        return "/quiz/${quiz.id}/play?from=$start&limit=$count" + (if (code.isNotEmpty()) "&share=" + urlEncode(code) else "")
    }

    /** the share code the result screen and submit carry (play.tsx resultShare / submit share) */
    fun shareFor(share: String, quiz: QuizMeta?): String =
        share.ifEmpty { if (quiz?.visibility == "unlisted") quiz.shareCode.orEmpty() else "" }

    /** lib/quiz-live.ts quizSocketURL: the ticket's wsUrl (or <base>/api/quiz/live/ws), ws/wss by scheme, ?token= */
    fun liveSocketUrl(token: String, wsUrl: String, baseUrl: String): String {
        val u = wsUrl.ifEmpty { baseUrl.trimEnd('/') + "/api/quiz/live/ws" }
        val scheme = u.substringBefore("://", "https").lowercase()
        val rest = u.substringAfter("://", u)
        val ws = if (scheme == "http" || scheme == "ws") "ws" else "wss"
        val noQuery = rest.substringBefore('?')
        val query = rest.substringAfter('?', "").split('&').filter { it.isNotEmpty() && it.substringBefore('=') != "token" }
        return "$ws://$noQuery?" + (query + ("token=" + urlEncode(token))).joinToString("&")
    }

    /** a 6-digit live game code */
    fun isLiveCode(s: String) = s.length == 6 && s.all { it in '0'..'9' }

    internal fun queryParam(query: String, key: String): String? =
        query.split('&').firstOrNull { it.substringBefore('=') == key }?.let { urlDecode(it.substringAfter('=', "")) }
}

/** where a /quiz path of the site opens in the app (the orchestrator wires each to a screen) */
sealed interface QuizDest {
    data class Library(val tab: String) : QuizDest
    data class Quiz(val id: String) : QuizDest
    data class Shared(val code: String) : QuizDest
    data class Play(val id: String, val share: String = "", val attempt: String = "", val retry: String = "", val from: String? = null, val limit: String? = null) : QuizDest
    data class Guest(val code: String) : QuizDest
    data class Join(val code: String) : QuizDest
    data class Live(val code: String) : QuizDest
    data class HomeworkTask(val code: String) : QuizDest
    data class HomeworkReport(val id: String) : QuizDest
    /** creating, editing, hosting and the game mode stay on the site (in-app web view) */
    data class Web(val path: String) : QuizDest
}

object QuizLinks {
    /** a site path ('/quiz/12/play?share=ab') → its destination; null when it is not a quiz page */
    fun match(path: String): QuizDest? {
        val p = path.substringBefore('#')
        val q = p.substringAfter('?', "")
        val parts = p.substringBefore('?').trim('/').split('/').filter { it.isNotEmpty() }.map { urlDecode(it) }
        if (parts.firstOrNull() != "quiz") return null
        fun param(k: String) = QuizLogic.queryParam(q, k)
        val s = parts.drop(1)
        return when {
            s.isEmpty() -> QuizDest.Library(param("tab")?.takeIf { it in TABS } ?: "discover")
            s.size == 1 && s[0] == "new" -> QuizDest.Web(path)
            s.size == 1 && s[0] == "join" -> QuizDest.Join(param("code").orEmpty())
            s.size == 1 && s[0] == "live" -> QuizDest.Join(param("code").orEmpty())
            s.size == 2 && s[0] == "live" -> QuizDest.Live(s[1])
            s.size == 2 && s[0] == "s" -> QuizDest.Shared(s[1])
            s.size == 2 && s[0] == "guest" -> QuizDest.Guest(s[1])
            s.size == 2 && s[0] == "hw" -> QuizDest.HomeworkTask(s[1])
            s.size == 2 && s[0] == "homework" -> QuizDest.HomeworkReport(s[1])
            s.size == 1 -> QuizDest.Quiz(s[0])
            s.size == 2 && s[1] == "play" -> QuizDest.Play(s[0], param("share").orEmpty(), param("attempt").orEmpty(), param("retry").orEmpty(), param("from"), param("limit"))
            s.size == 2 && (s[1] == "edit" || s[1] == "host" || s[1] == "game") -> QuizDest.Web(path)
            else -> QuizDest.Web(path)
        }
    }

    val TABS = listOf("discover", "mine", "history", "homework")
}

package kz.siva.app.feature.quiz

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.urlEncode

/**
 * The student side of /api/quiz (docs/api/quiz.md, frontend/src/lib/quiz-api.ts quizApi + hwApi). Every call goes
 * through the shared [Api]: the session cookie, `Origin` on writes and `Accept-Language` are added there, and
 * errors arrive as ApiException with the server's code and kk/ru message.
 */
open class QuizApi(private val api: Api) {
    private val root = "/api/quiz"
    private fun enc(s: String) = urlEncode(s)

    /** the site's origin, for share links (the API and the site share a host) */
    open val siteUrl: String get() = api.baseUrl

    open suspend fun browse(q: String = "", page: Int = 0): QuizList =
        ApiJson.decodeFromString(QuizList.serializer(), api.get("$root/quizzes?q=${enc(q)}&page=$page"))

    open suspend fun mine(): QuizList = ApiJson.decodeFromString(QuizList.serializer(), api.get("$root/mine"))

    /** the play view by id, or by share code when [share] is set (the web's quizApi.play) */
    open suspend fun play(id: String, share: String = ""): QuizPlay =
        ApiJson.decodeFromString(QuizPlay.serializer(), api.get(if (share.isNotEmpty()) "$root/s/${enc(share)}" else "$root/quizzes/${enc(id)}/play"))

    open suspend fun guest(code: String): QuizPlay = ApiJson.decodeFromString(QuizPlay.serializer(), api.get("$root/guest/${enc(code)}"))

    open suspend fun history(quizId: String = ""): AttemptList =
        ApiJson.decodeFromString(AttemptList.serializer(), api.get("$root/attempts?quizId=${enc(quizId)}"))

    open suspend fun result(attemptId: String): QuizResult = ApiJson.decodeFromString(QuizResult.serializer(), api.get("$root/attempts/${enc(attemptId)}"))

    open suspend fun retry(attemptId: Long): QuizPlay = ApiJson.decodeFromString(QuizPlay.serializer(), api.get("$root/attempts/$attemptId/retry"))

    open suspend fun submit(quizId: Long, answers: List<AnswerInput>, questionIds: List<Long>, retryOf: Long?, share: String): QuizResult {
        val body = buildJsonObject {
            put("answers", answersJson(answers))
            putJsonArray("questionIds") { questionIds.forEach { add(it) } }
            put("retryOf", retryOf ?: 0L)
            put("share", share)
        }
        return ApiJson.decodeFromString(QuizResult.serializer(), api.post("$root/quizzes/$quizId/attempts", body))
    }

    open suspend fun guestSubmit(code: String, answers: List<AnswerInput>, questionIds: List<Long>): QuizResult {
        val body = buildJsonObject {
            put("answers", answersJson(answers))
            putJsonArray("questionIds") { questionIds.forEach { add(it) } }
        }
        return ApiJson.decodeFromString(QuizResult.serializer(), api.post("$root/guest/${enc(code)}/attempts", body))
    }

    /** «Көшірме жасау»: a private copy → its id (the editor itself is on the site) */
    open suspend fun clone(id: Long, share: String = ""): Long {
        val text = api.post(if (share.isNotEmpty()) "$root/s/${enc(share)}/clone" else "$root/quizzes/$id/clone")
        return ApiJson.decodeFromString(CloneResp.serializer(), text).id
    }

    /** «Неге қате?» (FEATURE_STUDYAI): the explanation of one wrong answer of an own attempt */
    open suspend fun explain(attemptId: Long, position: Int, lang: String): String {
        val body = buildJsonObject { put("position", position); put("lang", lang) }
        return ApiJson.decodeFromString(ExplainResp.serializer(), api.post("$root/attempts/$attemptId/explain", body)).text
    }

    /* homework */
    open suspend fun hwMine(): HomeworkMine = ApiJson.decodeFromString(HomeworkMine.serializer(), api.get("$root/homework/mine"))
    open suspend fun hwOpen(code: String): HomeworkOpen = ApiJson.decodeFromString(HomeworkOpen.serializer(), api.get("$root/hw/${enc(code)}"))
    open suspend fun hwJoin(code: String) { api.post("$root/hw/${enc(code)}/join") }
    open suspend fun hwSubmit(code: String, answers: List<AnswerInput>): HomeworkResult =
        ApiJson.decodeFromString(HomeworkResult.serializer(), api.post("$root/hw/${enc(code)}/attempts", buildJsonObject { put("answers", answersJson(answers)) }))
    open suspend fun hwReport(id: String): HomeworkReport = ApiJson.decodeFromString(HomeworkReport.serializer(), api.get("$root/homework/${enc(id)}/report"))
    open suspend fun hwRemove(id: Long) { api.delete("$root/homework/$id") }

    /* live (player) */
    open suspend fun liveInfo(code: String): LiveInfo = ApiJson.decodeFromString(LiveInfo.serializer(), api.get("$root/live/sessions/${enc(code)}"))
    open suspend fun liveJoin(code: String, nickname: String, rejoinKey: String = ""): LiveTicket {
        val body = buildJsonObject { put("code", code); put("nickname", nickname); put("rejoinKey", rejoinKey) }
        return ApiJson.decodeFromString(LiveTicket.serializer(), api.post("$root/live/join", body))
    }

    companion object {
        fun answersJson(answers: List<AnswerInput>): JsonElement = buildJsonArray {
            answers.forEach { a ->
                add(buildJsonObject {
                    put("questionId", a.questionId)
                    put("answer", a.answer ?: JsonNull)
                    put("timeSpent", a.timeSpent)
                })
            }
        }
    }
}

@kotlinx.serialization.Serializable
private data class CloneResp(val id: Long = 0, val quiz: JsonObject? = null)

@kotlinx.serialization.Serializable
private data class ExplainResp(val text: String = "", val cached: Boolean = false)

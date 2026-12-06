package kz.siva.app.feature.quiz

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/* Wire types of the quiz API, the twins of frontend/src/lib/quiz-api.ts and lib/quizhw.ts; the Go structs in
   backend/internal/quiz (store.go Meta, model.go PlayView, attempts.go Result, homework.go Homework / HWResult / Report,
   live.go tickets) win. Every field has a default: the server omits what a type does not use (omitempty). An answer is
   kept as raw JSON ([JsonElement]): index, bool, string, list or object, exactly what the server grades. */

/** the 12 question types (docs/api/quiz.md); unknown types are shown with a «open on the site» fallback */
object QuestionType {
    const val MCQ = "mcq"
    const val MCQ_MULTI = "mcq_multi"
    const val TRUE_FALSE = "true_false"
    const val FILL_BLANK = "fill_blank"
    const val REORDER = "reorder"
    const val MATCHING = "matching"
    const val CATEGORIZATION = "categorization"
    const val DROPDOWN = "dropdown"
    const val POLL = "poll"
    const val HOTSPOT = "hotspot"
    const val LABELING = "labeling"
    const val COMPREHENSION = "comprehension"
    val ALL = listOf(MCQ, MCQ_MULTI, TRUE_FALSE, FILL_BLANK, REORDER, MATCHING, CATEGORIZATION, DROPDOWN, POLL, HOTSPOT, LABELING, COMPREHENSION)
}

/** quiz header (Go Meta) */
@Serializable
data class QuizMeta(
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    val subject: String = "",
    val visibility: String = "public",
    val isDraft: Boolean = false,
    val shareCode: String? = null,
    val timePerQuestion: Int = 30,
    val shuffle: Boolean = false,
    val source: String = "",
    val questionCount: Int = 0,
    val plays: Int = 0,
    val version: Int = 0,
    val createdAt: String = "",
    val updatedAt: String = "",
    val isMine: Boolean = false,
    val hidden: Boolean = false,
    val homeworkOpen: Boolean = false,
)

@Serializable
data class Zone(val id: String = "", val x: Double = 0.0, val y: Double = 0.0, val w: Double = 0.0, val h: Double = 0.0, val label: String? = null)

@Serializable
data class SubQuestion(val id: String = "", val type: String = QuestionType.MCQ, val prompt: String = "", val options: List<String> = emptyList())

/** a question as a player gets it: no key, no explanation (Go PlayQuestion + PlayView) */
@Serializable
data class PlayQuestion(
    val id: Long = 0,
    val position: Int = 0,
    val type: String = "",
    val prompt: String = "",
    val imageUrl: String? = null,
    val audioUrl: String? = null,
    val timeLimit: Int = 0,
    val options: List<String> = emptyList(),
    val multi: Boolean = false,
    val items: List<String> = emptyList(),
    val lefts: List<String> = emptyList(),
    val rights: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val zones: List<Zone> = emptyList(),
    val labels: List<String> = emptyList(),
    val passage: String? = null,
    val subQuestions: List<SubQuestion> = emptyList(),
)

/** GET /quizzes/{id}/play, /s/{code}, /guest/{code}, /attempts/{id}/retry */
@Serializable
data class QuizPlay(val quiz: QuizMeta = QuizMeta(), val questions: List<PlayQuestion> = emptyList(), val retryOf: Long? = null, val expiresAt: String? = null)

@Serializable
data class QuizList(val quizzes: List<QuizMeta> = emptyList(), val hasMore: Boolean = false)

/** one graded answer of a result (Go AnswerOut); [view] is the question's play view at the time */
@Serializable
data class ReviewedAnswer(
    val position: Int = 0,
    val questionId: Long? = null,
    val type: String = "",
    val prompt: String = "",
    val view: PlayQuestion = PlayQuestion(),
    val imageUrl: String? = null,
    val explanation: String? = null,
    val sourceQuote: String? = null,
    val sourcePage: Int = 0,
    val sourceFile: String? = null,
    val given: JsonElement? = null,
    val correct: JsonElement? = null,
    val credit: Double = 0.0,
    val isCorrect: Boolean = false,
    val graded: Boolean = false,
    val timeSpent: Int = 0,
)

/** what an attempt earned (internal/points); absent for guests or when FEATURE_POINTS is off */
@Serializable
data class PointsAward(val xp: Int = 0, val coins: Int = 0, val duplicate: Boolean = false, val capped: Boolean = false, val reason: String = "")

/** POST /quizzes/{id}/attempts, GET /attempts/{id}, POST /guest/{code}/attempts (Go Result) */
@Serializable
data class QuizResult(
    val attemptId: Long? = null,
    val quizId: Long = 0,
    val quizTitle: String = "",
    val mode: String = "",
    val retryOf: Long? = null,
    val score: Double = 0.0,
    val maxScore: Int = 0,
    val percentage: Int = 0,
    val correctCount: Int = 0,
    val total: Int = 0,
    val wrongCount: Int = 0,
    val timeSpent: Int = 0,
    val createdAt: String = "",
    val answers: List<ReviewedAnswer> = emptyList(),
    val points: PointsAward? = null,
)

@Serializable
data class AttemptSummary(
    val id: Long = 0, val quizId: Long = 0, val quizTitle: String = "", val mode: String = "", val score: Double = 0.0,
    val maxScore: Int = 0, val percentage: Int = 0, val correctCount: Int = 0, val total: Int = 0, val timeSpent: Int = 0,
    val createdAt: String = "",
)

@Serializable
data class AttemptList(val attempts: List<AttemptSummary> = emptyList())

/** one answer as the client sends it: only these three fields are read by the server */
data class AnswerInput(val questionId: Long, val answer: JsonElement?, val timeSpent: Int)

/* ---------- homework (FEATURE_QUIZHW) ---------- */

@Serializable
data class Homework(
    val id: Long = 0,
    val code: String = "",
    val quizId: Long = 0,
    val title: String = "",
    val subject: String = "",
    val note: String = "",
    val dueAt: String = "",
    val maxAttempts: Int = 1,
    val groupId: Long? = null,
    val groupName: String? = null,
    val questionCount: Int = 0,
    val timePerQuestion: Int = 30,
    val shuffle: Boolean = false,
    val closed: Boolean = false,
    val isOwner: Boolean = false,
    val attemptsUsed: Int = 0,
    val bestPercentage: Int? = null,
    val completed: Int = 0,
    val assigned: Int = 0,
    val createdAt: String = "",
)

@Serializable
data class HomeworkOpen(val homework: Homework = Homework(), val questions: List<PlayQuestion> = emptyList())

@Serializable
data class HomeworkMine(val assigned: List<Homework> = emptyList(), val created: List<Homework> = emptyList())

@Serializable
data class HomeworkAnswer(val position: Int = 0, val questionId: Long = 0, val graded: Boolean = false, val isCorrect: Boolean = false, val credit: Double = 0.0)

@Serializable
data class HomeworkResult(
    val attemptId: Long = 0, val score: Double = 0.0, val maxScore: Int = 0, val percentage: Int = 0, val correctCount: Int = 0,
    val total: Int = 0, val attemptsLeft: Int = 0, val answers: List<HomeworkAnswer> = emptyList(),
)

@Serializable
data class ReportStudent(val name: String = "", val attempts: Int = 0, val best: Int? = null, val lastAt: String? = null)

@Serializable
data class ReportQuestion(val questionId: Long = 0, val position: Int = 0, val prompt: String = "", val correct: Int = 0, val answered: Int = 0, val rate: Int = 0)

@Serializable
data class HomeworkReport(
    val homework: Homework = Homework(), val assigned: Int = 0, val completed: Int = 0, val students: List<ReportStudent> = emptyList(),
    val distribution: List<Int> = emptyList(), val hardest: List<ReportQuestion> = emptyList(), val average: Int? = null,
)

/* ---------- live games (player side) ---------- */

/** GET /live/sessions/{code}: the join screen check */
@Serializable
data class LiveInfo(val code: String = "", val status: String = "", val title: String = "", val questionCount: Int = 0, val players: Int = 0, val maxPlayers: Int = 0)

/** POST /live/join → a 2-minute WebSocket token (fetch a new one for every (re)connect) */
@Serializable
data class LiveTicket(
    val token: String = "", val wsUrl: String = "", val playerId: String = "", val nickname: String = "", val rejoinKey: String = "",
    val expiresAt: Long = 0, val status: String = "", val title: String = "",
)

@Serializable
data class Leader(val rank: Int = 0, val id: String = "", val nickname: String = "", val score: Int = 0, val correct: Int = 0)

@Serializable
data class LivePlayer(val id: String = "", val nickname: String = "", val online: Boolean = false)

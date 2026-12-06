package kz.siva.app.feature.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kz.siva.app.net.ApiException
import kz.siva.app.platform.nowMs

/** a failed load or action, as the screens show it: [offline] gets the «no connection» state */
data class QuizError(val message: String, val code: String = "", val status: Int = 0) {
    val offline get() = status == 0 && code == "offline"
    val unauthorized get() = status == 401
    companion object {
        fun of(e: Throwable): QuizError = when (e) {
            is ApiException -> QuizError(e.message, e.code, e.status)
            else -> QuizError(e.message ?: "", "local", -1)
        }
    }
}

/* ======================= one practice run (play.tsx / homework.tsx HomeworkPlay) ======================= */

/**
 * The questions of one run, the current answer and the timer. The timer is informational as on the web: when it
 * runs out the student may still answer; answers go to the server only at the end, in one submit.
 */
data class PlayRun(
    val questions: List<PlayQuestion>,
    val timePerQuestion: Int,
    val index: Int = 0,
    val answers: List<AnswerInput> = emptyList(),
    val answer: JsonElement? = null,
    val startedAt: Long = 0,
    val deadline: Long = 0,
    val expired: Boolean = false,
    /** visual option order per question (and per comprehension sub-question, key "id/sub") */
    val orders: Map<String, List<Int>> = emptyMap(),
) {
    val current: PlayQuestion? get() = questions.getOrNull(index)
    val isLast: Boolean get() = index + 1 == questions.size

    /** the answers with the current one appended (time spent rounded like Math.round) */
    fun withCurrent(now: Long): List<AnswerInput> {
        val q = current ?: return answers
        return answers + AnswerInput(q.id, answer, ((now - startedAt + 500).coerceAtLeast(0) / 1000).toInt())
    }

    fun advance(all: List<AnswerInput>, now: Long): PlayRun {
        val next = questions.getOrNull(index + 1)
        return copy(answers = all, index = index + 1, answer = null, expired = false, startedAt = now,
            deadline = now + (next?.let { QuizLogic.limitOf(it, timePerQuestion) } ?: timePerQuestion) * 1000L)
    }

    companion object {
        fun start(questions: List<PlayQuestion>, timePerQuestion: Int, shuffle: Boolean, now: Long, random: Random = Random): PlayRun {
            val orders = buildMap {
                for (q in questions) {
                    put(q.id.toString(), QuizLogic.optionOrder(q.options.size, shuffle, random))
                    for (s in q.subQuestions) put("${q.id}/${s.id}", QuizLogic.optionOrder(s.options.size, shuffle, random))
                }
            }
            val first = questions.firstOrNull()
            return PlayRun(questions, timePerQuestion, startedAt = now,
                deadline = now + (first?.let { QuizLogic.limitOf(it, timePerQuestion) } ?: timePerQuestion) * 1000L, orders = orders)
        }
    }
}

/* ======================= /quiz — library, mine, history, homework ======================= */

data class QuizListUi(
    val tab: String = "discover",
    val query: String = "",
    val search: String = "",
    val page: Int = 0,
    val loading: Boolean = true,
    val error: QuizError? = null,
    val quizzes: List<QuizMeta> = emptyList(),
    val hasMore: Boolean = false,
    val history: List<AttemptSummary> = emptyList(),
    val homework: HomeworkMine? = null,
    /** the tab needs an account and there is none: the sign-in card, no request */
    val needsAccount: Boolean = false,
)

class QuizListViewModel(private val api: QuizApi, private val session: QuizSession) : ViewModel() {
    private val _ui = MutableStateFlow(QuizListUi())
    val ui: StateFlow<QuizListUi> = _ui.asStateFlow()
    val signedIn = session.signedIn
    val homeworkOn: Boolean get() = session.feature("quizhw")
    private var started = false
    private var seq = 0

    fun start(tab: String) {
        if (started) return
        started = true
        _ui.value = _ui.value.copy(tab = if (tab in QuizLinks.TABS) tab else "discover")
        load()
    }

    fun load() {
        val s = _ui.value
        val my = ++seq
        val needsAccount = s.tab != "discover" && (!session.signedIn.value || session.needsConsent)
        if (needsAccount) { _ui.value = s.copy(loading = false, needsAccount = true, error = null); return }
        if (s.tab == "homework" && !homeworkOn) { _ui.value = s.copy(loading = false, needsAccount = false, error = null, homework = null); return }
        _ui.value = s.copy(loading = true, error = null, needsAccount = false)
        viewModelScope.launch {
            try {
                val next = when (s.tab) {
                    "history" -> _ui.value.copy(history = api.history().attempts)
                    "homework" -> _ui.value.copy(homework = api.hwMine())
                    "mine" -> api.mine().let { _ui.value.copy(quizzes = it.quizzes, hasMore = false) }
                    else -> api.browse(s.search, s.page).let { _ui.value.copy(quizzes = it.quizzes, hasMore = it.hasMore) }
                }
                if (my == seq) _ui.value = next.copy(loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // a failed request is an error state: no cards from the previous answer, no «no quizzes found»
                if (my == seq) _ui.value = _ui.value.copy(loading = false, error = QuizError.of(e), quizzes = emptyList(), history = emptyList(), hasMore = false)
            }
        }
    }

    fun selectTab(t: String) {
        if (t == _ui.value.tab) return
        _ui.value = _ui.value.copy(tab = t, page = 0, error = null)
        load()
    }

    fun setQuery(q: String) { _ui.value = _ui.value.copy(query = q.take(100)) }

    fun submitSearch() {
        val s = _ui.value
        if (s.query == s.search && s.page == 0 && !s.loading && s.error == null) return
        _ui.value = s.copy(search = s.query, page = 0)
        load()
    }

    fun page(delta: Int) {
        _ui.value = _ui.value.copy(page = (_ui.value.page + delta).coerceAtLeast(0))
        load()
    }

    /** signing in elsewhere: reload the tab that was waiting for an account */
    fun refreshIfGated() { if (_ui.value.needsAccount && session.signedIn.value) load() }
}

/* ======================= /quiz/[id], /quiz/s/[code] ======================= */

data class QuizDetailUi(val loading: Boolean = true, val error: QuizError? = null, val quiz: QuizMeta? = null, val busy: Boolean = false,
                        val actionError: QuizError? = null, val clonedId: Long? = null)

class QuizDetailViewModel(private val api: QuizApi, private val session: QuizSession) : ViewModel() {
    private val _ui = MutableStateFlow(QuizDetailUi())
    val ui: StateFlow<QuizDetailUi> = _ui.asStateFlow()
    val signedIn = session.signedIn
    val canClone: Boolean get() = session.signedIn.value && !session.needsConsent
    val homeworkOn: Boolean get() = session.feature("quizhw")
    private var id = ""
    private var share = ""
    val siteUrl: String get() = api.siteUrl

    private var started = false

    fun start(id: String, share: String) {
        if (started && this.id == id && this.share == share) return
        this.id = id; this.share = share; started = true
        load()
    }

    fun load() {
        _ui.value = QuizDetailUi(loading = true)
        viewModelScope.launch {
            try { _ui.value = QuizDetailUi(loading = false, quiz = api.play(id, share).quiz) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = QuizDetailUi(loading = false, error = QuizError.of(e)) }
        }
    }

    fun clone() {
        val q = _ui.value.quiz ?: return
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, actionError = null)
        viewModelScope.launch {
            try { _ui.value = _ui.value.copy(busy = false, clonedId = api.clone(q.id, share)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(busy = false, actionError = QuizError.of(e)) }
        }
    }

    fun clonedHandled() { _ui.value = _ui.value.copy(clonedId = null) }
}

/* ======================= /quiz/[id]/play (and /quiz/guest/[code]) ======================= */

/** what to play: a quiz (id + optional share code / part / retry), a stored attempt, or a guest capability link */
data class PlayArgs(
    val id: String = "",
    val share: String = "",
    val attempt: String = "",
    val retry: String = "",
    val from: String? = null,
    val limit: String? = null,
    val guest: String = "",
)

data class QuizPlayUi(
    val loading: Boolean = true,
    val loadError: QuizError? = null,
    val quiz: QuizMeta? = null,
    val retryOf: Long? = null,
    val run: PlayRun? = null,
    val busy: Boolean = false,
    val error: QuizError? = null,
    val result: QuizResult? = null,
    /** the result came from playing here (false: opened from history) */
    val playedHere: Boolean = false,
    val explanations: Map<Int, String> = emptyMap(),
    val explaining: Int? = null,
    val explainError: Pair<Int, String>? = null,
)

class QuizPlayViewModel(
    private val api: QuizApi,
    private val session: QuizSession,
    private val clock: () -> Long = ::nowMs,
    private val random: Random = Random,
) : ViewModel() {
    private val _ui = MutableStateFlow(QuizPlayUi())
    val ui: StateFlow<QuizPlayUi> = _ui.asStateFlow()
    val signedIn = session.signedIn
    val studyAiOn: Boolean get() = session.feature("studyai")
    private var args: PlayArgs? = null
    val currentArgs: PlayArgs get() = args ?: PlayArgs()

    fun start(a: PlayArgs) {
        if (args == a) return
        args = a
        _ui.value = QuizPlayUi(loading = true)
        viewModelScope.launch {
            try {
                when {
                    a.attempt.isNotEmpty() -> {
                        val r = api.result(a.attempt)
                        _ui.value = QuizPlayUi(loading = false, result = r)
                    }
                    a.guest.isNotEmpty() -> begin(api.guest(a.guest), all = true)
                    a.retry.toLongOrNull()?.let { it > 0 } == true -> {
                        val r = api.retry(a.retry.toLong())
                        if (r.questions.isEmpty()) throw LocalError(noRetry)
                        begin(r, all = true)
                    }
                    else -> begin(api.play(a.id, a.share), all = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalError) {
                _ui.value = QuizPlayUi(loading = false, loadError = QuizError(e.text.invoke(), "local", -1))
            } catch (e: Exception) {
                _ui.value = QuizPlayUi(loading = false, loadError = QuizError.of(e))
            }
        }
    }

    /** the screen hands in the language of messages made on the device */
    var lang: kz.siva.app.core.Lang = kz.siva.app.core.Lang.KK
    private val noRetry = { lang.t("Қайталайтын сұрақ жоқ.", "Нет вопросов для повторения.", "Nothing to retry.") }
    private val badRange = {
        lang.t("Сұрақтар аралығы жарамсыз. Квиз бетінен аралықты қайта таңдаңыз.", "Неверный диапазон вопросов. Выберите диапазон на странице квиза.",
            "Invalid question range. Choose a range on the quiz page.")
    }

    private class LocalError(val text: () -> String) : Exception()

    private fun begin(p: QuizPlay, all: Boolean) {
        val a = args ?: PlayArgs()
        val qs = if (all) p.questions else QuizLogic.quizRange(p.questions, a.from, a.limit)
        if (qs.isEmpty()) throw LocalError(if (a.from != null || a.limit != null) badRange else { -> lang.t("Сұрақтар жоқ.", "Нет вопросов.", "No questions.") })
        _ui.value = QuizPlayUi(loading = false, quiz = p.quiz, retryOf = p.retryOf, run = PlayRun.start(qs, p.quiz.timePerQuestion, p.quiz.shuffle, clock(), random))
    }

    fun setAnswer(v: JsonElement?) {
        val r = _ui.value.run ?: return
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(run = r.copy(answer = v))
    }

    fun expire() {
        val r = _ui.value.run ?: return
        if (!r.expired) _ui.value = _ui.value.copy(run = r.copy(expired = true))
    }

    /** «Келесі» / «Аяқтау»: the next question, or one submit with every answer */
    fun next() {
        val s = _ui.value
        val r = s.run ?: return
        val quiz = s.quiz ?: return
        if (s.busy || r.current == null) return
        val now = clock()
        val all = r.withCurrent(now)
        if (!r.isLast) { _ui.value = s.copy(run = r.advance(all, now), error = null); return }
        val a = args ?: PlayArgs()
        _ui.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val ids = r.questions.map { it.id }
                val res = if (a.guest.isNotEmpty()) api.guestSubmit(a.guest, all, ids)
                    else api.submit(quiz.id, all, ids, s.retryOf, a.share.ifEmpty { quiz.shareCode.orEmpty() })
                _ui.value = _ui.value.copy(busy = false, result = res, playedHere = true, run = r.copy(answers = all))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, error = QuizError.of(e))
            }
        }
    }

    /** «Қате жауаптарды қайталау»: a stored attempt → /attempts/{id}/retry; a guest result → the wrong ones again */
    fun retryWrong() {
        val s = _ui.value
        val res = s.result ?: return
        if (s.busy) return
        val a = args ?: PlayArgs()
        _ui.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val p: QuizPlay = if (res.attemptId != null) api.retry(res.attemptId) else {
                    val wrong = res.answers.filter { it.graded && !it.isCorrect }.mapNotNull { it.questionId }.toSet()
                    val base = if (a.guest.isNotEmpty()) api.guest(a.guest) else api.play(a.id.ifEmpty { res.quizId.toString() }, a.share)
                    base.copy(questions = base.questions.filter { it.id in wrong }, retryOf = null)
                }
                if (p.questions.isEmpty()) throw LocalError(noRetry)
                _ui.value = QuizPlayUi(loading = false, quiz = p.quiz, retryOf = p.retryOf,
                    run = PlayRun.start(p.questions, p.quiz.timePerQuestion, p.quiz.shuffle, clock(), random))
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalError) {
                _ui.value = _ui.value.copy(busy = false, error = QuizError(e.text(), "local", -1))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, error = QuizError.of(e))
            }
        }
    }

    /** «Неге қате?» for one wrong answer of a stored attempt (asked once; the server caches it) */
    fun explain(position: Int, outLang: String) {
        val s = _ui.value
        val aid = s.result?.attemptId ?: return
        if (s.explaining != null || s.explanations.containsKey(position)) return
        _ui.value = s.copy(explaining = position, explainError = null)
        viewModelScope.launch {
            try {
                val text = api.explain(aid, position, outLang)
                _ui.value = _ui.value.copy(explaining = null, explanations = _ui.value.explanations + (position to text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(explaining = null, explainError = position to (QuizError.of(e).message))
            }
        }
    }
}

/* ======================= /quiz/hw/[code] — the student's homework ======================= */

data class HomeworkUi(
    val loading: Boolean = true,
    val loadError: QuizError? = null,
    val homework: Homework? = null,
    val questions: List<PlayQuestion> = emptyList(),
    val run: PlayRun? = null,
    val busy: Boolean = false,
    val error: QuizError? = null,
    val result: HomeworkResult? = null,
    val needsAccount: Boolean = false,
)

class HomeworkViewModel(private val api: QuizApi, private val session: QuizSession, private val clock: () -> Long = ::nowMs,
                        private val random: Random = Random) : ViewModel() {
    private val _ui = MutableStateFlow(HomeworkUi())
    val ui: StateFlow<HomeworkUi> = _ui.asStateFlow()
    val signedIn = session.signedIn
    private var code = ""

    fun start(code: String) {
        if (this.code == code) return
        this.code = code
        load()
    }

    fun load(keepResult: HomeworkResult? = null) {
        if (!session.signedIn.value || session.needsConsent) { _ui.value = HomeworkUi(loading = false, needsAccount = true); return }
        _ui.value = _ui.value.copy(loading = _ui.value.homework == null, loadError = null, needsAccount = false)
        viewModelScope.launch {
            try {
                val r = api.hwOpen(code)
                _ui.value = HomeworkUi(loading = false, homework = r.homework, questions = r.questions, result = keepResult)
                // a link homework lands in the student's own list on the first visit
                if (!r.homework.isOwner && r.homework.groupId == null) runCatching { api.hwJoin(code) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = HomeworkUi(loading = false, loadError = QuizError.of(e))
            }
        }
    }

    fun begin() {
        val s = _ui.value
        val h = s.homework ?: return
        if (QuizLogic.attemptsLeft(h) <= 0 || s.questions.isEmpty()) return
        _ui.value = s.copy(result = null, error = null, run = PlayRun.start(s.questions, h.timePerQuestion, h.shuffle, clock(), random))
    }

    fun setAnswer(v: JsonElement?) { val r = _ui.value.run ?: return; if (!_ui.value.busy) _ui.value = _ui.value.copy(run = r.copy(answer = v)) }
    fun expire() { val r = _ui.value.run ?: return; if (!r.expired) _ui.value = _ui.value.copy(run = r.copy(expired = true)) }

    /** «Келесі» / «Тапсыру» */
    fun next() {
        val s = _ui.value
        val r = s.run ?: return
        if (s.busy || r.current == null) return
        val now = clock()
        val all = r.withCurrent(now)
        if (!r.isLast) { _ui.value = s.copy(run = r.advance(all, now), error = null); return }
        _ui.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val res = api.hwSubmit(code, all)
                _ui.value = _ui.value.copy(busy = false, run = null, result = res)
                load(keepResult = res)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, error = QuizError.of(e))
            }
        }
    }

    /** leave the run without submitting (nothing is sent; the attempt is not used) */
    fun quitRun() { _ui.value = _ui.value.copy(run = null, error = null) }
}

/* ======================= /quiz/homework/[id] — the owner's report ======================= */

data class HomeworkReportUi(val loading: Boolean = true, val error: QuizError? = null, val report: HomeworkReport? = null,
                            val busy: Boolean = false, val actionError: QuizError? = null, val gone: Boolean = false, val needsAccount: Boolean = false)

class HomeworkReportViewModel(private val api: QuizApi, private val session: QuizSession) : ViewModel() {
    private val _ui = MutableStateFlow(HomeworkReportUi())
    val ui: StateFlow<HomeworkReportUi> = _ui.asStateFlow()
    val siteUrl: String get() = api.siteUrl
    private var id = ""

    fun start(id: String) { if (this.id == id) return; this.id = id; load() }

    fun load() {
        if (!session.signedIn.value || session.needsConsent) { _ui.value = HomeworkReportUi(loading = false, needsAccount = true); return }
        _ui.value = HomeworkReportUi(loading = true)
        viewModelScope.launch {
            try { _ui.value = HomeworkReportUi(loading = false, report = api.hwReport(id)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = HomeworkReportUi(loading = false, error = QuizError.of(e)) }
        }
    }

    /** «Тапсырманы алып тастау» (after the screen's confirm dialog) */
    fun remove() {
        val h = _ui.value.report?.homework ?: return
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(busy = true, actionError = null)
        viewModelScope.launch {
            try { api.hwRemove(h.id); _ui.value = _ui.value.copy(busy = false, gone = true) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _ui.value = _ui.value.copy(busy = false, actionError = QuizError.of(e)) }
        }
    }
}

package kz.siva.app.feature.grades

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.net.ApiException
import kz.siva.app.platform.nowMs

/** the Platonus side of a screen */
sealed interface PlState {
    data object Loading : PlState
    data object SignedOut : PlState
    /** the server offers no Platonus: nothing is read and nothing is labelled «Platonus» */
    data object Off : PlState
    data class Failed(val error: ApiException) : PlState
    /** [fromCache]: the server could not be reached, this is the copy saved on this phone */
    data class Ready(val data: PlatonusData, val fromCache: Boolean) : PlState
}

/** another term of the gradebook, picked in the term pickers */
data class TermView(val year: Int, val term: Int, val loading: Boolean = true, val book: PlGradebook? = null, val cached: Boolean = false, val fetchedAt: String = "", val error: String? = null, val expired: Boolean = false)

data class GradesUi(
    val loaded: Boolean = false,
    val subjects: List<GradeSubjectRef> = emptyList(),
    val scores: List<GradeEntry> = emptyList(),
    val grading: Grading = GRADING,
    val formula: Formula? = null,
    val pl: PlState = PlState.Loading,
    val term: TermView? = null,
)

sealed interface AddResult {
    data object Blank : AddResult
    data class Added(val id: String) : AddResult
    /** the name is already a subject: open its sheet instead */
    data class Exists(val id: String) : AddResult
}

class GradesViewModel(
    private val store: GradesStore, private val local: LocalRepository, private val reader: PlatonusReader,
) : ViewModel() {
    private val pl = MutableStateFlow<PlState>(PlState.Loading)
    private val term = MutableStateFlow<TermView?>(null)

    val ui: StateFlow<GradesUi> = combine(
        store.scores, store.formula, store.customSubjects, local.timetable, combine(pl, term) { a, b -> a to b },
    ) { scores, formula, custom, classes, (plState, termView) ->
        GradesUi(
            loaded = true, subjects = gradeSubjects(classes.map { it.name }, custom, scores), scores = scores,
            grading = gradingOf(formula?.exam, formula?.min), formula = formula, pl = plState, term = termView,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GradesUi())

    init { refresh() }

    /** read the Platonus snapshot and let the gradebook fill the sheet (adds, never deletes, never overwrites what was typed) */
    fun refresh() {
        viewModelScope.launch {
            pl.value = PlState.Loading
            when (val r = reader.data()) {
                PlLoad.SignedOut -> pl.value = PlState.SignedOut
                PlLoad.Off -> pl.value = PlState.Off
                is PlLoad.Failed -> pl.value = PlState.Failed(r.error)
                is PlLoad.Ok -> {
                    pl.value = PlState.Ready(r.data, r.fromCache)
                    r.data.data.gradebook?.data?.let { merge(it) }
                }
            }
        }
    }

    private suspend fun merge(book: PlGradebook) {
        if (book.subjects.isEmpty()) return
        val classes = local.timetable.first()
        val known = gradeSubjects(classes.map { it.name }, store.customSubjects.value, store.scores.value).map { KnownSubject(it.id, it.names) }
        val rows = book.subjects.map { GradebookRow(it.name, it.rk1, it.rk2, it.finalControl, it.r1, it.r2) }
        val r = mergeGradebook(store.scores.value, rows, known, ::subjectId, nowMs())
        if (r.changed) store.setScores(r.scores)
    }

    fun addSubject(raw: String): AddResult {
        val n = raw.trim().take(120)
        if (n.isEmpty()) return AddResult.Blank
        val dup = ui.value.subjects.firstOrNull { s -> s.names.any { it.lowercase() == n.lowercase() } }
        if (dup != null) return AddResult.Exists(dup.id)
        val id = "c" + nowMs().toString(36)
        store.setCustomSubjects(store.customSubjects.value + CustomSubject(id, n))
        return AddResult.Added(id)
    }

    fun edit(s: GradeSubjectRef, patch: (GradeEntry) -> GradeEntry) = store.updateEntry(s.id, s.name, nowMs(), patch)

    /** a subject the student added goes with its sheet; a timetable or Platonus subject only loses its sheet */
    fun delete(s: GradeSubjectRef) {
        store.removeEntry(s.id)
        if (s.custom) store.setCustomSubjects(store.customSubjects.value.filterNot { it.id == s.id })
    }

    /** exam share 20–60 %, pass mark 40–60 (whole numbers); false = out of range, nothing saved */
    fun saveFormula(examPct: String, min: String): Boolean {
        val e = examPct.trim().toIntOrNull()
        val m = min.trim().toIntOrNull()
        if (e == null || m == null || e < 20 || e > 60 || m < 40 || m > 60) return false
        store.setFormula(if (e == 40 && m == 50) null else Formula(e / 100.0, m.toDouble()))
        return true
    }

    fun resetFormula() = store.setFormula(null)

    /** another term's gradebook (the current term always shows the daily snapshot) */
    fun pickTerm(year: Int, termNo: Int, current: PlGradebook) {
        if (year == current.year && termNo == current.term) { term.value = null; return }
        term.value = TermView(year, termNo)
        viewModelScope.launch {
            try {
                val r = reader.term(year, termNo)
                term.value = if (r.data.year != year || r.data.term != termNo) TermView(year, termNo, loading = false, error = "other_term")
                else TermView(year, termNo, loading = false, book = r.data, cached = r.cached, fetchedAt = r.fetchedAt, expired = r.expired)
            } catch (e: ApiException) {
                term.value = TermView(year, termNo, loading = false, error = e.message, expired = e.code == "platonus_expired")
            }
        }
    }
}

data class GpaUiState(
    val plan: List<PlanRow> = emptyList(),
    val sim: GpaSim = GpaSim(),
    val ui: GpaUi = GpaUi(),
    val transcript: Transcript? = null,
)

class GpaSimViewModel(
    private val store: GradesStore, private val local: LocalRepository, private val reader: PlatonusReader,
) : ViewModel() {
    private val transcript = MutableStateFlow<Transcript?>(null)

    val state: StateFlow<GpaUiState> = combine(store.plan, store.sim, store.ui, transcript) { plan, sim, ui, t -> GpaUiState(plan, sim, ui, t) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GpaUiState())

    init {
        // the Platonus transcript is the starting point; what the student typed wins over it
        viewModelScope.launch { (reader.data() as? PlLoad.Ok)?.let { transcript.value = transcriptForGpa(it.data.data.transcript?.data) } }
    }

    fun addRow(name: String = "") = store.setPlan(store.plan.value + PlanRow(name, 5, "B"))
    fun setRow(i: Int, f: (PlanRow) -> PlanRow) { val l = store.plan.value.toMutableList(); if (i in l.indices) { l[i] = f(l[i]); store.setPlan(l) } }
    fun removeRow(i: Int) { val l = store.plan.value.toMutableList(); if (i in l.indices) { l.removeAt(i); store.setPlan(l) } }
    fun patchSim(f: (GpaSim) -> GpaSim) = store.setSim(f(store.sim.value))
    fun setTarget(v: Double) = store.setUi(store.ui.value.copy(target = v))
    fun setNextCr(v: Int) = store.setUi(store.ui.value.copy(nextCr = v))

    /** «Бағалардан толтыру»: the final of every subject with one sets its row's expected letter; reports how many changed */
    fun fillFromGrades(onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val g = store.grading
            val classes = local.timetable.first()
            val subjects = gradeSubjects(classes.map { it.name }, store.customSubjects.value, store.scores.value)
            val r = fillGpa(store.plan.value, store.scores.value, { e -> subjects.firstOrNull { it.id == e.subject }?.names ?: listOf(e.name) }, g)
            if (r.changed > 0) store.setPlan(r.plan)
            onDone(r.changed)
        }
    }
}

sealed interface CalcState {
    data object Loading : CalcState
    data object SignedOut : CalcState
    data class Failed(val error: ApiException) : CalcState
    /** the term has no subjects in the gradebook */
    data object Empty : CalcState
    /** the server offers no Platonus (or its config is not known): nothing was read */
    data object Off : CalcState
    data class Ready(val book: PlGradebook, val typed: TermTyped, val showHint: Boolean) : CalcState
}

class SessionCalcViewModel(
    private val store: GradesStore, private val reader: PlatonusReader, private val account: AccountRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<CalcState>(CalcState.Loading)
    val state: StateFlow<CalcState> = _state.asStateFlow()
    private var key = ""

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = CalcState.Loading
            when (val r = reader.data()) {
                PlLoad.SignedOut -> _state.value = CalcState.SignedOut
                PlLoad.Off -> _state.value = CalcState.Off
                is PlLoad.Failed -> _state.value = CalcState.Failed(r.error)
                is PlLoad.Ok -> {
                    val book = r.data.data.gradebook?.data
                    if (book == null || book.subjects.isEmpty()) { _state.value = CalcState.Empty; return@launch }
                    // no key until /api/me has answered: a signed-in student must never read or write the guest copy meanwhile
                    if (account.me.value == null) runCatching { account.refreshMe() }
                    val me = account.me.value ?: run { _state.value = CalcState.Failed(ApiException(0, "offline", "")); return@launch }
                    key = storageKey(me.user?.id, book.year, book.term)
                    _state.value = CalcState.Ready(book, store.typed(key), !store.hintSeen())
                }
            }
        }
    }

    private fun update(f: (TermTyped) -> TermTyped) {
        val s = _state.value as? CalcState.Ready ?: return
        val next = f(s.typed)
        if (key.isNotEmpty()) store.saveTyped(key, next)
        _state.value = s.copy(typed = next)
    }

    fun set(subject: String, slot: String, v: Double?) = update { setTyped(it, subject, slot, v) }
    fun fill(s: PlGradeSubject, avg: Double?) = update { t ->
        val f = fillRemaining(s, avg)
        val n = clearSubject(t, s.name)
        if (f.isNotEmpty()) n + (s.name to f) else n
    }
    fun clear(subject: String) = update { clearSubject(it, subject) }
    fun clearAll() = update { emptyMap() }
    fun closeHint() { store.markHintSeen(); (_state.value as? CalcState.Ready)?.let { _state.value = it.copy(showHint = false) } }
}

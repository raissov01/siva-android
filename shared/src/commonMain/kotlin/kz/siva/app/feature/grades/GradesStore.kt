package kz.siva.app.feature.grades

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** a subject the student added by hand (SubjectMeta custom: true of lib/subjects.ts) */
@Serializable
data class CustomSubject(val id: String, val name: String)

/** the student's own formula (device-only, beside the scores): exam share 0.2–0.6 and the pass mark 40–60 */
@Serializable
data class Formula(val exam: Double, val min: Double)

/** the GPA page's target card (AppState.ui.target / nextCr) */
@Serializable
data class GpaUi(val target: Double = 3.5, val nextCr: Int = 15)

/**
 * Everything this feature keeps on the phone, as JSON in the app's key-value settings (SharedPreferences / NSUserDefaults),
 * exactly as the website keeps it in localStorage («studenthub.v1»): scores, the formula, own subjects, the GPA plan and
 * simulator, the typed what-if marks of the session calculator. Nothing here is sent anywhere. Every value is cleaned on
 * read, so damaged data becomes an empty one.
 */
class GradesStore(private val settings: Settings) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

    private val _scores = MutableStateFlow(readScores())
    val scores: StateFlow<List<GradeEntry>> = _scores.asStateFlow()

    private val _formula = MutableStateFlow(readFormula())
    val formula: StateFlow<Formula?> = _formula.asStateFlow()
    val grading: Grading get() = gradingOf(_formula.value?.exam, _formula.value?.min)

    private val _subjects = MutableStateFlow(readSubjects())
    val customSubjects: StateFlow<List<CustomSubject>> = _subjects.asStateFlow()

    private val _plan = MutableStateFlow(readPlan())
    val plan: StateFlow<List<PlanRow>> = _plan.asStateFlow()

    private val _sim = MutableStateFlow(readSim())
    val sim: StateFlow<GpaSim> = _sim.asStateFlow()

    private val _ui = MutableStateFlow(readUi())
    val ui: StateFlow<GpaUi> = _ui.asStateFlow()

    private fun parse(key: String): JsonElement? = settings.getStringOrNull(key)?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }

    private fun readScores(): List<GradeEntry> = cleanScores(parse(K_SCORES))

    private fun readFormula(): Formula? {
        val o = parse(K_FORMULA) as? JsonObject ?: return null
        val x = runCatching { json.decodeFromJsonElement(Formula.serializer(), o) }.getOrNull() ?: return null
        return if (gradingOf(x.exam, x.min) === GRADING) null else x
    }

    private fun readSubjects(): List<CustomSubject> {
        val raw = parse(K_SUBJECTS) ?: return emptyList()
        val list = runCatching { json.decodeFromJsonElement(ListSerializer(CustomSubject.serializer()), raw) }.getOrNull() ?: return emptyList()
        return list.filter { it.id.isNotEmpty() && it.name.isNotBlank() }.distinctBy { it.id }.map { it.copy(name = it.name.trim().take(120)) }
    }

    private fun readPlan(): List<PlanRow> {
        val raw = parse(K_PLAN) ?: return emptyList()
        val list = runCatching { json.decodeFromJsonElement(ListSerializer(PlanRow.serializer()), raw) }.getOrNull() ?: return emptyList()
        return list.take(60).map { PlanRow(it.n.take(120), it.cr.coerceIn(0, 30), it.g.take(8)) }
    }

    private fun readSim(): GpaSim = cleanGpaSim(parse(K_SIM))

    private fun readUi(): GpaUi {
        val o = parse(K_UI) as? JsonObject ?: return GpaUi()
        val x = runCatching { json.decodeFromJsonElement(GpaUi.serializer(), o) }.getOrNull() ?: return GpaUi()
        return GpaUi(x.target.takeIf { it in 0.0..4.0 && it > 0 } ?: 3.5, x.nextCr.takeIf { it in 1..200 } ?: 15)
    }

    private fun <T> save(key: String, value: T, ser: kotlinx.serialization.KSerializer<T>) = settings.putString(key, json.encodeToString(ser, value))

    fun setScores(v: List<GradeEntry>) {
        _scores.value = v
        save(K_SCORES, v, ListSerializer(GradeEntry.serializer()))
    }

    /** edit one subject's sheet; creates it from [name] when the subject has none yet */
    fun updateEntry(id: String, name: String, now: Long, patch: (GradeEntry) -> GradeEntry) {
        val list = _scores.value.toMutableList()
        val i = list.indexOfFirst { it.subject == id }
        val base = if (i >= 0) list[i] else emptyEntry(id, name, now)
        val next = patch(base).copy(subject = id, name = name, updated = now)
        if (i >= 0) list[i] = next else list.add(next)
        setScores(list)
    }

    fun removeEntry(id: String) = setScores(_scores.value.filterNot { it.subject == id })

    fun setFormula(f: Formula?) {
        _formula.value = f
        if (f == null) settings.remove(K_FORMULA) else save(K_FORMULA, f, Formula.serializer())
    }

    fun setCustomSubjects(v: List<CustomSubject>) {
        _subjects.value = v
        save(K_SUBJECTS, v, ListSerializer(CustomSubject.serializer()))
    }

    fun setPlan(v: List<PlanRow>) {
        _plan.value = v
        save(K_PLAN, v, ListSerializer(PlanRow.serializer()))
    }

    fun setSim(v: GpaSim) {
        _sim.value = v
        save(K_SIM, v, GpaSim.serializer())
    }

    fun setUi(v: GpaUi) {
        _ui.value = v
        save(K_UI, v, GpaUi.serializer())
    }

    /* ---------- the session calculator's typed marks: per account (or guest), year and term ---------- */

    fun typed(key: String): TermTyped = parse(K_TYPED + key)?.let { cleanTyped(it) } ?: emptyMap()

    fun saveTyped(key: String, v: TermTyped) {
        val k = K_TYPED + key
        if (v.isEmpty()) { settings.remove(k); return }
        val obj = JsonObject(v.mapValues { (_, marks) -> JsonObject(marks.mapValues { (_, d) -> kotlinx.serialization.json.JsonPrimitive(d) }) })
        settings.putString(k, obj.toString())
    }

    /* ---------- the last Platonus answer, for offline reading (the website's apiRead copy) ---------- */

    /** the saved copy, only when it was saved for [uid] (0 = no confirmed account: none); another account's copy goes */
    fun plCache(uid: Long): String? {
        val raw = settings.getStringOrNull(K_PL) ?: return null
        if (uid == 0L || settings.getLong(K_PL_UID, 0L) != uid) { dropPlCache(); return null }
        return raw
    }

    /** saves [raw] as [uid]'s copy; with no confirmed account (0) nothing is saved */
    fun putPlCache(uid: Long, raw: String) {
        if (uid == 0L) return
        settings.putString(K_PL, raw)
        settings.putLong(K_PL_UID, uid)
    }

    /** account deletion / «delete all data»: everything of this feature goes, the device-only sheet, plan and marks too.
        A plain sign-out, a 401 or another account drop only the Platonus copy ([dropPlCache]). */
    fun clearAll() {
        for (k in settings.keys.filter { it.startsWith("grades.") }) settings.remove(k)
        _scores.value = emptyList(); _formula.value = null; _subjects.value = emptyList(); _plan.value = emptyList()
        _sim.value = emptyGpaSim(); _ui.value = GpaUi()
    }

    fun hintSeen(): Boolean = settings.getBoolean(K_HINT, false)
    fun markHintSeen() = settings.putBoolean(K_HINT, true)

    /** drop the saved Platonus copy only (the session ended or another account signed in) */
    fun dropPlCache() { settings.remove(K_PL); settings.remove(K_PL_UID) }

    companion object {
        private const val K_SCORES = "grades.scores.v1"
        private const val K_FORMULA = "grades.formula.v1"
        private const val K_SUBJECTS = "grades.subjects.v1"
        private const val K_PLAN = "grades.gpaplan.v1"
        private const val K_SIM = "grades.gpasim.v1"
        private const val K_UI = "grades.gpaui.v1"
        private const val K_TYPED = "grades.typed.v1:"
        private const val K_PL = "grades.platonus.v1"
        private const val K_PL_UID = "grades.platonus.uid.v1"
        private const val K_HINT = "grades.sesscalc.hint.v1"
    }
}

/** a subject of the sheet: the timetable's (id of its name) or one the student added, plus entries whose subject has gone */
data class GradeSubjectRef(val id: String, val name: String, val names: List<String>, val custom: Boolean = false)

/** the subjects with a sheet (useGradeSubjects of components/views/grades.tsx): the timetable's own, the student's own,
    and rows whose subject has gone (kept by their saved name) */
fun gradeSubjects(timetableNames: List<String>, custom: List<CustomSubject>, scores: List<GradeEntry>): List<GradeSubjectRef> {
    val out = ArrayList<GradeSubjectRef>()
    val seen = HashSet<String>()
    for (raw in timetableNames) {
        val n = raw.trim()
        if (n.isEmpty()) continue
        val id = subjectId(n)
        if (seen.add(id)) out.add(GradeSubjectRef(id, n, listOf(n)))
    }
    for (c in custom) if (c.name.isNotBlank() && seen.add(c.id)) out.add(GradeSubjectRef(c.id, c.name.trim(), listOf(c.name.trim()), custom = true))
    for (e in scores) if (seen.add(e.subject)) { val n = e.name.ifEmpty { e.subject }; out.add(GradeSubjectRef(e.subject, n, listOf(n))) }
    return out
}

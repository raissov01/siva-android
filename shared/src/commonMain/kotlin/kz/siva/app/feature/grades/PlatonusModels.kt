package kz.siva.app.feature.grades

import kotlinx.serialization.Serializable

/*
 * The slice of the Platonus read API this feature uses (frontend/src/lib/platonus-view.ts): GET /api/me/platonus/data
 * and GET /api/me/platonus/gradebook?year&term. Reads only; every field is optional because the server mirrors a
 * university page. Marks are Platonus' own text: «85», «н.п.», «н», «».
 */
@Serializable
data class PlGradeGroup(
    val code: String = "", val teacher: String = "", val weeks: Map<String, String> = emptyMap(),
    val tk1: String = "", val tk2: String = "",
)

@Serializable
data class PlGradeSubject(
    val name: String = "", val groups: List<PlGradeGroup> = emptyList(),
    val tk1: String = "", val rk1: String = "", val r1: String = "", val tk2: String = "", val rk2: String = "", val r2: String = "",
    val admission: String = "", val finalControl: String = "", val finalPercent: String = "", val finalLetter: String = "",
    val coursework: String = "", val practice: String = "", val research: String = "",
)

@Serializable
data class TermOption(val value: String = "", val label: String = "", val selected: Boolean = false)

@Serializable
data class PlGradebook(
    val year: Int = 0, val term: Int = 0, val subjects: List<PlGradeSubject> = emptyList(),
    /** the page's pickers (start years; terms 1, 2, -1, -2 = additional periods) */
    val years: List<TermOption> = emptyList(), val terms: List<TermOption> = emptyList(),
)

@Serializable data class PlCalEvent(val kind: String = "", val number: Int? = null, val start: String? = null, val end: String? = null, val name: String = "")
@Serializable data class PlCalendar(val events: List<PlCalEvent> = emptyList())
@Serializable data class PlTranscript(val gpa: Double = 0.0, val creditsEarned: Double = 0.0)

@Serializable data class GradebookSnap(val data: PlGradebook = PlGradebook(), val fetchedAt: String = "")
@Serializable data class CalendarSnap(val data: PlCalendar = PlCalendar(), val fetchedAt: String = "")
@Serializable data class TranscriptSnap(val data: PlTranscript = PlTranscript(), val fetchedAt: String = "")

@Serializable
data class PlParts(
    val gradebook: GradebookSnap? = null, val calendar: CalendarSnap? = null, val transcript: TranscriptSnap? = null,
)

@Serializable
data class PlatonusData(val status: String = "none", val data: PlParts = PlParts(), val manualEvery: Int = 0)

/** the gradebook of another term: read live at most once per 20 s per student, the stored copy otherwise (cached: true) */
@Serializable
data class GradebookTermResp(val data: PlGradebook = PlGradebook(), val fetchedAt: String = "", val cached: Boolean = false, val expired: Boolean = false)

data class TermChoices(val years: List<Int>, val terms: List<Int>)

/** the gradebook's year / term choices from Platonus' own pickers: numbers only, years newest first, terms 1, 2, then
    the additional periods; the current year/term is added when the page did not list it */
fun termChoices(g: PlGradebook): TermChoices {
    fun nums(o: List<TermOption>, ok: (Int) -> Boolean): MutableList<Int> =
        o.mapNotNull { it.value.trim().toDoubleOrNull() }.filter { it == kotlin.math.floor(it) }.map { it.toInt() }.filter(ok).distinct().toMutableList()
    val years = nums(g.years) { it in 2000..2100 }
    if (g.year >= 2000 && g.year !in years) years.add(g.year)
    val terms = nums(g.terms) { it == 1 || it == 2 || it == -1 || it == -2 }
    if (g.term in listOf(1, 2, -1, -2) && g.term !in terms) terms.add(g.term)
    fun order(n: Int) = if (n > 0) n else 10 - n
    return TermChoices(years.sortedDescending(), terms.sortedBy { order(it) })
}

/** the transcript as the simulator's input: Platonus' own GPA and earned credits */
fun transcriptForGpa(t: PlTranscript?): Transcript? {
    if (t == null) return null
    val gpa = t.gpa.takeIf { it.isFinite() && it > 0 }
    val credits = t.creditsEarned.takeIf { it.isFinite() && it > 0 } ?: 0.0
    if (gpa == null && credits == 0.0) return null
    return Transcript(gpa, credits)
}

package kz.siva.app.logic

import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.net.Opportunity
import kz.siva.app.platform.urlEncode

/**
 * «Мен сәйкеспін бе?» (lib/domain.ts qualify): the opportunity's requirements against what the profile says. The app's
 * profile holds the course and the field (specialty) only, so the GPA and English rows are always «not stated»
 * (a question mark, like the web with an empty profile) and the skills row is left out. Pure.
 */
object Qualify {
    /** [ok] the requirement is met; [mid] it cannot be told (not stated) or is close */
    data class Row(val ok: Boolean, val mid: Boolean, val title: String, val you: String)
    data class Result(val rows: List<Row>, val ok: Boolean)

    fun check(o: Opportunity, course: Int, spec: String, lang: Lang, today: LocalDate): Result {
        val r = o.req
        val rows = ArrayList<Row>()
        // a record without a course requirement (admin editor, student suggestions) has no course row
        if (r.course > 0) rows += Row(course >= r.course, course <= 0,
            lang.t("Курс: кемінде ${r.course}", "Курс: не ниже ${r.course}", "Year: at least ${r.course}"),
            if (course > 0) lang.t("Сізде: $course-курс", "У вас: $course курс", "You: year $course") else lang.t("Курс көрсетілмеген", "Курс не указан", "Year not stated"))
        if (r.gpa != null && r.gpa > 0.0) rows += Row(false, true, "GPA ≥ " + two(r.gpa),
            lang.t("GPA көрсетілмеген (міндетті емес)", "GPA не указан (необязательно)", "GPA not stated (optional)"))
        if (!r.en.isNullOrBlank()) rows += Row(false, true,
            lang.t("Ағылшын тілі: ${r.en} және жоғары", "Английский: ${r.en} и выше", "English: ${r.en} or higher"),
            lang.t("Деңгей көрсетілмеген (міндетті емес)", "Уровень не указан (необязательно)", "Level not stated (optional)"))
        if ("all" !in o.spec) {
            val names = o.spec.joinToString(", ") { id -> StaticData.SPECS.firstOrNull { it.first == id }?.second?.let(lang::l) ?: id }
            val mine = StaticData.SPECS.firstOrNull { it.first == spec }?.second?.let(lang::l)
            rows += Row(spec in o.spec, spec.isEmpty(), lang.t("Мамандық: ", "Специальность: ", "Field: ") + names,
                lang.t("Сізде: ", "У вас: ", "You: ") + (mine ?: lang.t("көрсетілмеген", "не указана", "not stated")))
        }
        val left = Sections.daysLeft(o.deadline, today)
        if (left != null) rows += Row(left >= 0, left in 0..14,
            lang.t("Өтінім мерзімі: ", "Приём заявок до: ", "Deadline: ") + AlmatyDate.fDate(LocalDate.parse(o.deadline!!.take(10)), lang, today), Sections.daysLeftText(left, lang))
        return Result(rows, rows.all { it.ok })
    }

    private fun two(d: Double): String { val n = kotlin.math.round(d * 100).toLong(); return "${n / 100}." + (n % 100).toString().padStart(2, '0') }

    /** the report link of a record: the support chat with the text prefilled for t.me, else the form with ?id= (lib/config.ts reportHref) */
    fun reportHref(reportUrl: String, itemId: String, kind: String, pageUrl: String, lang: Lang): String? {
        if (reportUrl.isBlank()) return null
        val text = if (lang == Lang.KK) "Қате не алаяқтық: $kind $itemId\n$pageUrl\n" else "Ошибка или мошенничество: $kind $itemId\n$pageUrl\n"
        val host = reportUrl.substringAfter("://", "").substringBefore('/').substringBefore('?').removePrefix("www.")
        val sep = if (reportUrl.contains('?')) "&" else "?"
        return reportUrl + sep + if (host == "t.me") "text=" + urlEncode(text) else "id=" + urlEncode(itemId)
    }

    /** a host for display: «https://www.example.org/a» -> «example.org» */
    fun hostOf(url: String): String = url.substringAfter("://", url).substringBefore('/').substringBefore('?').removePrefix("www.")
}

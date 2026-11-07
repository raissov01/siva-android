package kz.siva.app.logic

import kz.siva.app.platform.groupThousands
import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.net.Content
import kz.siva.app.net.ContentEvent
import kz.siva.app.net.Discount
import kz.siva.app.net.Job
import kz.siva.app.net.LText
import kz.siva.app.net.Opportunity

/** Port of frontend/src/lib/sections.ts: the big sections and their sub-tabs, and where an item goes. */
enum class SectionId { JOBS, INTERN, EVENTS, COURSES, DEALS }

data class Tab(val id: String, val label: LText)
data class Section(val id: SectionId, val label: LText, val icon: String, val tabs: List<Tab>)

object Sections {
    private fun l(kk: String, ru: String, en: String) = LText(kk, ru, en)

    val ALL: List<Section> = listOf(
        Section(SectionId.JOBS, l("Жұмыс", "Работа", "Jobs"), "briefcase", listOf(
            Tab("parttime", l("Қосымша жұмыс", "Подработка", "Part-time")),
            Tab("youth", l("Жастар практикасы", "Молодёжная практика", "Youth practice")),
            Tab("fulltime", l("Тұрақты жұмыс", "Постоянная работа", "Full-time")),
        )),
        Section(SectionId.INTERN, l("Тағылымдама", "Стажировки", "Internships"), "globe", listOf(
            Tab("company", l("Компаниядағы тағылымдама", "Стажировки в компаниях", "Company internships")),
            Tab("mobility", l("Академиялық ұтқырлық", "Академическая мобильность", "Academic mobility")),
            Tab("wat", l("Work & Travel", "Work & Travel", "Work & Travel")),
            Tab("exchange", l("Алмасу және саяхат", "Обмены и поездки", "Exchanges and trips")),
            Tab("grants", l("Гранттар мен стипендиялар", "Гранты и стипендии", "Grants and scholarships")),
        )),
        Section(SectionId.EVENTS, l("Іс-шаралар", "Мероприятия", "Events"), "ticket", listOf(
            Tab("all", l("Барлығы", "Все", "All")),
            Tab("contests", l("Байқаулар", "Конкурсы", "Contests")),
            Tab("hackathons", l("Хакатондар", "Хакатоны", "Hackathons")),
            Tab("conf", l("Конференциялар мен форумдар", "Конференции и форумы", "Conferences and forums")),
        )),
        Section(SectionId.COURSES, l("Курстар", "Курсы", "Courses"), "book", emptyList()),
        Section(SectionId.DEALS, l("Жеңілдіктер", "Скидки", "Discounts"), "tag", emptyList()),
    )

    fun of(id: SectionId) = ALL.first { it.id == id }

    /** Job.subtype: 'youthpractice' → youth, 'fulltime' → fulltime, anything else (or none) → parttime */
    fun jobTab(j: Job): String = when (j.subtype) { "youthpractice" -> "youth"; "fulltime" -> "fulltime"; else -> "parttime" }

    /** Opportunity type + subtype → section and sub-tab */
    fun oppPlace(o: Opportunity): Pair<SectionId, String> = when {
        o.subtype == "competition" -> SectionId.EVENTS to "contests"
        o.subtype == "workandtravel" -> SectionId.INTERN to "wat"
        o.type == "mobility" -> SectionId.INTERN to "mobility"
        o.type == "intl" -> SectionId.INTERN to "exchange"
        o.type == "grant" -> SectionId.INTERN to "grants"
        else -> SectionId.INTERN to "company"
    }

    private val EVENT_TAB_CATS = mapOf("contests" to listOf("contest"), "hackathons" to listOf("hackathon"), "conf" to listOf("conf", "career"))
    fun eventInTab(cat: String, tab: String) = tab == "all" || (EVENT_TAB_CATS[tab] ?: emptyList()).contains(cat)

    /** «Тұрақты жұмыс» only when such a job exists */
    fun visibleTabs(id: SectionId, c: Content): List<Tab> = of(id).tabs.filter { t ->
        !(id == SectionId.JOBS && t.id == "fulltime" && c.jobs.none { jobTab(it) == "fulltime" })
    }

    /** an item whose deadline has passed never reaches a list */
    fun isOpen(deadline: String?, today: LocalDate): Boolean =
        deadline.isNullOrBlank() || runCatching { !LocalDate.parse(deadline.take(10)).isBefore(today) }.getOrDefault(true)
}

/** the filters of a section list (S06) */
data class Filters(
    val q: String = "",
    val city: String = "",
    val noExp: Boolean = false,
    val funded: Boolean = false,
    val mySpec: Boolean = false,
) {
    val active: Int get() = listOf(city.isNotEmpty(), noExp, funded, mySpec).count { it }
}

/** one row of a section list, whatever its source */
data class ListItem(
    val ref: String,
    val kind: String,
    val title: LText,
    val org: LText,
    val icon: String,
    val deadline: String?,
    val date: String? = null,
    val time: String? = null,
    val badge: String? = null,
    val city: String = "",
    val spec: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val funded: Boolean = false,
)

object Listing {
    fun job(j: Job) = ListItem("job:${j.id}", "job", j.title, j.org, "briefcase", j.deadline, city = j.city, spec = j.spec, tags = j.tags,
        badge = if (j.pay > 0) "${groupThousands(j.pay)} ₸" else null)
    fun opp(o: Opportunity) = ListItem("opp:${o.id}", "opp", o.title, o.org, if (o.type == "grant") "award" else "globe", o.deadline,
        city = o.city, spec = o.spec, funded = o.funded)
    fun event(e: ContentEvent): ListItem {
        val at = AlmatyDate.parseInstant(e.startsAt)
        return ListItem("event:${e.id}", "event", e.title, LText(e.placeText ?: e.university, e.placeText ?: e.university), "ticket", null,
            date = at?.let { AlmatyDate.ymd(it) }, time = at?.let { AlmatyDate.hmOf(it) }, tags = listOf(e.cat))
    }
    fun deal(d: Discount) = ListItem("deal:${d.id}", "deal", d.name, d.what, "tag", d.deadline, badge = d.pct.ifBlank { null }, city = d.city)
    fun course(c: StaticData.Course) = ListItem("course:${c.id}", "course", c.title, LText(c.platform, c.platform), "course", null,
        badge = null, spec = c.spec)

    /** the rows of a section tab, open items only, filtered */
    fun items(c: Content, id: SectionId, tab: String, f: Filters, spec: String, lang: Lang, today: LocalDate): List<ListItem> {
        val raw: List<ListItem> = when (id) {
            SectionId.JOBS -> c.jobs.filter { Sections.jobTab(it) == tab }.map(::job)
            SectionId.INTERN -> c.opportunities.filter { Sections.oppPlace(it) == (SectionId.INTERN to tab) }.map(::opp)
            SectionId.EVENTS -> c.events.filter { Sections.eventInTab(it.cat, tab) }.sortedBy { it.startsAt }.map(::event) +
                c.opportunities.filter { Sections.oppPlace(it).first == SectionId.EVENTS && (tab == "all" || tab == Sections.oppPlace(it).second) }.map(::opp)
            SectionId.COURSES -> StaticData.COURSES.map(::course)
            SectionId.DEALS -> c.discounts.map(::deal)
        }
        val q = f.q.trim().lowercase()
        return raw.filter { Sections.isOpen(it.deadline, today) }
            .filter { it.date == null || !kotlinx.datetime.LocalDate.parse(it.date).isBefore(today) }
            .filter { q.isEmpty() || lang.l(it.title).lowercase().contains(q) || lang.l(it.org).lowercase().contains(q) ||
                it.title.kk.lowercase().contains(q) || it.title.ru.lowercase().contains(q) }
            .filter { f.city.isEmpty() || it.city == f.city || it.city == "remote" }
            .filter { !f.noExp || it.tags.contains("noexp") }
            .filter { !f.funded || it.funded }
            .filter { !f.mySpec || spec.isEmpty() || it.spec.isEmpty() || it.spec.contains(spec) || it.spec.contains("all") }
    }
}

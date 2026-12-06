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

/**
 * The six sections of the web (lib/sections.ts, today's version) with their sub-tabs, the filters of each (components/
 * views/search.tsx) and the rows a tab lists. The membership rules (which item goes to which tab, the counts, the
 * «hide empty» rule) live in [NavSections]; this file adds the labels and the list building on top of them. Pure.
 */
enum class SectionId(val key: String) {
    JOBS("jobs"), INTERN("intern"), GRANTS("grants"), EVENTS("events"), COURSES("courses"), DEALS("deals");

    companion object {
        fun of(key: String?): SectionId? = entries.firstOrNull { it.key.equals(key, true) }
    }
}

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
            Tab("practice", l("Практика", "Практика", "Practice")),
            Tab("research", l("Зерттеу", "Исследования", "Research")),
            Tab("camps", l("Лагерь мен саммиттер", "Лагеря и саммиты", "Camps and summits")),
            Tab("wat", l("Work & Travel", "Work & Travel", "Work & Travel")),
        )),
        Section(SectionId.GRANTS, l("Гранттар мен стипендиялар", "Гранты и стипендии", "Grants and scholarships"), "award", listOf(
            // the site repeats the section title here; the chip row under the section chips names it short (nav.ts short)
            Tab("grants", l("Гранттар", "Гранты", "Grants")),
            Tab("mobility", l("Академиялық ұтқырлық", "Академическая мобильность", "Academic mobility")),
            Tab("exchange", l("Алмасу бағдарламалары", "Программы обмена", "Exchange programmes")),
        )),
        Section(SectionId.EVENTS, l("Іс-шаралар", "Мероприятия", "Events"), "ticket", listOf(
            Tab("all", l("Барлығы", "Все", "All")),
            Tab("contests", l("Байқаулар", "Конкурсы", "Contests")),
            Tab("hackathons", l("Хакатондар", "Хакатоны", "Hackathons")),
            Tab("clubs", l("Клубтар", "Клубы", "Clubs")),
            Tab("conf", l("Конференциялар мен форумдар", "Конференции и форумы", "Conferences and forums")),
        )),
        Section(SectionId.COURSES, l("Курстар", "Курсы", "Courses"), "book", emptyList()),
        Section(SectionId.DEALS, l("Жеңілдіктер", "Скидки", "Discounts"), "tag", listOf(
            // the site repeats the section title here, as it did for grants: the chip names whom the discounts are for
            Tab("deals", l("Студенттерге", "Для студентов", "For students")),
            Tab("free", l("Тегін беремін", "Отдам даром", "Free to take")),
        )),
    )

    fun of(id: SectionId) = ALL.first { it.id == id }

    /** Job.subtype: 'youthpractice' → youth, 'fulltime' → fulltime, anything else (or none) → parttime */
    fun jobTab(j: Job): String = NavSections.jobTab(j.subtype)

    /** Opportunity type + subtype → section and sub-tab (lib/sections.ts oppPlace) */
    fun oppPlace(o: Opportunity): Pair<SectionId, String> {
        val (s, t) = NavSections.oppPlace(o.type, o.subtype)
        return SectionId.of(s)!! to t
    }

    fun eventInTab(cat: String, tab: String) = NavSections.eventInTab(cat, tab)

    /** what the counts are taken from: the feed and the switches */
    fun data(c: Content, features: Map<String, Boolean>) = NavSections.SectionData.of(c, features)

    /** the sub-tabs shown: «Тұрақты жұмыс» only when such a job exists, «Клубтар» behind the clubs switch, «Тегін беремін»
        behind the market switch */
    fun visibleTabs(id: SectionId, d: NavSections.SectionData): List<Tab> = byIds(id, NavSections.visibleTabs(id.key, d))

    /** [visibleTabs] without the empty ones (one stays) */
    fun liveTabs(id: SectionId, d: NavSections.SectionData): List<Tab> = byIds(id, NavSections.liveTabs(id.key, d))

    private fun byIds(id: SectionId, ids: List<String>): List<Tab> = ids.mapNotNull { t -> of(id).tabs.firstOrNull { it.id == t } }

    /** sections in the switcher: those holding something (or an uncounted tab) */
    fun shown(d: NavSections.SectionData): List<Section> = ALL.filter { NavSections.sectionShown(it.id.key, d) }

    /** an item whose deadline has passed never reaches a list */
    fun isOpen(deadline: String?, today: LocalDate): Boolean =
        deadline.isNullOrBlank() || runCatching { !LocalDate.parse(deadline.take(10)).isBefore(today) }.getOrDefault(true)

    /** days until a deadline; null = none (or not a date) */
    fun daysLeft(deadline: String?, today: LocalDate): Long? {
        if (deadline.isNullOrBlank()) return null
        val d = runCatching { LocalDate.parse(deadline.take(10)) }.getOrNull() ?: return null
        return AlmatyDate.daysBetween(today, d)
    }

    /** I18n.daysLeftTxt */
    fun daysLeftText(n: Long, lang: Lang): String = when {
        n < 0 -> lang.t("Мерзімі өтті", "Срок прошёл", "Deadline passed")
        n == 0L -> lang.t("Бүгін соңғы күн", "Сегодня последний день", "Last day today")
        else -> lang.t("$n күн қалды", "Осталось $n ${ruPlural(n, "день", "дня", "дней")}", "$n days left")
    }

    fun ruPlural(n: Long, one: String, few: String, many: String): String {
        val a = n % 10; val b = n % 100
        return if (a == 1L && b != 11L) one else if (a in 2..4 && (b < 12 || b > 14)) few else many
    }
}

/** the filters of a section list (components/views/search.tsx: one set per section, cleared together) */
data class Filters(
    val q: String = "",
    /** jobs: city id; '' = any */
    val city: String = "",
    /** jobs: today, noexp, daily, remote, near, evening */
    val jobFlags: Set<String> = emptySet(),
    val sortPay: Boolean = false,
    /** events: topic ('' = all) */
    val evCat: String = "",
    val courseMine: Boolean = false,
    /** deals: category ('' = all) */
    val dealCat: String = "",
    /** intern / grants: Kazakhstan, master's level, deadline at least [Listing.MIN_DAYS] days away */
    val kz: Boolean = false,
    val ma: Boolean = false,
    val soon: Boolean = false,
) {
    /** how many filters of this section are on (lib/search.ts activeFilters) */
    fun active(id: SectionId, tab: String = ""): Int = when (id) {
        SectionId.JOBS -> jobFlags.size + (if (city.isNotEmpty()) 1 else 0) + (if (sortPay) 1 else 0)
        SectionId.INTERN, SectionId.GRANTS -> listOf(kz, ma, soon).count { it }
        SectionId.EVENTS -> if (evCat.isNotEmpty()) 1 else 0
        SectionId.COURSES -> if (courseMine) 1 else 0
        SectionId.DEALS -> if (tab != "free" && dealCat.isNotEmpty()) 1 else 0
    }

    /** the filters cleared, the query kept (the sheet's «Тазалау») */
    fun cleared() = Filters(q = q)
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
    /** the lines under the title (already in the UI language), and the chips under them */
    val lines: List<String> = emptyList(),
    val chips: List<String> = emptyList(),
)

object Listing {
    /** «Мерзімі ≥ 7 күн»: enough time left to prepare an application (lib/opp-filter.ts) */
    const val MIN_DAYS = 7L
    /** cards shown at first, and added by each «Көбірек көрсету» */
    const val PAGE_SIZE = 20

    private val KZ = Regex("казахстан|қазақстан|kazakhstan|^kz$", RegexOption.IGNORE_CASE)
    private val MASTER = Regex("магистр|master|мастер", RegexOption.IGNORE_CASE)

    /** case-insensitive «every word of the query is somewhere in the parts» (lib/search.ts matches) */
    fun matches(q: String, vararg parts: String?): Boolean {
        val words = q.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = parts.filter { !it.isNullOrEmpty() }.joinToString(" ").lowercase()
        return words.all { hay.contains(it) }
    }

    /** hourly pay of a vacancy (lib/domain.ts hourly) */
    fun hourly(j: Job): Double = when (j.per) {
        "hour" -> j.pay.toDouble()
        "shift" -> if (j.hours > 0) j.pay.toDouble() / j.hours else 0.0
        else -> j.pay.toDouble() / ((if (j.hours > 0) j.hours else 8) * 22)
    }

    /** in Kazakhstan: the feed names the country; a hand-made record has a city of ours */
    fun oppInKz(o: Opportunity): Boolean {
        val f = o.feed
        return if (f != null) KZ.containsMatchIn(f.country) else o.city.isNotBlank() && StaticData.city(o.city) != null
    }

    /** the master's level is named in the title, the text or the audience */
    fun oppMaster(o: Opportunity, text: String): Boolean = MASTER.containsMatchIn(listOf(text, o.feed?.eligibility.orEmpty()).joinToString(" "))

    fun oppPasses(o: Opportunity, f: Filters, text: String, today: LocalDate): Boolean {
        if (f.kz && !oppInKz(o)) return false
        if (f.ma && !oppMaster(o, text)) return false
        if (f.soon && (Sections.daysLeft(o.deadline, today) ?: Long.MAX_VALUE) < MIN_DAYS) return false
        return true
    }

    /** default order: a deadline you can still meet, soonest first; then those ending today or tomorrow; then the ones
        without a deadline (lib/opp-filter.ts oppOrder) */
    fun oppOrder(today: LocalDate): Comparator<Opportunity> {
        fun left(o: Opportunity) = Sections.daysLeft(o.deadline, today)
        fun rank(o: Opportunity) = left(o).let { n -> if (n == null) 2 else if (n < 2) 1 else 0 }
        return Comparator { a, b ->
            val ra = rank(a); val rb = rank(b)
            if (ra != rb) ra - rb else (left(a) ?: 0L).compareTo(left(b) ?: 0L)
        }
    }

    /** the opportunity's type chip (lib/domain.ts typeLabel) */
    fun typeLabel(o: Opportunity): LText {
        when (o.subtype) {
            "hackathon" -> return LText("Хакатон", "Хакатон", "Hackathon")
            "competition" -> return LText("Байқау", "Конкурс", "Competition")
            "scholarship" -> return LText("Стипендия", "Стипендия", "Scholarship")
            "camp" -> return LText("Лагерь", "Лагерь", "Camp")
            "summit" -> return LText("Саммит", "Саммит", "Summit")
            "research" -> return LText("Зерттеу", "Исследования", "Research")
            "practice" -> return LText("Практика", "Практика", "Practice")
            "conference" -> return LText("Конференция", "Конференция", "Conference")
        }
        val cat = o.feed?.category?.takeIf { it != "other" && it != "job" }?.let { StaticData.FEED_CATS[it] }
        return cat ?: StaticData.OPP_TYPES[o.type] ?: LText()
    }

    private fun deadlineLine(deadline: String?, today: LocalDate, lang: Lang): String? {
        val n = Sections.daysLeft(deadline, today) ?: return lang.t("Мерзімі шектелмеген", "Без срока", "No deadline")
        val d = LocalDate.parse(deadline!!.take(10))
        return AlmatyDate.fDate(d, lang, today) + ", " + Sections.daysLeftText(n, lang).replaceFirstChar { it.lowercase() }
    }

    /** «750 000 ₸ айына» / «Келісім бойынша» (lib/domain.ts payText) */
    fun payText(j: Job, lang: Lang): String {
        if (j.pay <= 0) return lang.t("Келісім бойынша", "По договорённости", "Negotiable")
        val m = groupThousands(j.pay) + " ₸"
        return m + " " + when (j.per) {
            "month" -> lang.t("айына", "в месяц", "per month")
            "hour" -> lang.t("сағатына", "в час", "per hour")
            else -> if (j.hours > 0) lang.t("ауысымға · ${j.hours} сағ", "за смену · ${j.hours} ч", "per shift · ${j.hours} h") else lang.t("ауысымға", "за смену", "per shift")
        }
    }

    fun job(j: Job, lang: Lang = Lang.KK, today: LocalDate? = null) = ListItem("job:${j.id}", "job", j.title, j.org, "briefcase", j.deadline, city = j.city, spec = j.spec, tags = j.tags,
        badge = if (j.pay > 0) "${groupThousands(j.pay)} ₸" else null,
        lines = listOf(listOfNotNull(lang.l(j.org).ifBlank { null }, StaticData.city(j.city)?.let(lang::l)).joinToString(", "), payText(j, lang)).filter { it.isNotBlank() },
        chips = (if (j.today) listOf(lang.t("Бүгінгі жұмыс", "Работа на сегодня", "Work for today")) else emptyList()) +
            j.tags.mapNotNull { StaticData.JOB_TAGS[it] }.take(2).map(lang::l))

    fun opp(o: Opportunity, lang: Lang = Lang.KK, today: LocalDate? = null) = ListItem("opp:${o.id}", "opp", o.title, o.org, if (o.type == "grant") "award" else "globe", o.deadline,
        city = o.city, spec = o.spec, funded = o.funded,
        lines = listOfNotNull(lang.l(o.org).ifBlank { null }, today?.let { deadlineLine(o.deadline, it, lang) }),
        chips = listOf(lang.l(typeLabel(o))) + (if (o.funded) listOf(lang.t("Қаржыландырылады", "Финансируется", "Funded")) else emptyList()))

    fun event(e: ContentEvent, lang: Lang = Lang.KK, today: LocalDate? = null): ListItem {
        val at = AlmatyDate.parseInstant(e.startsAt)
        val day = at?.let { AlmatyDate.ymd(it) }
        val whenText = day?.let { AlmatyDate.fDate(LocalDate.parse(it), lang, today ?: AlmatyDate.today()) + ", " + AlmatyDate.hmOf(at) }
        return ListItem("event:${e.id}", "event", e.title, LText(e.placeText ?: e.university, e.placeText ?: e.university), "ticket", null,
            date = day, time = at?.let { AlmatyDate.hmOf(it) }, tags = listOf(e.cat),
            lines = listOfNotNull(whenText, (e.placeText ?: e.university).ifBlank { null }),
            chips = listOfNotNull(StaticData.EVENT_CATS[e.cat]?.let(lang::l)))
    }

    fun deal(d: Discount, lang: Lang = Lang.KK, today: LocalDate? = null) = ListItem("deal:${d.id}", "deal", d.name, d.what, "tag", d.deadline, badge = d.pct.ifBlank { null }, city = d.city,
        lines = listOfNotNull(lang.l(d.what).ifBlank { null }, lang.l(d.cond).ifBlank { null }?.let { lang.t("Шарт: ", "Условие: ", "Terms: ") + it }),
        chips = listOfNotNull(StaticData.DEAL_CATS[d.cat]?.let(lang::l)))

    fun course(c: StaticData.Course, lang: Lang = Lang.KK) = ListItem("course:${c.id}", "course", c.title, LText(c.platform, c.platform), "course", null,
        badge = null, spec = c.spec,
        lines = listOf("${c.platform}, " + lang.t("${c.weeks} апта", "${c.weeks} нед.", "${c.weeks} weeks")),
        chips = listOf(when (c.cert) {
            "free" -> lang.t("Сертификат тегін", "Сертификат бесплатно", "Free certificate")
            "badge" -> lang.t("Тегін бейдж", "Бесплатный бейдж", "Free badge")
            else -> lang.t("Сертификат ақылы", "Сертификат платный", "Paid certificate")
        }))

    /** the rows of a section tab, open items only, filtered like the web's list of that section */
    fun items(c: Content, id: SectionId, tab: String, f: Filters, spec: String, lang: Lang, today: LocalDate): List<ListItem> {
        val q = f.q
        fun oppText(o: Opportunity) = lang.l(o.title) + " " + lang.l(o.desc)
        val raw: List<ListItem> = when (id) {
            SectionId.JOBS -> c.jobs.asSequence().filter { Sections.jobTab(it) == tab }
                .filter { "today" !in f.jobFlags || it.today }
                .filter { j -> listOf("noexp", "daily", "remote", "near", "evening").all { k -> k !in f.jobFlags || k in j.tags } }
                .filter { f.city.isEmpty() || it.city == f.city }
                .filter { matches(q, lang.l(it.title), lang.l(it.org), lang.l(it.desc), StaticData.city(it.city)?.let(lang::l)) }
                .let { s -> if (f.sortPay) s.sortedByDescending { hourly(it) } else s }
                .map { job(it, lang, today) }.toList()
            SectionId.INTERN, SectionId.GRANTS -> c.opportunities.filter { Sections.oppPlace(it) == (id to tab) }
                .filter { matches(q, lang.l(it.title), lang.l(it.org), lang.l(it.desc)) && oppPasses(it, f, oppText(it), today) }
                .sortedWith(oppOrder(today)).map { opp(it, lang, today) }
            SectionId.EVENTS -> if (tab == "clubs") emptyList() else
                c.events.filter { Sections.eventInTab(it.cat, tab) && (f.evCat.isEmpty() || it.cat == f.evCat) }
                    .filter { matches(q, lang.l(it.title), lang.l(it.desc), it.placeText) }
                    .sortedBy { it.startsAt }.map { event(it, lang, today) } +
                c.opportunities.filter { Sections.oppPlace(it).let { p -> p.first == SectionId.EVENTS && (tab == "all" || tab == p.second) } }
                    .filter { matches(q, lang.l(it.title), lang.l(it.org), lang.l(it.desc)) }
                    .sortedWith(oppOrder(today)).map { opp(it, lang, today) }
            SectionId.COURSES -> StaticData.COURSES.filter { (!f.courseMine || spec in it.spec) && matches(q, lang.l(it.title), it.platform) }.map { course(it, lang) }
            SectionId.DEALS -> if (tab == "free") emptyList() else c.discounts
                .filter { (f.dealCat.isEmpty() || it.cat == f.dealCat) &&
                    matches(q, lang.l(it.name), lang.l(it.what), StaticData.DEAL_CATS[it.cat]?.let(lang::l), lang.l(it.cond)) }
                .map { deal(it, lang, today) }
        }
        return raw.filter { Sections.isOpen(it.deadline, today) }
            .filter { it.date == null || !LocalDate.parse(it.date).isBefore(today) }
    }
}

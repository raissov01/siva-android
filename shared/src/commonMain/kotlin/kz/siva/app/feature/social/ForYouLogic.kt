package kz.siva.app.feature.social

import kotlin.math.floor
import kotlin.math.max
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kz.siva.app.net.ContentEvent
import kz.siva.app.net.Job
import kz.siva.app.net.Opportunity

/* «Саған сай / Подобрано для тебя»: one-to-one ports of frontend/src/lib/foryou.ts (the per-profile match score and
   its one-line reason), the part of lib/alerts.ts it needs (matchesSaved) and lib/feed.ts (opportunities, vacancies
   and events in one list, study items first, vacancies capped at a quarter). Pure; tests ForYouTest / FeedTest mirror
   lib/foryou.test.ts and lib/feed.test.ts case by case. */

typealias Pair2 = Pair<String, String>

/* ---------- lib/alerts.ts (the part the ranking reads) ---------- */

/** an item a saved search or the ranking looks at */
sealed interface Matchable {
    val id: String
    data class Jobs(val item: Job) : Matchable { override val id get() = item.id }
    data class Opps(val item: Opportunity) : Matchable { override val id get() = item.id }
}

data class SavedFilters(val category: String? = null, val city: String? = null, val pay: String? = null, val noExp: Boolean = false,
                        val tags: List<String> = emptyList(), val deadlineDays: Int = 0)
data class SavedSearch(val query: String = "", val scope: String = "all", val filters: SavedFilters = SavedFilters())

private fun mTitleOrg(m: Matchable): List<String> = when (m) {
    is Matchable.Jobs -> listOf(m.item.title.kk, m.item.title.ru, m.item.org.kk, m.item.org.ru, m.item.desc.kk, m.item.desc.ru)
    is Matchable.Opps -> listOf(m.item.title.kk, m.item.title.ru, m.item.org.kk, m.item.org.ru, m.item.desc.kk, m.item.desc.ru)
}
private fun mCity(m: Matchable) = when (m) { is Matchable.Jobs -> m.item.city; is Matchable.Opps -> m.item.city }
private fun mDeadline(m: Matchable) = when (m) { is Matchable.Jobs -> m.item.deadline; is Matchable.Opps -> m.item.deadline }
private fun mPosted(m: Matchable) = when (m) { is Matchable.Jobs -> m.item.postedAt; is Matchable.Opps -> m.item.postedAt }
private fun mSpec(m: Matchable) = when (m) { is Matchable.Jobs -> m.item.spec; is Matchable.Opps -> m.item.spec }
private fun mOrgRu(m: Matchable) = when (m) { is Matchable.Jobs -> m.item.org.ru; is Matchable.Opps -> m.item.org.ru }

private fun queryMatches(q: String, parts: List<String>): Boolean {
    val words = q.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val hay = parts.filter { it.isNotEmpty() }.joinToString(" ").lowercase()
    return words.all { hay.contains(it) }
}

private val YMD_FULL = Regex("^\\d{4}-\\d{2}-\\d{2}$")
private val YMD_HEAD = Regex("^\\d{4}-\\d{2}-\\d{2}")
internal fun daysYmd(from: String, to: String): Int = LocalDate.parse(from).daysUntil(LocalDate.parse(to))

private fun daysUntil(deadline: String?, today: String): Int? {
    if (deadline == null || !YMD_FULL.matches(deadline)) return null
    return runCatching { daysYmd(today, deadline) }.getOrNull()
}

/** the server's Matches(): does the item satisfy the saved search on `today` */
fun matchesSaved(s: SavedSearch, m: Matchable, today: String): Boolean {
    val job = m is Matchable.Jobs
    if (s.scope == "jobs" && !job) return false
    if (s.scope == "opps" && job) return false
    val f = s.filters
    if (!f.category.isNullOrEmpty()) {
        when (m) {
            is Matchable.Jobs -> if ((m.item.subtype?.ifEmpty { null } ?: "parttime") != f.category) return false
            is Matchable.Opps -> if (m.item.type != f.category && m.item.subtype != f.category) return false
        }
    }
    if (!f.city.isNullOrEmpty() && mCity(m) != f.city) return false
    if (!f.pay.isNullOrEmpty()) {
        val paid = when (m) { is Matchable.Jobs -> m.item.pay > 0; is Matchable.Opps -> m.item.funded }
        if (paid != (f.pay == "paid")) return false
    }
    if (f.noExp) {
        when (m) {
            is Matchable.Jobs -> if (!m.item.tags.contains("noexp")) return false
            is Matchable.Opps -> if (m.item.req.skills.isNotEmpty()) return false
        }
    }
    if (f.tags.isNotEmpty()) {
        when (m) {
            is Matchable.Jobs -> if (!f.tags.all { m.item.tags.contains(it) }) return false
            is Matchable.Opps -> if (f.tags.size != 1 || f.tags[0] != "remote" || m.item.city != "remote") return false
        }
    }
    if (f.deadlineDays > 0) {
        val left = daysUntil(mDeadline(m), today)
        if (left == null || left < 0 || left > f.deadlineDays) return false
    }
    return queryMatches(s.query, mTitleOrg(m))
}

/* ---------- lib/foryou.ts ---------- */

const val FOR_YOU_MIN_FILL = 50
fun forYouAvailable(fill: Int) = fill >= FOR_YOU_MIN_FILL

enum class Signal { faculty, search, city, skills, course, similar, remote, fresh, deadline }

/** points per signal; the order of ORDER breaks ties */
val WEIGHTS: Map<Signal, Int> = mapOf(Signal.faculty to 30, Signal.search to 20, Signal.city to 15, Signal.skills to 8, Signal.course to 10,
    Signal.similar to 10, Signal.remote to 6, Signal.fresh to 8, Signal.deadline to 6)
private val ORDER = listOf(Signal.faculty, Signal.search, Signal.city, Signal.skills, Signal.course, Signal.similar, Signal.remote, Signal.fresh, Signal.deadline)

val REASONS: Map<Signal, Pair2> = mapOf(
    Signal.faculty to ("Факультетіңізге сай" to "Подходит вашему факультету"),
    Signal.search to ("Сақталған іздеуіңізге сай" to "Подходит под ваш сохранённый поиск"),
    Signal.city to ("Қалаңызда" to "В вашем городе"),
    Signal.skills to ("Дағдыларыңызға сай" to "Подходит вашим навыкам"),
    Signal.course to ("Курсыңызға сай" to "Подходит вашему курсу"),
    Signal.similar to ("Сақтағандарыңызға ұқсас" to "Похоже на сохранённое"),
    Signal.remote to ("Қашықтан, қай қалада болсаңыз да" to "Удалённо, из любого города"),
    Signal.fresh to ("Жаңа жарияланған" to "Опубликовано недавно"),
    Signal.deadline to ("Өтінім мерзімі жақын" to "Скоро срок подачи"),
)
/** English of the reasons (the site has kk/ru only) */
val REASONS_EN: Map<Signal, String> = mapOf(
    Signal.faculty to "Fits your faculty", Signal.search to "Fits your saved search", Signal.city to "In your city",
    Signal.skills to "Fits your skills", Signal.course to "Fits your year", Signal.similar to "Like what you saved",
    Signal.remote to "Remote, from any city", Signal.fresh to "Posted recently", Signal.deadline to "Deadline is close",
)

data class ForYouProfile(val spec: String = "", val course: Int = 0, val skills: List<String> = emptyList(), val city: String = "")
data class ForYouInput(
    val profile: ForYouProfile,
    /** saved opportunities and vacancies: id -> time */
    val saved: Map<String, Long>,
    val savedItems: List<Matchable>,
    val searches: List<SavedSearch>,
    /** YYYY-MM-DD (Almaty) */
    val today: String,
)

data class ForYou(val score: Int, val signals: List<Signal>, val reason: Pair2?)

private fun ymd(s: String?): String? = if (s != null && YMD_HEAD.containsMatchIn(s)) s.take(10) else null
private fun days(from: String, to: String): Int? = runCatching { daysYmd(from, to) }.getOrNull()

/** the score of one item and the signals behind it, strongest first */
fun scoreItem(m: Matchable, x: ForYouInput): ForYou {
    val got = HashMap<Signal, Int>()
    val p = x.profile
    if (p.spec.isNotEmpty() && mSpec(m).contains(p.spec)) got[Signal.faculty] = WEIGHTS.getValue(Signal.faculty)
    if (m is Matchable.Opps && m.item.req.course != 0 && p.course != 0) {
        if (p.course >= m.item.req.course) got[Signal.course] = WEIGHTS.getValue(Signal.course)
    }
    val skills = when (m) { is Matchable.Jobs -> m.item.skills; is Matchable.Opps -> m.item.req.skills }
    val have = skills.count { p.skills.contains(it) }
    if (have > 0) got[Signal.skills] = minOf(3, have) * WEIGHTS.getValue(Signal.skills)
    if (p.city.isNotEmpty() && mCity(m) == p.city) got[Signal.city] = WEIGHTS.getValue(Signal.city)
    else if (mCity(m) == "remote") got[Signal.remote] = WEIGHTS.getValue(Signal.remote)
    fun like(s: Matchable) = s.id != m.id && (
        (s is Matchable.Opps && m is Matchable.Opps && s.item.type == m.item.type) || (mOrgRu(s).isNotEmpty() && mOrgRu(s) == mOrgRu(m)))
    if (x.saved[m.id] == null && x.savedItems.any { like(it) }) got[Signal.similar] = WEIGHTS.getValue(Signal.similar)
    if (x.searches.any { matchesSaved(it, m, x.today) }) got[Signal.search] = WEIGHTS.getValue(Signal.search)
    ymd(mPosted(m))?.let { posted -> days(posted, x.today)?.let { age -> if (age in 0..7) got[Signal.fresh] = WEIGHTS.getValue(Signal.fresh) } }
    ymd(mDeadline(m))?.let { dl -> days(x.today, dl)?.let { left -> if (left in 0..14) got[Signal.deadline] = WEIGHTS.getValue(Signal.deadline) } }
    val signals = ORDER.filter { got[it] != null }.sortedWith { a, b -> (got.getValue(b) - got.getValue(a)).takeIf { it != 0 } ?: (ORDER.indexOf(a) - ORDER.indexOf(b)) }
    val score = signals.sumOf { got.getValue(it) }
    return ForYou(score, signals, if (signals.isNotEmpty()) REASONS.getValue(signals[0]) else null)
}

data class Ranked<T : Matchable>(val m: T, val score: Int, val signals: List<Signal>, val reason: Pair2?)

/** the items, best first: score, then the closer deadline, then id — the same input gives the same order */
fun <T : Matchable> rankForYou(items: List<T>, x: ForYouInput): List<Ranked<T>> {
    val far = "9999-12-31"
    return items.map { val s = scoreItem(it, x); Ranked(it, s.score, s.signals, s.reason) }
        .sortedWith(compareByDescending<Ranked<T>> { it.score }.thenBy { ymd(mDeadline(it.m)) ?: far }.thenBy { it.m.id })
}

/** «Көрілгенді жасыру»: drop items whose page the student has opened */
fun <T> hideSeen(list: List<T>, seen: Map<String, Long>?, on: Boolean, id: (T) -> String): List<T> =
    if (on && seen != null) list.filter { seen[id(it)] == null } else list

/** keep the newest `max` seen marks */
fun pruneSeen(seen: Map<String, Long>, max: Int = 500): Map<String, Long> {
    if (seen.size <= max) return seen
    return seen.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key }).take(max).associate { it.key to it.value }
}

/* ---------- lib/feed.ts ---------- */

enum class FeedGroup { academic, intern, events, jobs }
val FEED_GROUPS = FeedGroup.entries.toList()
/** null = «all» */
val FEED_FILTERS: List<FeedGroup?> = listOf(null) + FEED_GROUPS

val FEED_LABEL_ALL: Pair2 = "Барлығы" to "Все"
val FEED_LABEL: Map<FeedGroup, Pair2> = mapOf(
    FeedGroup.academic to ("Академиялық" to "Учёба"), FeedGroup.intern to ("Тағылымдама" to "Стажировки"),
    FeedGroup.events to ("Іс-шаралар" to "Мероприятия"), FeedGroup.jobs to ("Жұмыс" to "Работа"),
)
val FEED_LABEL_EN: Map<FeedGroup?, String> = mapOf(null to "All", FeedGroup.academic to "Study", FeedGroup.intern to "Internships",
    FeedGroup.events to "Events", FeedGroup.jobs to "Jobs")

enum class FeedKind { scholarship, grant, contest, mobility, internship, practice, research, job, event }
val KIND_LABEL: Map<FeedKind, Pair2> = mapOf(
    FeedKind.scholarship to ("Грант / стипендия" to "Грант / стипендия"),
    FeedKind.grant to ("Грант / байқау" to "Грант / конкурс"),
    FeedKind.contest to ("Байқау" to "Конкурс"),
    FeedKind.mobility to ("Ұтқырлық" to "Мобильность"),
    FeedKind.internship to ("Тағылымдама" to "Стажировка"),
    FeedKind.practice to ("Практика" to "Практика"),
    FeedKind.research to ("Зерттеу" to "Исследования"),
    FeedKind.job to ("Жұмыс" to "Работа"),
    FeedKind.event to ("Іс-шара" to "Мероприятие"),
)
val KIND_LABEL_EN: Map<FeedKind, String> = mapOf(FeedKind.scholarship to "Grant / scholarship", FeedKind.grant to "Grant / contest",
    FeedKind.contest to "Contest", FeedKind.mobility to "Mobility", FeedKind.internship to "Internship", FeedKind.practice to "Practice",
    FeedKind.research to "Research", FeedKind.job to "Job", FeedKind.event to "Event")
val KIND_ICON: Map<FeedKind, String> = mapOf(FeedKind.scholarship to "award", FeedKind.grant to "award", FeedKind.contest to "trophy",
    FeedKind.mobility to "globe", FeedKind.internship to "building", FeedKind.practice to "building", FeedKind.research to "book",
    FeedKind.job to "briefcase", FeedKind.event to "ticket")
private val SUBTYPE_KIND = mapOf("scholarship" to FeedKind.scholarship, "competition" to FeedKind.contest, "hackathon" to FeedKind.contest,
    "exchange" to FeedKind.mobility, "workandtravel" to FeedKind.internship, "camp" to FeedKind.event, "summit" to FeedKind.event,
    "research" to FeedKind.research, "practice" to FeedKind.practice, "conference" to FeedKind.event)
private val CATEGORY_KIND = mapOf("scholarship" to FeedKind.scholarship, "grant" to FeedKind.scholarship, "competition" to FeedKind.contest,
    "olympiad" to FeedKind.contest, "hackathon" to FeedKind.contest, "startup" to FeedKind.contest, "mobility" to FeedKind.mobility,
    "exchange" to FeedKind.mobility, "summer" to FeedKind.mobility, "internship" to FeedKind.internship, "research" to FeedKind.research,
    "job" to FeedKind.job, "camp" to FeedKind.event, "summit" to FeedKind.event, "conference" to FeedKind.event, "volunteer" to FeedKind.event,
    "practice" to FeedKind.practice)
private val TYPE_KIND = mapOf("grant" to FeedKind.grant, "mobility" to FeedKind.mobility, "intl" to FeedKind.mobility, "company" to FeedKind.internship)

const val ACADEMIC_BONUS = 60
const val URGENCY_BONUS = 20
const val URGENT_DAYS = 14
const val JOB_SHARE = 0.25
/** «no deadline» (the web's Infinity) */
const val NO_DEADLINE = Int.MAX_VALUE

data class FeedItem(
    /** unique across kinds: 'opp:o1', 'job:j1', 'event:7' */
    val key: String,
    val kind: String,
    val id: String,
    val go: String,
    val group: FeedGroup,
    /** days to the deadline (an event: to its start); NO_DEADLINE when there is none */
    val left: Int,
    val deadline: String?,
    val score: Int,
    val signals: List<Signal>,
    val reason: Pair2?,
    val opp: Opportunity? = null,
    val job: Job? = null,
    val event: ContentEvent? = null,
)

/** the kind of a feed item: an opportunity by its subtype, else its feed category, else its type */
fun feedKind(kind: String, opp: Opportunity? = null, event: ContentEvent? = null): FeedKind {
    if (kind == "job") return FeedKind.job
    if (kind == "event") return if (event != null && (event.cat == "contest" || event.cat == "hackathon")) FeedKind.contest else FeedKind.event
    val o = opp
    return o?.subtype?.let { SUBTYPE_KIND[it] } ?: o?.feed?.let { CATEGORY_KIND[it.category] } ?: o?.let { TYPE_KIND[it.type] } ?: FeedKind.internship
}
fun feedKind(x: FeedItem): FeedKind = feedKind(x.kind, x.opp, x.event)

/** lib/sections.ts oppPlace (the web's current one; the app's logic/Sections.kt still has an older table) */
internal fun webOppPlaceSection(type: String, subtype: String?): String = when {
    subtype == "competition" -> "events"
    subtype == "hackathon" -> "events"
    subtype == "workandtravel" -> "intern"
    subtype == "camp" || subtype == "summit" -> "intern"
    subtype == "research" -> "intern"
    subtype == "practice" -> "intern"
    subtype == "conference" -> "events"
    type == "mobility" || type == "intl" || type == "grant" -> "grants"
    else -> "intern"
}

private val OPP_ACADEMIC_TYPES = listOf("grant", "mobility", "intl")
private val OPP_ACADEMIC_SUBTYPES = listOf("research", "scholarship", "exchange", "competition")

fun oppGroup(type: String, subtype: String? = null): FeedGroup {
    if (subtype == "hackathon" || subtype == "conference") return FeedGroup.events
    if (subtype == "workandtravel" || subtype == "camp" || subtype == "summit") return FeedGroup.intern
    if (OPP_ACADEMIC_SUBTYPES.contains(subtype ?: "") || OPP_ACADEMIC_TYPES.contains(type)) return FeedGroup.academic
    return if (webOppPlaceSection(type, subtype) == "events") FeedGroup.events else FeedGroup.intern
}

private val HAS_ZONE = Regex("(Z|[+-]\\d{2}:?\\d{2})$", RegexOption.IGNORE_CASE)
/** the device-local calendar day of an ISO timestamp (a time without a zone is already local, as JS reads it) */
internal fun localDay(iso: String?, zone: TimeZone = TimeZone.currentSystemDefault()): String? {
    if (iso.isNullOrEmpty()) return null
    if (iso.length > 10 && HAS_ZONE.containsMatchIn(iso)) {
        runCatching { Instant.parse(iso) }.getOrNull()?.let { return it.toLocalDateTime(zone).date.toString() }
    }
    return ymd(iso)?.takeIf { runCatching { LocalDate.parse(it) }.isSuccess }
}

private val order = Comparator<FeedItem> { a, b ->
    (b.score - a.score).takeIf { it != 0 } ?: (if (a.left == b.left) 0 else if (a.left < b.left) -1 else 1).takeIf { it != 0 } ?: a.key.compareTo(b.key)
}

/** jobs into the ordered rest: a job takes slot i only while jobs stay within JOB_SHARE of the first i + 1 items and the
    previous job is at least 4 places back; jobs left once nothing else remains go last */
private fun withJobQuota(sorted: List<FeedItem>): List<FeedItem> {
    val rest = sorted.filter { it.group != FeedGroup.jobs }
    val jobs = sorted.filter { it.group == FeedGroup.jobs }
    val out = mutableListOf<FeedItem>()
    var r = 0; var j = 0; var last = -4
    while (r < rest.size) {
        val jobOk = j < jobs.size && floor((out.size + 1) * JOB_SHARE).toInt() > j && out.size - last >= 4
        if (jobOk && order.compare(jobs[j], rest[r]) < 0) { last = out.size; out += jobs[j++] } else out += rest[r++]
    }
    return out + jobs.drop(j)
}

data class FeedInput(
    val opportunities: List<Opportunity> = emptyList(),
    val jobs: List<Job> = emptyList(),
    val events: List<ContentEvent> = emptyList(),
    val today: String,
    /** null: the profile is not filled enough, the match is 0 */
    val rank: ForYouInput? = null,
    val seen: Map<String, Long>? = null,
    val hideSeen: Boolean = false,
    val zone: TimeZone = TimeZone.currentSystemDefault(),
)

/** the feed, best first: open opportunities, vacancies and upcoming events with their group and score */
fun feedItems(x: FeedInput): List<FeedItem> {
    val items = mutableListOf<FeedItem>()
    fun base(m: Matchable): ForYou {
        val rank = x.rank ?: return ForYou(0, emptyList(), null)
        val b = scoreItem(m, rank)
        return b.copy(score = b.score - if (b.signals.contains(Signal.deadline)) WEIGHTS.getValue(Signal.deadline) else 0)
    }
    fun urgent(left: Int) = if (left in 0..URGENT_DAYS) URGENCY_BONUS else 0

    for (o in hideSeen(x.opportunities, x.seen, x.hideSeen) { it.id }) {
        val deadline = ymd(o.deadline)
        val left = deadline?.let { days(x.today, it) } ?: NO_DEADLINE
        if (left < 0) continue
        val group = oppGroup(o.type, o.subtype)
        val b = base(Matchable.Opps(o))
        items += FeedItem("opp:" + o.id, "opp", o.id, "opp:" + o.id, group, left, deadline,
            b.score + (if (group == FeedGroup.academic) ACADEMIC_BONUS else 0) + urgent(left), b.signals, b.reason, opp = o)
    }
    for (j in hideSeen(x.jobs, x.seen, x.hideSeen) { it.id }) {
        val deadline = ymd(j.deadline)
        val left = deadline?.let { days(x.today, it) } ?: NO_DEADLINE
        if (left < 0) continue
        val b = base(Matchable.Jobs(j))
        items += FeedItem("job:" + j.id, "job", j.id, "job:" + j.id, FeedGroup.jobs, left, deadline, b.score + urgent(left), b.signals, b.reason, job = j)
    }
    for (e in x.events) {
        val start = localDay(e.startsAt, x.zone)
        val end = localDay(e.endsAt, x.zone) ?: start
        if (start == null || end == null) continue
        val toEnd = days(x.today, end) ?: continue
        if (toEnd < 0) continue
        val left = max(0, days(x.today, start) ?: 0)
        val id = e.id.toString()
        items += FeedItem("event:$id", "event", id, "event:$id", FeedGroup.events, left, start, urgent(left), emptyList(), null, event = e)
    }
    return withJobQuota(items.sortedWith(order))
}

/** a chip's items; null = all (the job quota only matters there) */
fun filterFeed(items: List<FeedItem>, f: FeedGroup?): List<FeedItem> = if (f == null) items else items.filter { it.group == f }

/** how many items each chip would show (key null = all) */
fun feedCounts(items: List<FeedItem>): Map<FeedGroup?, Int> {
    val n = linkedMapOf<FeedGroup?, Int>(null to items.size)
    FEED_GROUPS.forEach { n[it] = 0 }
    for (x in items) n[x.group] = n.getValue(x.group) + 1
    return n
}

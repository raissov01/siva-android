package kz.siva.app.logic

import kz.siva.app.net.Content

/**
 * Port of the web's lib/sections.ts (today's version: six sections incl. «Гранттар мен стипендиялар»): which item
 * goes to which section and sub-tab, the counts, the «hide empty» rule and the moved views. The catalog uses it to hide
 * a section module while it holds nothing; the native list screen ([Sections], [Listing]) builds on it. Pure.
 */
object NavSections {
    data class STab(val id: String)

    /** section id -> its view id and sub-tab ids (lib/sections.ts SECTIONS) */
    val SECTIONS: Map<String, Pair<String, List<String>>> = linkedMapOf(
        "jobs" to ("opps:jobs" to listOf("parttime", "youth", "fulltime")),
        "intern" to ("opps:intern" to listOf("company", "practice", "research", "camps", "wat")),
        "grants" to ("opps:grants" to listOf("grants", "mobility", "exchange")),
        "events" to ("opps:events" to listOf("all", "contests", "hackathons", "clubs", "conf")),
        "courses" to ("opps:courses" to emptyList()),
        "deals" to ("bonus" to listOf("deals", "free")),
    )

    /** the feed a count is taken from, plus the switches (SectionData) */
    data class SectionData(
        val jobSubtypes: List<String?> = emptyList(),
        /** type to subtype */
        val opportunities: List<Pair<String, String?>> = emptyList(),
        val eventCats: List<String> = emptyList(),
        val discounts: Int = 0,
        val clubs: Boolean = false,
        val market: Boolean = false,
        /** the feed has not arrived yet: nothing is hidden, nothing is counted */
        val loading: Boolean = false,
    ) {
        companion object {
            /** like useSectionData(): the feed is «loading» until it arrived (an unavailable feed hides nothing either) */
            fun of(c: Content, features: Map<String, Boolean>) = SectionData(
                jobSubtypes = c.jobs.map { it.subtype },
                opportunities = c.opportunities.map { it.type to it.subtype },
                eventCats = c.events.map { it.cat },
                discounts = c.discounts.size,
                clubs = features["clubs"] == true,
                market = features["market"] == true,
                loading = c.source == "loading" || c.source == "unavailable",
            )
        }
    }

    fun jobTab(subtype: String?): String = when (subtype) { "youthpractice" -> "youth"; "fulltime" -> "fulltime"; else -> "parttime" }

    /** Opportunity type + subtype -> section and sub-tab (lib/sections.ts oppPlace) */
    fun oppPlace(type: String, subtype: String?): Pair<String, String> = when (subtype) {
        "competition" -> "events" to "contests"
        "hackathon" -> "events" to "hackathons"
        "workandtravel" -> "intern" to "wat"
        "camp", "summit" -> "intern" to "camps"
        "research" -> "intern" to "research"
        "practice" -> "intern" to "practice"
        "conference" -> "events" to "conf"
        else -> when (type) {
            "mobility" -> "grants" to "mobility"
            "intl" -> "grants" to "exchange"
            "grant" -> "grants" to "grants"
            else -> "intern" to "company"
        }
    }

    private val EVENT_TAB_CATS = mapOf("contests" to listOf("contest"), "hackathons" to listOf("hackathon"), "conf" to listOf("conf", "career"))
    fun eventInTab(cat: String, tab: String) = tab == "all" || (EVENT_TAB_CATS[tab] ?: emptyList()).contains(cat)

    fun visibleTabs(id: String, d: SectionData): List<String> = (SECTIONS[id]?.second ?: emptyList()).filter { t ->
        when {
            id == "jobs" && t == "fulltime" -> d.jobSubtypes.any { jobTab(it) == "fulltime" }
            id == "events" && t == "clubs" -> d.clubs
            id == "deals" && t == "free" -> d.market
            else -> true
        }
    }

    /** how many items a sub-tab holds; null = not countable (clubs, the market, courses) */
    fun tabCount(id: String, tab: String, d: SectionData): Int? = when (id) {
        "jobs" -> d.jobSubtypes.count { jobTab(it) == tab }
        "intern", "grants" -> d.opportunities.count { (t, s) -> oppPlace(t, s) == (id to tab) }
        "events" -> if (tab == "clubs") null else d.eventCats.count { eventInTab(it, tab) } +
            d.opportunities.count { (t, s) -> val p = oppPlace(t, s); p.first == "events" && (tab == "all" || p.second == tab) }
        "deals" -> if (tab == "deals") d.discounts else null
        else -> null
    }

    fun sectionCount(id: String, d: SectionData): Int? = when (id) {
        "jobs" -> d.jobSubtypes.size
        "intern", "grants" -> d.opportunities.count { (t, s) -> oppPlace(t, s).first == id }
        "events" -> tabCount("events", "all", d)
        "deals" -> d.discounts
        else -> null
    }

    /** in the menu when it holds something, or has a tab that is not counted (clubs, the market) */
    fun sectionShown(id: String, d: SectionData): Boolean {
        if (d.loading) return true
        val n = sectionCount(id, d)
        if (n == null || n > 0) return true
        return visibleTabs(id, d).any { tabCount(id, it, d) == null }
    }

    /** the view id of a section and sub-tab; the first tab gets no query */
    fun sectionView(id: String, tab: String? = null): String {
        val (view, tabs) = SECTIONS.getValue(id)
        return if (tab != null && tabs.isNotEmpty() && tab != tabs[0]) "$view?t=${WebRoutes.enc(tab)}" else view
    }

    /** the tabs that used to be sub-tabs of «Тағылымдама» and now live in «Гранттар мен стипендиялар» (lib/sections.ts MOVED_TABS) */
    val MOVED_TABS = listOf("grants", "mobility", "exchange")

    fun isSectionId(k: String?): Boolean = k != null && SECTIONS.containsKey(k)

    /** the section a view id shows ('opps:intern' -> 'intern', 'bonus' -> 'deals'); a '?t=' suffix is ignored */
    fun sectionOfView(name: String, prm: String): String? {
        if (name == "bonus") return "deals"
        if (name != "opps") return null
        val p = prm.substringBefore('?')
        return if (isSectionId(p) && p != "deals") p else "jobs"
    }

    /** the tab the URL asks for when it is shown, else the first one */
    fun pickTab(tabs: List<String>, t: String?): String = tabs.firstOrNull { it == t } ?: tabs.firstOrNull() ?: ""

    /** the sub-tabs offered: [visibleTabs] without the empty ones (at least one stays, so a direct link still lands somewhere) */
    fun liveTabs(id: String, d: SectionData): List<String> {
        val tabs = visibleTabs(id, d)
        if (d.loading) return tabs
        val live = tabs.filter { tabCount(id, it, d) != 0 }
        return live.ifEmpty { tabs.take(1) }
    }

    /** 'opps:intern?t=mobility' -> 'opps:grants?t=mobility' (those tabs moved to /grants) */
    fun resolveMovedView(v: String): String {
        val m = Regex("^opps:intern\\?t=([^&#]*)").find(v) ?: return v
        val t = m.groupValues[1]
        return if (t in MOVED_TABS) sectionView("grants", t) else v
    }

    /** old /search?k=<category> -> the section view that holds it */
    fun viewOfSearchCat(k: String?): String? = when (k) {
        "jobs" -> sectionView("jobs")
        "intern" -> sectionView("intern")
        "mobility" -> sectionView("grants", "mobility")
        "grant" -> sectionView("grants")
        "events" -> sectionView("events")
        "courses" -> sectionView("courses")
        "deals" -> sectionView("deals")
        "market" -> sectionView("deals", "free")
        else -> null
    }
}

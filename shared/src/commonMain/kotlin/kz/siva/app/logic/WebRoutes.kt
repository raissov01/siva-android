package kz.siva.app.logic

/** Port of the web's lib/routes.ts: view id ('opps:intern', 'map:near', 'cafe:12') <-> URL path. Pure. */
object WebRoutes {
    fun parseView(v: String): Pair<String, String> {
        val i = v.indexOf(':')
        return if (i < 0) v to "" else v.substring(0, i) to v.substring(i + 1)
    }

    /** encodeURIComponent */
    fun enc(s: String): String {
        val sb = StringBuilder()
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.!~*'()") sb.append(ch)
            else { sb.append('%'); sb.append(HEX[c shr 4]); sb.append(HEX[c and 15]) }
        }
        return sb.toString()
    }
    private const val HEX = "0123456789ABCDEF"

    private fun dec(s: String): String = runCatching {
        val out = ArrayList<Byte>()
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                out.add(s.substring(i + 1, i + 3).toInt(16).toByte()); i += 3
            } else { out.addAll(s[i].toString().encodeToByteArray().toList()); i++ }
        }
        out.toByteArray().decodeToString()
    }.getOrDefault(s)

    val PLAIN = listOf(
        "quiz", "search", "notif", "profile", "services", "materials", "saved", "mine", "ai", "chat", "resume", "interview",
        "exam", "cards", "study", "match", "edit", "gpa", "docs", "admission", "pay", "portfolio", "settings", "map", "bonus",
        "roadmap", "useful", "privacy", "admin", "market", "mentors", "ambassador", "checkin", "organize",
        "employer", "university", "announcements", "suggest", "suggestions", "calendar", "points",
        "subjects", "notes", "review", "timetable", "cafe", "print", "surveys", "feedback", "wellbeing",
        "voice", "lostfound", "qa", "campus", "roommates", "clubs", "club", "grades", "applications", "group",
        "booth", "v", "certificates", "alerts", "tools", "opportunities", "learn", "campus-life", "foryou", "journey", "masters", "grad-internships", "all", "sim", "focus", "feed",
    )
    val WITH_ID = listOf("quiz", "sim", "journey", "prep", "docguide", "job", "opp", "event", "plan", "deck", "read", "doc", "match", "market", "mentors", "ambassador", "admin", "certificate", "organize", "employer", "cafe", "print")
    val MULTI_SEGMENT = listOf("employer", "admin", "quiz", "sim")
    /** the four tabs: no back button */
    val ROOTS = listOf("home", "learn", "ai", "all")
    val QUERY_ID = listOf("subjects", "notes", "review", "surveys", "lostfound", "qa", "campus", "roommates", "club", "grades", "group", "alerts", "focus", "feed")

    private val FIXED = linkedMapOf(
        "home" to "/", "opps" to "/jobs", "opps:jobs" to "/jobs", "opps:intern" to "/internships", "opps:grants" to "/grants",
        "opps:events" to "/events", "opps:courses" to "/courses", "bonus" to "/discounts", "notif" to "/notifications",
        "map" to "/map", "map:campus" to "/map", "map:near" to "/map/near",
    )
    private val SEGMENT = mapOf("opp" to "opportunity")
    private val FIXED_BACK = FIXED.filterKeys { it != "opps" && it != "map:campus" }.entries.associate { (v, p) -> p to v }
    private val SEGMENT_BACK = SEGMENT.entries.associate { (v, s) -> s to v }

    fun pathOf(view: String): String {
        val v = NavSections.resolveMovedView(view)
        FIXED[v]?.let { return it }
        val q = v.indexOf('?')
        if (q > 0 && Regex("^(opps|bonus)(:|\\?)").containsMatchIn(v)) return pathOf(v.substring(0, q)) + v.substring(q)
        val (n, prm) = parseView(v)
        if (n == "search") return NavSections.viewOfSearchCat(prm)?.let { pathOf(it) } ?: "/search"
        if (n == "opps") return FIXED.getValue("opps:jobs")
        if (n == "cafe" && Regex("^\\d+$").matches(prm)) return "/cafe?id=$prm"
        if (n == "cafe" && Regex("^o\\d+$").matches(prm)) return "/cafe/orders?id=" + prm.substring(1)
        if (n == "print" && Regex("^\\d+$").matches(prm)) return "/print?id=$prm"
        if (n == "print" && Regex("^j\\d+$").matches(prm)) return "/print/jobs?id=" + prm.substring(1)
        if (n in QUERY_ID && prm.isNotEmpty()) return "/$n?id=" + enc(prm)
        if (n in MULTI_SEGMENT && prm.isNotEmpty()) {
            val i = prm.indexOf('?')
            val sub = if (i < 0) prm else prm.substring(0, i)
            val query = if (i < 0) "" else prm.substring(i)
            return "/$n/" + sub.split('/').joinToString("/") { enc(it) } + query
        }
        return "/" + (SEGMENT[n] ?: n) + (if (prm.isNotEmpty()) "/" + enc(prm) else "")
    }

    /** URL path -> view id, or null when the path is not a screen */
    fun viewOfPath(pathname: String): String? {
        val clean = pathname.trimEnd('/').ifEmpty { "/" }
        FIXED_BACK[clean]?.let { return it }
        val parts = clean.split('/').filter { it.isNotEmpty() }.map { dec(it) }
        if (parts.isEmpty()) return "home"
        val name = SEGMENT_BACK[parts[0]] ?: parts[0]
        if (parts.size == 1) {
            if (name == "notif" || name == "bonus") return null
            return if (name in PLAIN) name else null
        }
        if (parts.size == 2 && name in WITH_ID && parts[0] != "opp") return "$name:${parts[1]}"
        if (parts.size > 2 && name in MULTI_SEGMENT) return "$name:${parts.drop(1).joinToString("/")}"
        return null
    }
}

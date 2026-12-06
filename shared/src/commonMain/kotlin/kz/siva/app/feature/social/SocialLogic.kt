package kz.siva.app.feature.social

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.platform.urlEncode

/* One-to-one port of the pure logic of frontend/src/lib/social.ts (tests: SocialLogicTest mirrors lib/social.test.ts):
   the feed query, the comment tree, the optimistic reaction reducer and request queue, the reaction model of each A/B
   variant, links, relative time, the deadline badge, the composer's checks, polls, the trust lock, the impression
   tracker. No Compose, no network. */

object SocialRules {
    const val bodyMin = 10; const val body = 4000; const val title = 200; const val link = 500; const val images = 4
    const val imageBytes = 5 * 1024 * 1024; const val comment = 2000; const val note = 500; const val depth = 3; const val deadlineDays = 30
    const val pollMin = 2; const val pollMax = 4; const val pollOption = 80
}

val POLL_DAYS = listOf(1, 3, 7)
const val POLL_DEFAULT_DAYS = 3

/** the nine report categories (Deviation 30) with the report sheet's label [kk, ru] */
val REPORT_REASONS = listOf("spam", "abuse", "bullying", "personal_data", "self_harm", "scam", "cheating", "wrong", "other")
val REASON_TEXT: Map<String, Pair<String, String>> = mapOf(
    "spam" to ("Спам не жарнама" to "Спам или реклама"),
    "abuse" to ("Қорлау, дөрекілік" to "Оскорбления, грубость"),
    "bullying" to ("Буллинг: біреуді әдейі қудалау" to "Травля: целенаправленные нападки на человека"),
    "personal_data" to ("Жеке дерек: телефон, ЖСН, мекенжай" to "Личные данные: телефон, ИИН, адрес"),
    "self_harm" to ("Өзіне зиян келтіру не дағдарыс белгісі" to "Признаки самоповреждения или кризиса"),
    "scam" to ("Алаяқтық не жалған мүмкіндік" to "Мошенничество или фейковая возможность"),
    "cheating" to ("Емтихан жауабы, академиялық алаяқтық" to "Ответы на экзамен, академическое мошенничество"),
    "wrong" to ("Қате не ескі ақпарат" to "Неверная или устаревшая информация"),
    "other" to ("Басқа себеп" to "Другая причина"),
)
fun isUrgentReason(r: String) = r == "bullying" || r == "personal_data" || r == "self_harm"
val KZ_HELPLINES = listOf("150", "111", "112")

/* ---------- feed query ---------- */

data class FeedQuery(val topic: String = "all", val sort: String = "hot", val period: String = "week", val cursor: String? = null, val limit: Int? = null)

/** /api/social/feed?… — the period only rides with «top»; «foryou» takes neither sort nor period */
fun feedPath(q: FeedQuery): String {
    val p = mutableListOf<Pair<String, String>>()
    p += "topic" to q.topic.ifEmpty { "all" }
    if (q.topic != "foryou") {
        p += "sort" to q.sort
        if (q.sort == "top") p += "period" to q.period
    }
    if (!q.cursor.isNullOrEmpty()) p += "cursor" to q.cursor
    p += "limit" to (q.limit ?: 20).toString()
    return "/api/social/feed?" + p.joinToString("&") { (k, v) -> k + "=" + urlEncode(v) }
}

/** whether two posts surely have the same author: a channel by name and handle; a student only by the post itself */
fun sameAuthor(a: SocialPost, b: SocialPost): Boolean {
    if (a.id == b.id) return true
    return a.author.type == "channel" && b.author.type == "channel" && a.author.name == b.author.name && a.author.handle == b.author.handle
}

fun withoutAuthor(list: List<SocialPost>, of: SocialPost): List<SocialPost> = list.filter { !sameAuthor(it, of) }

data class AlsoInLink(val name: String, val href: String?)
/** the other channels of a merged post with a usable link each, one per name */
fun alsoInLinks(p: SocialPost): List<AlsoInLink> {
    val seen = HashSet<String>()
    val out = mutableListOf<AlsoInLink>()
    for (a in p.alsoIn) {
        val name = a.name.ifEmpty { a.handle ?: "" }.trim()
        if (name.isEmpty() || !seen.add(name)) continue
        out += AlsoInLink(name, safeHref(a.url))
    }
    return out
}

/** posts of the next page that are not on the list yet */
fun mergePage(list: List<SocialPost>, page: List<SocialPost>): List<SocialPost> {
    val seen = list.mapTo(HashSet()) { it.id }
    return list + page.filter { it.id !in seen }
}

/* ---------- «Сен үшін»: the reason line ---------- */

private val WHY_EN = mapOf(
    "follow_topic" to "you follow this topic",
    "affinity_topic" to "you often engage with posts on this topic",
    "affinity_author" to "you often engage with posts from this author",
    "opp_faculty" to "an opportunity for your faculty",
    "opp_deadline" to "the application deadline is close",
    "cohort_fac" to "actively read in your faculty",
    "cohort_course" to "popular among students of your year",
    "uni_trend" to "popular among students of your university",
    "popular" to "widely read",
    "explore_new" to "a new post — be one of the first to see it",
    "explore_topic" to "a topic new to you. Not for you? Mark it «Not interested»",
)

/** the sentence of a reason in the UI language ('' when there is none) */
fun whyText(why: PostWhy?, lang: String): String {
    if (why == null) return ""
    if (lang == "kk") return why.textKk
    if (lang == "en") return WHY_EN[why.code] ?: why.textRu
    return why.textRu
}

/* ---------- impressions ---------- */

data class ImpressionItem(val postId: String, val dwellMs: Long, val opened: Boolean)

/** port of ImpressionTracker: a post counts once it was on screen for `minMs` in all (or was opened); every batch
    carries the time it stayed visible since the previous batch, at most `maxMs` per post. */
class ImpressionTracker(private val now: () -> Long, private val minMs: Long = 1000, private val maxMs: Long = 60_000, private val batch: Int = 50) {
    private class Seen(var since: Long? = null, var visible: Boolean = false, var unsent: Long = 0, var total: Long = 0, var sent: Long = 0,
                       var reported: Boolean = false, var opened: Boolean = false, var openedSent: Boolean = false)
    private val posts = LinkedHashMap<String, Seen>()
    private var paused = false

    private fun get(id: String): Seen = posts.getOrPut(id) { Seen() }
    private fun settle(s: Seen, t: Long) {
        val since = s.since ?: return
        val d = max(0L, t - since)
        s.unsent += d; s.total += d
        s.since = t
    }
    fun show(id: String) { val s = get(id); s.visible = true; if (s.since == null && !paused) s.since = now() }
    fun hide(id: String) { val s = posts[id] ?: return; settle(s, now()); s.visible = false; s.since = null }
    fun open(id: String) { get(id).opened = true }
    fun pause() {
        if (paused) return
        val t = now()
        for (s in posts.values) { settle(s, t); s.since = null }
        paused = true
    }
    fun resume() {
        if (!paused) return
        paused = false
        val t = now()
        for (s in posts.values) if (s.visible) s.since = t
    }
    fun flush(): List<ImpressionItem> {
        val t = now()
        val out = mutableListOf<ImpressionItem>()
        for ((id, s) in posts) {
            if (out.size >= batch) break
            settle(s, t)
            val open = s.opened && !s.openedSent
            if (s.total < minMs && !s.opened) continue
            val dwell = min(s.unsent, max(0L, maxMs - s.sent))
            if (s.reported && dwell <= 0 && !open) { s.unsent = 0; continue }
            out += ImpressionItem(id, dwell, s.opened)
            s.reported = true; s.sent += dwell; s.unsent = 0
            if (s.opened) s.openedSent = true
        }
        return out
    }
}

/* ---------- reactions ---------- */

/** what the reaction control of a variant shows */
sealed interface ReactionView {
    data class Votes(val score: Int, val vote: Int) : ReactionView
    data class Likes(val likes: Int, val liked: Boolean) : ReactionView
}

fun reactionView(variant: String, up: Int, down: Int, likes: Int, vote: Int, liked: Boolean): ReactionView =
    if (variant == Variants.VOTES) ReactionView.Votes(up - down, vote) else ReactionView.Likes(likes, liked)

/** ▲ on an up-vote (or ▼ on a down-vote) takes the vote back; otherwise it becomes that vote */
fun nextVote(current: Int, pressed: Int): Int = if (current == pressed) 0 else pressed

sealed interface ReactAction {
    val type: String
    data class Vote(val value: Int) : ReactAction { override val type get() = "vote" }
    data class Like(val liked: Boolean) : ReactAction { override val type get() = "like" }
    data class Save(val saved: Boolean) : ReactAction { override val type get() = "save" }
}

/** the reactable part of a post or a comment; saved = null for a comment (it has none) */
data class Reactable(val up: Int, val down: Int, val likes: Int, val vote: Int, val liked: Boolean, val saved: Boolean?)

/** the optimistic answer to a reaction; null = no change (the web returns the same object) */
fun reactReduce(s: Reactable, a: ReactAction): Reactable? {
    var up = s.up; var down = s.down; var likes = s.likes; var vote = s.vote; var liked = s.liked; var saved = s.saved
    when (a) {
        is ReactAction.Vote -> {
            if (vote == a.value) return null
            if (vote == 1) up = max(0, up - 1)
            if (vote == -1) down = max(0, down - 1)
            if (a.value == 1) up += 1
            if (a.value == -1) down += 1
            vote = a.value
        }
        is ReactAction.Like -> {
            if (liked == a.liked) return null
            likes = max(0, likes + if (a.liked) 1 else -1)
            liked = a.liked
        }
        is ReactAction.Save -> {
            if (saved == null || saved == a.saved) return null
            saved = a.saved
        }
    }
    return Reactable(up, down, likes, vote, liked, saved)
}

fun SocialPost.reactable() = Reactable(counts.up, counts.down, counts.likes, my.vote, my.liked, my.saved)
fun SocialComment.reactable() = Reactable(counts.up, counts.down, counts.likes, my.vote, my.liked, null)

fun reactReducer(p: SocialPost, a: ReactAction): SocialPost {
    val r = reactReduce(p.reactable(), a) ?: return p
    return p.copy(counts = p.counts.copy(up = r.up, down = r.down, likes = r.likes), my = p.my.copy(vote = r.vote, liked = r.liked, saved = r.saved ?: p.my.saved))
}

fun reactReducer(c: SocialComment, a: ReactAction): SocialComment {
    val r = reactReduce(c.reactable(), a) ?: return c
    return c.copy(counts = c.counts.copy(up = r.up, down = r.down, likes = r.likes), my = c.my.copy(vote = r.vote, liked = r.liked))
}

/** the server's counts and «my» over an item (the reply of /vote, /like, /save) */
fun withReaction(p: SocialPost, r: ReactAnswer): SocialPost = p.copy(counts = r.counts ?: p.counts, my = r.my ?: p.my)
fun withReaction(c: SocialComment, r: ReactAnswer): SocialComment = c.copy(
    counts = r.counts?.let { CommentCounts(it.up, it.down, it.likes) } ?: c.counts,
    my = r.my?.let { CommentMy(it.vote, it.liked, it.isAuthor) } ?: c.my,
)

/** Port of createReactQueue: the requests of one reaction target are serialized per kind; while one is in flight only
    the latest intent is remembered and sent after it, so the server ends in the state of the last tap. `snap` is
    what the caller puts back on a failure (taken when the kind went from idle to busy). `last` tells whether the answer
    belongs to the newest tap. */
class ReactQueue<A : ReactAction, R, S>(
    private val scope: CoroutineScope,
    private val send: suspend (A) -> R,
    private val done: (A, R, Boolean) -> Unit,
    private val fail: (A, Throwable, S) -> Unit,
) {
    private class St<A, S>(var busy: Boolean = false, var next: A? = null, var snap: S? = null)
    private val st = HashMap<String, St<A, S>>()

    @Suppress("UNCHECKED_CAST")
    operator fun invoke(a: A, snap: S) {
        val s = st.getOrPut(a.type) { St() }
        if (s.busy) { s.next = a; return }
        s.busy = true
        s.snap = snap
        scope.launch {
            var cur: A? = a
            while (cur != null) {
                val r: R = try { send(cur) } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e } catch (e: Throwable) {
                    s.next = null; s.busy = false; fail(cur, e, s.snap as S); return@launch
                }
                val n = s.next
                s.next = null
                done(cur, r, n == null)
                cur = n
            }
            s.busy = false
        }
    }
}

/* ---------- comment tree ---------- */

data class CommentNode(val c: SocialComment, val depth: Int, val children: MutableList<CommentNode> = mutableListOf())

/** The thread from the flat list (server order kept among siblings). Depth counted on the client and capped at 3; a
    reply whose parent is missing (or a loop) becomes a top-level comment, so nothing the server sent is lost. */
fun buildTree(list: List<SocialComment>, maxDepth: Int = SocialRules.depth): List<CommentNode> {
    val byId = list.associateBy { it.id }
    val nodes = HashMap<String, CommentNode>()
    val roots = mutableListOf<CommentNode>()
    fun chain(c: SocialComment): List<SocialComment> {
        val out = ArrayDeque<SocialComment>()
        val seen = hashSetOf(c.id)
        var p = c.parentId?.let { byId[it] }
        while (p != null && p.id !in seen) { out.addFirst(p); seen += p.id; p = p.parentId?.let { byId[it] } }
        if (p != null) return emptyList()
        return out.toList()
    }
    val chains = list.associate { it.id to chain(it) }
    for (c in list) nodes[c.id] = CommentNode(c, min(chains.getValue(c.id).size, maxDepth))
    for (c in list) {
        val node = nodes.getValue(c.id)
        val anc = chains.getValue(c.id)
        if (anc.isEmpty()) { roots += node; continue }
        val parent = anc[min(anc.size, maxDepth) - 1]
        nodes.getValue(parent.id).children += node
    }
    return roots
}

/** every reply under a node (for «N жауап») */
fun countReplies(n: CommentNode): Int = n.children.sumOf { 1 + countReplies(it) }

/** a placeholder: deleted by its author or removed (except the author's own view of a moderator's removal) */
fun isDeletedComment(c: SocialComment) = c.body == "[deleted]" || (c.status == "removed" && c.moderation == null)

/* ---------- text ---------- */

sealed interface Segment {
    val v: String
    data class Text(override val v: String) : Segment
    data class Link(override val v: String, val href: String) : Segment
}

// JS \b (ASCII word chars) and JS \s (Unicode spaces) spelled out, so the JVM and Kotlin/Native read it as the web does
private const val JS_SPACE = "\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
private val LINK_RE = Regex("(?<![A-Za-z0-9_])(?:https?://|www\\.|t\\.me/)[^$JS_SPACE<>\"]+", RegexOption.IGNORE_CASE)
private val BARE_PREFIX = Regex("^(https?://|www\\.|t\\.me/)$", RegexOption.IGNORE_CASE)
private val HTTP_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
private const val TRAIL = ".,!?;:'\"»)]"

/** plain text with its links cut out; trailing punctuation stays text, except a closing bracket opened inside the URL */
fun splitLinks(text: String): List<Segment> {
    val out = mutableListOf<Segment>()
    var last = 0
    for (m in LINK_RE.findAll(text)) {
        var raw = m.value
        val start = m.range.first
        while (raw.isNotEmpty() && TRAIL.contains(raw.last())) {
            val ch = raw.last()
            if (ch == ')' && raw.count { it == '(' } >= raw.count { it == ')' }) break
            if (ch == ']' && raw.count { it == '[' } >= raw.count { it == ']' }) break
            raw = raw.dropLast(1)
        }
        if (raw.isEmpty() || BARE_PREFIX.matches(raw)) continue
        val href = safeHref(if (HTTP_RE.containsMatchIn(raw)) raw else "https://$raw") ?: continue
        if (start > last) out += Segment.Text(text.substring(last, start))
        out += Segment.Link(raw, href)
        last = start + raw.length
    }
    if (last < text.length) out += Segment.Text(text.substring(last))
    return out
}

/** the host of an absolute http(s) URL as WHATWG URL would read it (lowercased), or null when it has none / is junk */
internal fun httpHost(u: String): String? {
    if (!HTTP_RE.containsMatchIn(u)) return null
    val rest = u.substringAfter("://")
    val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
    val hostPort = authority.substringAfterLast('@')
    val host = if (hostPort.startsWith("[")) hostPort.substringBefore(']') + "]" else hostPort.substringBefore(':')
    if (host.isEmpty()) return null
    if (host.any { it.isWhitespace() || it in "<>\"{}|^`%" }) return null
    return host.lowercase()
}

/** a link that may be opened: http(s) with a host, otherwise null (javascript:, data:, junk) */
fun safeHref(u: String?): String? {
    if (u.isNullOrEmpty() || !HTTP_RE.containsMatchIn(u)) return null
    return if (httpHost(u) != null) u else null
}

private fun codePoints(s: String): Int {
    var n = 0; var i = 0
    while (i < s.length) { if (s[i].isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) i += 2 else i++; n++ }
    return n
}

/** a long body is clamped on the card with «толығырақ» */
fun needsClamp(body: String, chars: Int = 280, lines: Int = 6) = codePoints(body) > chars || body.split('\n').size > lines

/** «t.me/studygrants/7673» from the source link */
fun shortUrl(u: String) = u.replace(Regex("^https?://", RegexOption.IGNORE_CASE), "").replace(Regex("^www\\.", RegexOption.IGNORE_CASE), "").removeSuffix("/")

/** an image or avatar is shown only from our own origin (as the page's CSP has it); others are left out */
fun ownMedia(url: String?, origin: String = ""): String? {
    if (url.isNullOrEmpty()) return null
    if (url.startsWith("/") && !Regex("^/[/\\\\]").containsMatchIn(url)) return url
    if (origin.isNotEmpty() && url.startsWith("$origin/")) return url
    return null
}

/* ---------- time ---------- */

sealed interface RelTime {
    data object Now : RelTime
    data class Min(val n: Long) : RelTime
    data class H(val n: Long) : RelTime
    data class D(val n: Long) : RelTime
    data class Date(val at: Instant) : RelTime
}

fun relTime(iso: String, nowMs: Long): RelTime {
    val t = AlmatyDate.parseInstant(iso) ?: return RelTime.Now
    val s = max(0L, floor((nowMs - t.toEpochMilliseconds()) / 1000.0).toLong())
    if (s < 60) return RelTime.Now
    if (s < 3600) return RelTime.Min(s / 60)
    if (s < 86_400) return RelTime.H(s / 3600)
    if (s < 7 * 86_400) return RelTime.D(s / 86_400)
    return RelTime.Date(t)
}

/** today in Asia/Almaty, YYYY-MM-DD */
fun almatyYmd(nowMs: Long): String = AlmatyDate.ymd(Instant.fromEpochMilliseconds(nowMs))

private val YMD_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
private fun ymdDays(from: String, to: String): Int? = runCatching { LocalDate.parse(from).daysUntil(LocalDate.parse(to)) }.getOrNull()

/** days to a deadline when it is within 30 days (0 = today); null when it passed, is further away or is not a date */
fun deadlineDays(ymd: String?, today: String): Int? {
    if (ymd == null || !YMD_RE.matches(ymd)) return null
    val d = ymdDays(today, ymd) ?: return null
    return if (d in 0..SocialRules.deadlineDays) d else null
}

/* ---------- composer ---------- */

data class PostDraft(val topic: String = "", val title: String = "", val body: String = "", val link: String = "",
                     val poll: Boolean = false, val options: List<String> = listOf("", ""), val days: Int = POLL_DEFAULT_DAYS)

/** encodeURI(v).length; null for a lone surrogate (encodeURI throws) */
internal fun encodedUriLength(v: String): Int? {
    var n = 0; var i = 0
    while (i < v.length) {
        val c = v[i]
        when {
            c.isHighSurrogate() -> { if (i + 1 < v.length && v[i + 1].isLowSurrogate()) { n += 12; i += 2; continue } else return null }
            c.isLowSurrogate() -> return null
            c.code < 0x80 -> n += if (c.isLetterOrDigit() || c in ";,/?:@&=+\$-_.!~*'()#") 1 else 3
            c.code < 0x800 -> n += 6
            else -> n += 9
        }
        i++
    }
    return n
}

private fun len(s: String) = codePoints(s.trim())

/** an optional link: http(s) with a host that has a dot, encoded form ≤ 500 */
fun linkOk(s: String): Boolean {
    val v = s.trim()
    if (v.isEmpty()) return true
    if (!HTTP_RE.containsMatchIn(v)) return false
    val n = encodedUriLength(v) ?: return false
    if (n > SocialRules.link) return false
    return httpHost(v)?.contains('.') == true
}

/** what keeps the draft from being sent ([] = ready) */
fun draftIssues(d: PostDraft, images: Int = 0, uploading: Int = 0): List<String> {
    val out = mutableListOf<String>()
    if (d.topic.isEmpty()) out += "topic"
    if (len(d.title) > SocialRules.title) out += "title"
    val n = len(d.body)
    if (n < SocialRules.bodyMin) out += "body_short"
    if (n > SocialRules.body) out += "body_long"
    if (!linkOk(d.link)) out += "link"
    if (images > SocialRules.images) out += "images"
    if (uploading > 0) out += "uploading"
    if (d.poll) {
        val opts = pollOptions(d)
        if (opts.size < SocialRules.pollMin) out += "poll_few"
        if (opts.any { codePoints(it) > SocialRules.pollOption }) out += "poll_long"
        if (opts.map { it.lowercase() }.toSet().size < opts.size) out += "poll_dup"
    }
    return out
}

private val SPACES = Regex("\\s+")
/** the poll's filled options, one line each */
fun pollOptions(d: PostDraft): List<String> = d.options.map { it.replace(SPACES, " ").trim() }.filter { it.isNotEmpty() }.take(SocialRules.pollMax)

/** the inputs the composer shows: at least two, at most four */
fun pollInputs(d: PostDraft): List<String> {
    val raw = d.options.take(SocialRules.pollMax).toMutableList()
    while (raw.size < SocialRules.pollMin) raw += ""
    return raw
}

fun pollDays(d: PostDraft): Int = if (d.days in POLL_DAYS) d.days else POLL_DEFAULT_DAYS

/** the POST /api/social/posts body: optional fields only when filled */
fun draftBody(d: PostDraft, imageIds: List<String>): JsonObject = buildJsonObject {
    put("topic", d.topic)
    if (d.title.trim().isNotEmpty()) put("title", d.title.trim())
    put("body", d.body.trim())
    if (d.link.trim().isNotEmpty()) put("link_url", d.link.trim())
    if (imageIds.isNotEmpty()) put("image_ids", buildJsonArray { imageIds.take(SocialRules.images).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
    if (d.poll) put("poll", buildJsonObject {
        put("options", buildJsonArray { pollOptions(d).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        put("days", pollDays(d))
    })
}

/* ---------- polls ---------- */

data class PollRow(val id: Long, val text: String, val votes: Int, val pct: Int, val mine: Boolean, val lead: Boolean)
sealed interface PollView {
    data class Results(val rows: List<PollRow>, val total: Int, val closed: Boolean) : PollView
    data class Choose(val options: List<PollOption>) : PollView
}

/** JS Math.round: halves go up */
private fun jsRound(x: Double): Int = floor(x + 0.5).toInt()

fun pollView(p: SocialPoll): PollView {
    if (p.total == null || p.options.any { it.votes == null }) return PollView.Choose(p.options)
    val total = max(0, p.total)
    val top = max(0, p.options.maxOfOrNull { it.votes ?: 0 } ?: 0)
    val rows = p.options.map { o ->
        val votes = max(0, o.votes ?: 0)
        PollRow(o.id, o.text, votes, if (total > 0) jsRound(votes * 100.0 / total) else 0, p.myChoice == o.id, top > 0 && votes == top)
    }
    return PollView.Results(rows, total, p.closed)
}

data class PollLeft(val unit: String, val n: Long)
/** the time a poll still runs: null once it closed (by the flag or the clock) */
fun pollLeft(p: SocialPoll, nowMs: Long): PollLeft? {
    val t = AlmatyDate.parseInstant(p.closesAt)?.toEpochMilliseconds()
    if (p.closed || t == null || t <= nowMs) return null
    val m = ceil((t - nowMs) / 60_000.0).toLong()
    if (m < 60) return PollLeft("min", m)
    if (m < 24 * 60) return PollLeft("h", m / 60)
    return PollLeft("d", m / (24 * 60))
}

/* ---------- trust ---------- */

data class TrustLock(val demoted: Boolean, val days: Int, val comments: Int, val links: Boolean, val images: Boolean)
fun trustLock(me: SocialMe?): TrustLock? {
    if (me == null || (me.limits.links && me.limits.images)) return null
    val h = me.nextLevelHint
    return TrustLock(me.demotedUntil != null, h?.daysLeft ?: 0, h?.commentsLeft ?: 0, !me.limits.links, !me.limits.images)
}


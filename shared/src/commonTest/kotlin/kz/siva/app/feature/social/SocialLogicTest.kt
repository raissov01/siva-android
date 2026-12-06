package kz.siva.app.feature.social

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

/* Port of frontend/src/lib/social.test.ts, case by case. Left out: commentDomId/anchoredComment and UGC_REL (DOM-only),
   and the «tampered stored draft» lines (a Kotlin PostDraft is typed, so a non-string option cannot exist). */

private val author = SocialAuthor("user", "Аружан", null, null, false)
private fun com(id: String, parent: String?, body: String = "мәтін $id", status: String = "published", moderation: SocialModeration? = null) =
    SocialComment(id, "p1", parent, 0, author, body, "2026-12-01T10:00:00Z", CommentCounts(), CommentMy(), status, false, moderation)
private fun post(id: String = "p1", kind: String = "student", a: SocialAuthor = author, counts: PostCounts = PostCounts(3, 1, 5, 2), my: PostMy = PostMy(),
                 alsoIn: List<SocialAlsoIn> = emptyList()) =
    SocialPost(id, kind, a, SocialTopicRef("qa", "Сұрақ-жауап", "Вопросы"), null, "Сәлем, бәріне!", emptyList(), null, null, null, "2026-12-01T10:00:00Z",
        counts, my, "published", alsoIn)
private fun shape(ns: List<CommentNode>): List<Any> = ns.map { listOf(it.c.id, it.depth, shape(it.children)) }
private fun ms(iso: String) = Instant.parse(iso).toEpochMilliseconds()

class SocialLogicTest {
    @Test fun treeThreadsByParentKeepingServerOrder() {
        val t = buildTree(listOf(com("a", null), com("b", null), com("a1", "a"), com("a2", "a"), com("a1x", "a1"), com("b1", "b")))
        assertEquals(listOf(listOf("a", 0, listOf(listOf("a1", 1, listOf(listOf("a1x", 2, emptyList<Any>()))), listOf("a2", 1, emptyList<Any>()))),
            listOf("b", 0, listOf(listOf("b1", 1, emptyList<Any>())))), shape(t))
        assertEquals(3, countReplies(t[0]))
    }

    @Test fun treeDepthIsCappedAtThree() {
        val t = buildTree(listOf(com("r", null), com("d1", "r"), com("d2", "d1"), com("d3", "d2"), com("d4", "d3"), com("d5", "d4")))
        val e = emptyList<Any>()
        assertEquals(listOf(listOf("r", 0, listOf(listOf("d1", 1, listOf(listOf("d2", 2, listOf(listOf("d3", 3, e), listOf("d4", 3, e), listOf("d5", 3, e)))))))), shape(t))
    }

    @Test fun treeMissingParentOrLoopBecomesTopLevel() {
        val t = buildTree(listOf(com("x", "gone"), com("l1", "l2"), com("l2", "l1"), com("ok", null)))
        assertEquals(listOf("l1", "l2", "ok", "x"), t.map { it.c.id }.sorted())
        assertEquals(0, buildTree(emptyList()).size)
    }

    @Test fun deletedComments() {
        assertTrue(isDeletedComment(com("a", null, body = "[deleted]")))
        assertTrue(isDeletedComment(com("a", null, status = "removed")))
        assertFalse(isDeletedComment(com("a", null)))
        val mod = SocialModeration(null, "spam", "none", true)
        assertFalse(isDeletedComment(com("a", null, status = "removed", moderation = mod)))
        assertTrue(isDeletedComment(com("a", null, status = "removed", body = "[deleted]", moderation = mod)))
    }

    @Test fun variantRendering() {
        val p = post(my = PostMy(1, true, false, false))
        assertEquals(ReactionView.Votes(2, 1), reactionView("votes", p.counts.up, p.counts.down, p.counts.likes, p.my.vote, p.my.liked))
        assertEquals(ReactionView.Likes(5, true), reactionView("likes", p.counts.up, p.counts.down, p.counts.likes, p.my.vote, p.my.liked))
        assertEquals(ReactionView.Votes(-4, -1), reactionView("votes", 0, 4, 9, -1, false))
    }

    @Test fun voteButtonsToggle() {
        assertEquals(1, nextVote(0, 1)); assertEquals(0, nextVote(1, 1)); assertEquals(-1, nextVote(1, -1)); assertEquals(0, nextVote(-1, -1))
    }

    @Test fun optimisticReducer() {
        var p = post()
        p = reactReducer(p, ReactAction.Vote(1)); assertEquals(listOf(4, 1, 1), listOf(p.counts.up, p.counts.down, p.my.vote))
        p = reactReducer(p, ReactAction.Vote(-1)); assertEquals(listOf(3, 2, -1), listOf(p.counts.up, p.counts.down, p.my.vote))
        p = reactReducer(p, ReactAction.Vote(0)); assertEquals(listOf(3, 1, 0), listOf(p.counts.up, p.counts.down, p.my.vote))
        assertSame(p, reactReducer(p, ReactAction.Vote(0)), "no change -> same object")
        p = reactReducer(p, ReactAction.Like(true)); assertEquals(6, p.counts.likes); assertTrue(p.my.liked)
        p = reactReducer(p, ReactAction.Like(false)); assertEquals(5, p.counts.likes); assertFalse(p.my.liked)
        p = reactReducer(p, ReactAction.Save(true)); assertTrue(p.my.saved)
        val z = reactReducer(post(counts = PostCounts(0, 0, 0, 0), my = PostMy(1, true, false, false)), ReactAction.Vote(0))
        assertEquals(0, z.counts.up)
        assertEquals(0, reactReducer(z, ReactAction.Like(false)).counts.likes)
        val c = com("a", null)
        assertSame(c, reactReducer(c, ReactAction.Save(true)))
        assertEquals(1, reactReducer(c, ReactAction.Like(true)).counts.likes)
    }

    @Test fun serverAnswerReplacesOptimisticCounts() {
        val p = reactReducer(post(), ReactAction.Like(true))
        val r = withReaction(p, ReactAnswer(PostCounts(3, 1, 10, 2), PostMy(0, true, false, false)))
        assertEquals(10, r.counts.likes)
        assertEquals(p.body, r.body)
    }

    @Test fun feedQuery() {
        assertEquals("/api/social/feed?topic=all&sort=hot&limit=20", feedPath(FeedQuery("all", "hot", "week")))
        assertEquals("/api/social/feed?topic=grants&sort=top&period=month&cursor=abc%3D&limit=10", feedPath(FeedQuery("grants", "top", "month", "abc=", 10)))
        val a = post("a"); val b = post("b")
        assertEquals(listOf("a", "b"), mergePage(listOf(a), listOf(a, b)).map { it.id })
    }

    @Test fun linksHttpWwwAndTme() {
        val text = "Өтінім: https://daad.de/x. Арна t.me/studygrants, сайт www.bolashak.gov.kz!"
        val s = splitLinks(text)
        assertEquals(listOf("https://daad.de/x", "https://t.me/studygrants", "https://www.bolashak.gov.kz"), s.filterIsInstance<Segment.Link>().map { it.href })
        assertEquals(text, s.joinToString("") { it.v })
        assertEquals(listOf<Segment>(Segment.Text("сілтеме жоқ")), splitLinks("сілтеме жоқ"))
        assertEquals("t.me/studygrants/7673", shortUrl("https://t.me/studygrants/7673"))
    }

    @Test fun clampOwnMediaRelativeTimeDeadline() {
        assertFalse(needsClamp("қысқа"))
        assertTrue(needsClamp("а".repeat(281)))
        assertTrue(needsClamp("1\n2\n3\n4\n5\n6\n7"))
        assertEquals("/uploads/a.jpg", ownMedia("/uploads/a.jpg"))
        assertNull(ownMedia("//evil.example/a.jpg"))
        assertNull(ownMedia("/\\evil.example/a.jpg"))
        assertEquals("/api/social/images/a.jpg", ownMedia("/api/social/images/a.jpg"))
        assertNull(ownMedia("https://cdn.example/a.jpg", "https://siva.kz"))
        assertEquals("https://siva.kz/u/a.jpg", ownMedia("https://siva.kz/u/a.jpg", "https://siva.kz"))
        val now = ms("2026-12-03T12:00:00Z")
        assertEquals(RelTime.Now, relTime("2026-12-03T11:59:30Z", now))
        assertEquals(RelTime.Min(5), relTime("2026-12-03T11:55:00Z", now))
        assertEquals(RelTime.H(3), relTime("2026-12-03T09:00:00Z", now))
        assertEquals(RelTime.D(2), relTime("2026-12-01T12:00:00Z", now))
        assertTrue(relTime("2026-11-01T12:00:00Z", now) is RelTime.Date)
        assertEquals(0, deadlineDays("2026-12-03", "2026-12-03"))
        assertEquals(30, deadlineDays("2027-01-02", "2026-12-03"))
        assertNull(deadlineDays("2027-01-03", "2026-12-03"))
        assertNull(deadlineDays("2026-12-02", "2026-12-03"))
        assertNull(deadlineDays(null, "2026-12-03"))
    }

    @Test fun composerChecksAndBody() {
        val d = PostDraft(topic = "", title = "", body = "қысқа", link = "daad.de")
        assertEquals(listOf("topic", "body_short", "link"), draftIssues(d))
        assertEquals(listOf("body_long"), draftIssues(d.copy(topic = "qa", body = "а".repeat(4001), link = "")))
        assertEquals(emptyList(), draftIssues(PostDraft("qa", "", "Он таңбадан ұзын", "https://daad.de/x")))
        assertEquals(listOf("images", "uploading"), draftIssues(PostDraft("qa", "", "Он таңбадан ұзын", ""), 5, 1))
        assertTrue(linkOk("") && linkOk("https://a.kz") && !linkOk("ftp://a.kz") && !linkOk("https://localhost"))
        assertEquals(buildJsonObject { put("topic", "qa"); put("body", "Мәтін мәтін") }, draftBody(PostDraft("qa", "  ", " Мәтін мәтін ", ""), emptyList()))
        assertEquals(buildJsonObject { put("topic", "qa"); put("title", "T"); put("body", "B"); put("link_url", "https://a.kz"); put("image_ids", JsonArray(listOf(JsonPrimitive("i1")))) },
            draftBody(PostDraft("qa", "T", "B", "https://a.kz"), listOf("i1")))
    }

    @Test fun markupAndScriptSchemesStayText() {
        val raw = "<script>alert(1)</script> javascript:alert(1) data:text/html,x"
        assertEquals(listOf<Segment>(Segment.Text(raw)), splitLinks(raw))
        val paren = splitLinks("(see https://x.kz/a_(b))")
        assertEquals(listOf("https://x.kz/a_(b)"), paren.filterIsInstance<Segment.Link>().map { it.v })
        assertEquals(")", paren.last().v)
        val plain = splitLinks("(https://x.kz/a)")
        assertEquals(listOf("https://x.kz/a"), plain.filterIsInstance<Segment.Link>().map { it.v })
        assertEquals("(https://x.kz/a)", plain.joinToString("") { it.v })
    }

    @Test fun safeHrefs() {
        assertEquals("https://daad.de/kz", safeHref("https://daad.de/kz"))
        assertEquals("http://x.kz", safeHref("http://x.kz"))
        for (bad in listOf("javascript:alert(1)", "JAVASCRIPT:alert(1)", "data:text/html,x", "//evil.example", "/local", "https://", "", null)) assertNull(safeHref(bad), bad.toString())
    }

    @Test fun linkOkLimitIsOnTheEncodedForm() {
        assertTrue(linkOk("https://kk.wikipedia.org/wiki/" + "Қ".repeat(20)))
        assertFalse(linkOk("https://kk.wikipedia.org/wiki/" + "Қ".repeat(100)))
        assertFalse(linkOk("https://daad.de/" + "a".repeat(500)))
    }

    @Test fun reactQueueSendsTheLatestIntent() = runTest {
        val sent = mutableListOf<Boolean>()
        val gates = mutableListOf<CompletableDeferred<Unit>>()
        val done = mutableListOf<Pair<Boolean, Boolean>>()
        val q = ReactQueue<ReactAction.Like, Boolean, Int>(this, { a -> sent += a.liked; val g = CompletableDeferred<Unit>(); gates += g; g.await(); a.liked },
            { _, r, last -> done += r to last }, { _, _, _ -> fail("no failure expected") })
        q(ReactAction.Like(true), 0); q(ReactAction.Like(false), 0); q(ReactAction.Like(true), 0); q(ReactAction.Like(false), 0)
        testScheduler.runCurrent()
        assertEquals(listOf(true), sent)
        gates[0].complete(Unit); testScheduler.runCurrent()
        assertEquals(listOf(true, false), sent)
        gates[1].complete(Unit); testScheduler.runCurrent()
        assertEquals(listOf(true, false), sent)
        assertEquals(listOf(true to false, false to true), done)
    }

    @Test fun reactQueueFailureHandsBackTheBurstSnapshot() = runTest {
        val fails = mutableListOf<Int>()
        val sent = mutableListOf<Int>()
        val q = ReactQueue<ReactAction.Vote, Int, Int>(this, { a -> sent += a.value; yield(); throw RuntimeException("x") },
            { _, _, _ -> fail("no success expected") }, { _, _, snap -> fails += snap })
        q(ReactAction.Vote(1), 7); q(ReactAction.Vote(-1), 8)
        testScheduler.runCurrent()
        assertEquals(listOf(1), sent)
        assertEquals(listOf(7), fails)
        q(ReactAction.Vote(0), 9)
        testScheduler.runCurrent()
        assertEquals(listOf(1, 0), sent)
    }

    private fun me(trust: Int = 0, demoted: String? = null, limits: SocialLimits = SocialLimits(1, 10, 1, 10, links = false, images = false),
                   hint: NextLevelHint? = NextLevelHint(1, 2, 3, 0, 0, 0)) = SocialMe(trust, limits, hint, demoted, true)

    @Test fun trustLock() {
        assertEquals(TrustLock(false, 2, 3, true, true), trustLock(me()))
        assertEquals(TrustLock(true, 2, 3, true, true), trustLock(me(demoted = "2026-12-10T10:00:00Z")))
        assertNull(trustLock(null))
        assertNull(trustLock(me(trust = 1, limits = SocialLimits(5, 60, 5, 60, true, true), hint = null)))
        assertEquals(TrustLock(false, 0, 0, true, true), trustLock(me(hint = null)))
        assertEquals(TrustLock(false, 2, 3, links = false, images = true), trustLock(me(limits = SocialLimits(1, 10, 1, 10, links = true, images = false))))
        assertEquals(TrustLock(false, 2, 3, links = true, images = false), trustLock(me(limits = SocialLimits(1, 10, 1, 10, links = false, images = true))))
    }

    @Test fun muteChannelByNameStudentOnlyByPost() {
        val ch = SocialAuthor("channel", "StudyGrants", "studygrants", null, true)
        val a = post("a", "channel", ch); val b = post("b", "channel", ch)
        val other = post("c", "channel", ch.copy(name = "Other", handle = "other"))
        val s1 = post("s1"); val s2 = post("s2")
        assertTrue(sameAuthor(a, b)); assertFalse(sameAuthor(a, other)); assertFalse(sameAuthor(s1, s2))
        assertEquals(listOf("c", "s1", "s2"), withoutAuthor(listOf(a, other, b, s1, s2), a).map { it.id })
        assertEquals(listOf("a", "s2"), withoutAuthor(listOf(a, s1, s2), s1).map { it.id })
    }

    @Test fun alsoIn() {
        assertEquals(emptyList(), alsoInLinks(post()))
        val p = post(alsoIn = listOf(SocialAlsoIn("Channel B", "b", "https://t.me/b/1"), SocialAlsoIn("Channel B", "b", "https://t.me/b/2"),
            SocialAlsoIn("", "c", "javascript:alert(1)"), SocialAlsoIn(" ", null, null)))
        assertEquals(listOf(AlsoInLink("Channel B", "https://t.me/b/1"), AlsoInLink("c", null)), alsoInLinks(p))
    }

    private fun poll(options: List<PollOption> = listOf(PollOption(1, "Таңертең"), PollOption(2, "Кешке")), total: Int? = null, closesAt: String = "2026-12-04T12:00:00Z",
                     closed: Boolean = false, myChoice: Long? = null) = SocialPoll(options, total, closesAt, closed, myChoice)

    @Test fun pollViewChoiceThenResults() {
        assertEquals(PollView.Choose(poll().options), pollView(poll()))
        val v = pollView(poll(listOf(PollOption(1, "А", 1), PollOption(2, "Б", 2), PollOption(3, "В", 0)), total = 3, myChoice = 2))
        assertTrue(v is PollView.Results)
        assertEquals(listOf(Triple(33, false, false), Triple(67, true, true), Triple(0, false, false)), v.rows.map { Triple(it.pct, it.mine, it.lead) })
        assertEquals(3, v.total)
        val empty = pollView(poll(listOf(PollOption(1, "А", 0), PollOption(2, "Б", 0)), total = 0))
        assertTrue(empty is PollView.Results && empty.rows.all { it.pct == 0 && !it.lead })
        val tie = pollView(poll(listOf(PollOption(1, "А", 1), PollOption(2, "Б", 1)), total = 2))
        assertTrue(tie is PollView.Results && tie.rows.all { it.lead && it.pct == 50 })
    }

    @Test fun pollLeftUnits() {
        val now = ms("2026-12-01T12:00:00Z")
        assertEquals(PollLeft("d", 3), pollLeft(poll(closesAt = "2026-12-04T12:00:00Z"), now))
        assertEquals(PollLeft("h", 5), pollLeft(poll(closesAt = "2026-12-01T17:30:00Z"), now))
        assertEquals(PollLeft("min", 1), pollLeft(poll(closesAt = "2026-12-01T12:00:30Z"), now))
        assertNull(pollLeft(poll(closesAt = "2026-12-01T11:59:00Z"), now))
        assertNull(pollLeft(poll(closed = true), now))
        assertNull(pollLeft(poll(closesAt = "junk"), now))
    }

    @Test fun composerPoll() {
        val d = PostDraft(topic = "qa", body = "Қашан кездесеміз, достар?")
        assertEquals(listOf("poll_few"), draftIssues(d.copy(poll = true, options = listOf("Дүйсенбі", "  "))))
        assertEquals(listOf("poll_long"), draftIssues(d.copy(poll = true, options = listOf("Дүйсенбі", "а".repeat(81)))))
        assertEquals(listOf("poll_dup"), draftIssues(d.copy(poll = true, options = listOf("Сейсенбі", "сейсенбі "))))
        assertEquals(emptyList(), draftIssues(d.copy(poll = false, options = emptyList())))
        assertEquals(buildJsonObject { put("topic", "qa"); put("body", "Қашан кездесеміз, достар?"); put("poll", buildJsonObject { put("options", JsonArray(listOf(JsonPrimitive("Дүйсенбі кеші"), JsonPrimitive("Жұма")))); put("days", 7) }) },
            draftBody(d.copy(poll = true, options = listOf(" Дүйсенбі\nкеші ", "", "Жұма"), days = 7), emptyList()))
        assertEquals(buildJsonObject { put("options", JsonArray(listOf(JsonPrimitive("А"), JsonPrimitive("Б")))); put("days", 3) },
            draftBody(d.copy(poll = true, options = listOf("А", "Б"), days = 5), emptyList())["poll"])
        assertNull(draftBody(d.copy(poll = false, options = listOf("А", "Б")), emptyList())["poll"])
        assertEquals(listOf("", ""), pollInputs(d.copy(options = emptyList())))
        assertEquals(listOf("1", "2", "3", "4"), pollInputs(d.copy(options = listOf("1", "2", "3", "4", "5"))))
        assertEquals(1, pollDays(d.copy(days = 1)))
        assertEquals(3, pollDays(d))
    }

    @Test fun impressionsCountAfterASecond() {
        var now = 0L
        val t = ImpressionTracker({ now })
        t.show("a"); t.show("b")
        now = 600; t.hide("b")
        assertEquals(emptyList(), t.flush())
        now = 1500
        assertEquals(listOf(ImpressionItem("a", 1500, false)), t.flush())
        now = 4000; t.show("b")
        now = 4500
        assertEquals(listOf(ImpressionItem("a", 3000, false), ImpressionItem("b", 1100, false)), t.flush())
        t.hide("a"); t.hide("b")
        now = 9000
        assertEquals(emptyList(), t.flush(), "nothing visible, nothing new")
    }

    @Test fun impressionsOpenedOnce() {
        var now = 0L
        val t = ImpressionTracker({ now })
        t.show("a")
        now = 200; t.open("a"); t.hide("a")
        assertEquals(listOf(ImpressionItem("a", 200, true)), t.flush())
        assertEquals(emptyList(), t.flush())
        t.open("c")
        assertEquals(listOf(ImpressionItem("c", 0, true)), t.flush())
    }

    @Test fun impressionsPauseAndCaps() {
        var now = 0L
        val t = ImpressionTracker({ now }, batch = 2)
        t.show("a")
        now = 2000; t.pause()
        now = 600_000
        assertEquals(listOf(ImpressionItem("a", 2000, false)), t.flush())
        t.resume()
        now = 601_000
        assertEquals(listOf(ImpressionItem("a", 1000, false)), t.flush())
        now = 900_000
        assertEquals(listOf(ImpressionItem("a", 57_000, false)), t.flush())
        now = 950_000
        assertEquals(emptyList(), t.flush(), "the cap is reached")
        t.hide("a")
        for (id in listOf("x", "y", "z")) t.show(id)
        now = 952_000
        assertEquals(listOf("x", "y"), t.flush().map { it.postId })
        assertEquals(listOf("z"), t.flush().map { it.postId })
    }

    @Test fun feedPathAndReasonOfPersonalizedTab() {
        assertEquals("/api/social/feed?topic=foryou&limit=20", feedPath(FeedQuery("foryou", "top", "week")))
        assertEquals("/api/social/feed?topic=foryou&cursor=abc&limit=20", feedPath(FeedQuery("foryou", "hot", "all", "abc")))
        val why = PostWhy("follow_topic", "сен «Гранттар» тақырыбына жазылғансың", "вы подписаны на тему «Гранты»")
        assertEquals(why.textKk, whyText(why, "kk"))
        assertEquals(why.textRu, whyText(why, "ru"))
        assertEquals("you follow this topic", whyText(why, "en"))
        assertEquals(why.textRu, whyText(why.copy(code = "future_code"), "en"))
        assertEquals("", whyText(null, "kk"))
    }
}

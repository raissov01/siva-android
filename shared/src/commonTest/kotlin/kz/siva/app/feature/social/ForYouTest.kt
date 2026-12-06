package kz.siva.app.feature.social

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kz.siva.app.net.ContentEvent
import kz.siva.app.net.FeedMeta
import kz.siva.app.net.Job
import kz.siva.app.net.LText
import kz.siva.app.net.OppReq
import kz.siva.app.net.Opportunity

/* Port of frontend/src/lib/foryou.test.ts and lib/feed.test.ts with the shared fixtures of lib/alerts.fixtures.test.ts.
   Left out: «courses and discounts never come in» (the Kotlin FeedInput has no field that could carry them). */

private fun bi(kk: String, ru: String = kk) = LText(kk, ru)

internal val jobPy = Job(id = "j1", title = bi("Python әзірлеуші", "Python-разработчик"), org = bi("Kaspi"), desc = bi("", "Кешкі ауысым"), city = "astana",
    pay = 2500, per = "hour", hours = 4, sched = bi(""), tags = listOf("noexp", "evening"), skills = listOf("python"), spec = listOf("it"), req = emptyList(),
    deadline = "2026-11-20", postedAt = "2026-11-10")
internal val jobFull = jobPy.copy(id = "j2", subtype = "fulltime", title = bi("Бухгалтер"), org = bi(""), desc = bi(""), city = "almaty", pay = 0, tags = listOf("remote"),
    skills = emptyList(), spec = listOf("acc"), deadline = null, postedAt = "2026-10-01")
internal val oppGrant = Opportunity(id = "o1", type = "grant", subtype = "scholarship", funded = true, title = bi("Болашақ гранты", "Грант Болашак"), org = bi(""),
    desc = bi(""), city = "remote", req = OppReq(course = 2, skills = emptyList()), spec = listOf("all"), docs = emptyList(), steps = emptyList(),
    deadline = "2026-12-31", postedAt = "2026-11-10")
internal val oppIntern = oppGrant.copy(id = "o2", type = "company", subtype = null, funded = false, title = bi("Python тағылымдама", "Стажировка Python"), city = "astana",
    req = OppReq(course = 3, skills = listOf("python")), spec = listOf("it"), deadline = null)

private fun J(j: Job): Matchable = Matchable.Jobs(j)
private fun O(o: Opportunity): Matchable = Matchable.Opps(o)
private val base = ForYouInput(ForYouProfile("it", 3, listOf("python", "sql"), "astana"), emptyMap(), emptyList(), emptyList(), "2026-11-14")

class ForYouTest {
    @Test fun offeredOnlyFromHalfAProfile() {
        assertFalse(forYouAvailable(49)); assertTrue(forYouAvailable(50)); assertTrue(forYouAvailable(100))
    }

    @Test fun scoreAndReason() {
        val s = scoreItem(J(jobPy), base)
        assertEquals(67, s.score)
        assertEquals(listOf(Signal.faculty, Signal.city, Signal.skills, Signal.fresh, Signal.deadline), s.signals)
        assertEquals("Факультетіңізге сай" to "Подходит вашему факультету", s.reason)
        val other = scoreItem(J(jobPy), base.copy(profile = base.profile.copy(spec = "econ")))
        assertEquals(REASONS[Signal.city], other.reason)
        val none = scoreItem(J(jobFull), base.copy(profile = ForYouProfile("econ", 1, emptyList(), "shymkent")))
        assertEquals(ForYou(0, emptyList(), null), none)
        val g = scoreItem(O(oppGrant), base.copy(profile = base.profile.copy(spec = "econ", city = "shymkent")))
        assertEquals(listOf(Signal.course, Signal.fresh, Signal.remote), g.signals)
        assertFalse(scoreItem(O(oppGrant), base.copy(profile = base.profile.copy(course = 1))).signals.contains(Signal.course))
    }

    @Test fun savedSearchAndSavedItems() {
        val s = scoreItem(J(jobFull), base.copy(searches = listOf(SavedSearch("бухгалтер", "all", SavedFilters()))))
        assertEquals(REASONS[Signal.search], s.reason)
        val like = scoreItem(O(oppIntern), base.copy(profile = ForYouProfile("econ", 1, emptyList(), "x"), savedItems = listOf(O(oppIntern.copy(id = "o7")))))
        assertEquals(listOf(Signal.similar, Signal.fresh), like.signals)
        val self = scoreItem(O(oppIntern), base.copy(saved = mapOf("o2" to 1L), savedItems = listOf(O(oppIntern))))
        assertFalse(self.signals.contains(Signal.similar))
    }

    @Test fun rankIsDeterministic() {
        val items = listOf(J(jobFull), O(oppGrant), O(oppIntern), J(jobPy), O(oppIntern.copy(id = "o0")))
        val a = rankForYou(items, base).map { it.m.id }
        val b = rankForYou(items.reversed(), base).map { it.m.id }
        assertEquals(a, b)
        assertEquals(listOf("o0", "o2", "j1", "o1", "j2"), a)
        repeat(5) { assertEquals(rankForYou(items, base).map { Triple(it.m.id, it.score, it.reason) }, rankForYou(items, base).map { Triple(it.m.id, it.score, it.reason) }) }
    }

    @Test fun hideSeenAndPruneSeen() {
        val list = listOf("a", "b")
        assertEquals(listOf("b"), hideSeen(list, mapOf("a" to 1L), true) { it })
        assertEquals(list, hideSeen(list, mapOf("a" to 1L), false) { it })
        assertEquals(list, hideSeen(list, null, true) { it })
        val many = (0 until 510).associate { "x$it" to it.toLong() }
        val kept = pruneSeen(many)
        assertEquals(500, kept.size)
        assertNull(kept["x0"])
        assertEquals(509L, kept["x509"])
    }
}

private const val TODAY = "2026-11-14"
private fun opp(id: String, deadline: String? = "2026-12-30", type: String = oppIntern.type, subtype: String? = oppIntern.subtype, spec: List<String> = oppIntern.spec,
                city: String = oppIntern.city, postedAt: String = "2026-10-01", feed: FeedMeta? = null) =
    oppIntern.copy(id = id, deadline = deadline, postedAt = postedAt, type = type, subtype = subtype, spec = spec, city = city, feed = feed)
private fun job(id: String, deadline: String? = "2026-12-30", spec: List<String> = jobFull.spec, city: String = jobFull.city) =
    jobFull.copy(id = id, deadline = deadline, postedAt = "2026-10-01", spec = spec, city = city)
private fun ev(id: Long, starts: String, endsAt: String = starts, cat: String = "conf") =
    ContentEvent(id = id, titleKk = "Іс-шара", titleRu = "Событие", cat = cat, startsAt = starts, endsAt = endsAt, university = "seu")
private val rank = ForYouInput(ForYouProfile("it", 3, listOf("python"), "astana"), emptyMap(), emptyList(), emptyList(), TODAY)
private fun input(opportunities: List<Opportunity> = emptyList(), jobs: List<Job> = emptyList(), events: List<ContentEvent> = emptyList(), rank: ForYouInput? = null,
                  seen: Map<String, Long>? = null, hideSeen: Boolean = false) = FeedInput(opportunities, jobs, events, TODAY, rank, seen, hideSeen)
private fun ids(l: List<FeedItem>) = l.map { it.key }

class FeedTest {
    @Test fun grouping() {
        assertEquals(FeedGroup.academic, oppGroup("grant", null))
        assertEquals(FeedGroup.academic, oppGroup("mobility", null))
        assertEquals(FeedGroup.academic, oppGroup("intl", null))
        assertEquals(FeedGroup.academic, oppGroup("company", "research"))
        assertEquals(FeedGroup.academic, oppGroup("company", "scholarship"))
        assertEquals(FeedGroup.academic, oppGroup("company", "exchange"))
        assertEquals(FeedGroup.academic, oppGroup("company", "competition"))
        assertEquals(FeedGroup.intern, oppGroup("company", null))
        assertEquals(FeedGroup.intern, oppGroup("company", "camp"))
        assertEquals(FeedGroup.intern, oppGroup("company", "summit"))
        assertEquals(FeedGroup.intern, oppGroup("grant", "workandtravel"))
        assertEquals(FeedGroup.events, oppGroup("company", "hackathon"))
        assertEquals(FeedGroup.events, oppGroup("grant", "hackathon"))
        val f = feedItems(input(listOf(oppGrant, oppIntern), listOf(jobPy), listOf(ev(7, "2026-11-20T10:00:00"))))
        assertEquals(mapOf("opp:o1" to FeedGroup.academic, "opp:o2" to FeedGroup.intern, "job:j1" to FeedGroup.jobs, "event:7" to FeedGroup.events), f.associate { it.key to it.group })
        assertEquals("event:7", f.first { it.key == "event:7" }.go)
        assertEquals("opp:o1", f.first { it.key == "opp:o1" }.go)
    }

    @Test fun academicOutranksEqualMatch() {
        val f = feedItems(input(listOf(opp("i1", spec = listOf("it")), opp("g1", type = "grant", spec = listOf("it"))), listOf(job("x1", spec = listOf("it"))), rank = rank))
        assertEquals("opp:g1", f[0].key)
        assertEquals(ACADEMIC_BONUS, f[0].score - f.first { it.key == "opp:i1" }.score)
        assertTrue(f.first { it.key == "opp:g1" }.score > f.first { it.key == "job:x1" }.score)
    }

    @Test fun nearDeadlineLiftsTiesGoToNearerThenId() {
        val f = feedItems(input(listOf(opp("a", "2026-12-30"), opp("b", "2026-11-20"), opp("c", "2026-11-28"))))
        assertEquals(listOf("opp:b", "opp:c", "opp:a"), ids(f))
        assertTrue(f[0].score > f[2].score)
        assertEquals(f[0].score, f[1].score, "14 days is still urgent (the boundary)")
        val tie = feedItems(input(listOf(opp("z", "2026-12-30"), opp("y", "2026-12-30"), opp("n", null))))
        assertEquals(listOf("opp:y", "opp:z", "opp:n"), ids(tie))
    }

    @Test fun pastDeadlinesAndFinishedEventsAreOut() {
        val f = feedItems(input(
            listOf(opp("old", "2026-11-13"), opp("today", TODAY), opp("open", null)),
            listOf(job("oldj", "2026-01-01"), job("okj", null)),
            listOf(ev(1, "2026-11-10T10:00:00"), ev(2, "2026-11-12T10:00:00", endsAt = "2026-11-14T23:00:00"), ev(3, "2026-12-01T10:00:00")),
        ))
        assertEquals(listOf("event:2", "event:3", "job:okj", "opp:open", "opp:today"), ids(f).sorted())
    }

    @Test fun jobQuota() {
        assertEquals(0.25, JOB_SHARE)
        val opps = (0 until 12).map { opp("o" + it.toString().padStart(2, '0'), null) }
        val jobs = (0 until 8).map { job("j$it", "2026-11-16", spec = listOf("it"), city = "astana") }
        val f = feedItems(input(opps, jobs, rank = rank))
        val isJob = f.map { it.group == FeedGroup.jobs }
        val kept = isJob.take(12 + 3)
        for (i in 0..kept.size - 4) assertTrue(kept.subList(i, i + 4).count { it } <= 1, "window at $i: ${kept.subList(i, i + 4)}")
        for (n in 1..12) assertTrue(isJob.take(n).count { it } <= ceil(n * JOB_SHARE).toInt(), "prefix $n")
        assertEquals(20, f.size, "leftover jobs still come, at the end")
        assertTrue(isJob.takeLast(5).all { it }, "the rest of the jobs close the list")
        assertEquals(8, feedItems(input(jobs = jobs)).size)
    }

    @Test fun quotaWithLowRankedJob() {
        val opps = (0 until 10).map { opp("o$it", null) }
        val f = feedItems(input(opps, listOf(job("a", null), job("b", null))))
        val pos = f.mapIndexedNotNull { i, x -> if (x.group == FeedGroup.jobs) i else null }
        assertTrue(pos.withIndex().all { (i, p) -> i == 0 || p - pos[i - 1] >= 4 }, "job places $pos")
    }

    @Test fun filterAndCounts() {
        val opps = listOf(opp("g1", "2026-11-30", type = "grant"), opp("i1"), opp("h1", subtype = "hackathon"))
        val jobs = listOf(job("j1"), job("j2"), job("j3"))
        val f = feedItems(input(opps, jobs, listOf(ev(5, "2026-12-05T10:00:00"))))
        assertSame(f, filterFeed(f, null))
        assertEquals(listOf("opp:g1"), ids(filterFeed(f, FeedGroup.academic)))
        assertEquals(listOf("job:j1", "job:j2", "job:j3"), ids(filterFeed(f, FeedGroup.jobs)))
        assertEquals(listOf("event:5", "opp:h1"), ids(filterFeed(f, FeedGroup.events)).sorted())
        assertEquals(listOf("opp:i1"), ids(filterFeed(f, FeedGroup.intern)))
        assertEquals(mapOf(null to 7, FeedGroup.academic to 1, FeedGroup.intern to 1, FeedGroup.events to 2, FeedGroup.jobs to 3), feedCounts(f))
    }

    @Test fun emptyProfileStillRanks() {
        val f = feedItems(input(listOf(opp("i1", "2026-11-20"), opp("g1", "2026-12-30", type = "grant")), listOf(job("j1"))))
        assertEquals("opp:g1", f[0].key)
        assertTrue(f.all { it.reason == null })
        assertEquals(emptyList(), feedItems(input()))
    }

    @Test fun reasonTravelsWithTheItem() {
        val f = feedItems(input(listOf(opp("i1", spec = listOf("it"))), rank = rank))
        assertEquals("Факультетіңізге сай" to "Подходит вашему факультету", f[0].reason)
    }

    @Test fun seenIsHiddenBeforeTheQuota() {
        val opps = (0 until 8).map { opp("o$it", null) }
        val jobs = (0 until 3).map { job("j$it", null) }
        val seen = opps.take(5).associate { it.id to 1L }
        val f = feedItems(input(opps, jobs, seen = seen, hideSeen = true))
        assertEquals(listOf("opp:o5", "opp:o6", "opp:o7"), ids(f).filter { it.startsWith("opp:") })
        assertEquals(6, f.size)
        assertEquals(listOf(false, false, false), f.take(3).map { it.group == FeedGroup.jobs })
        assertEquals(11, feedItems(input(opps, jobs, seen = seen, hideSeen = false)).size)
    }

    @Test fun closeDeadlineCountsOnce() {
        val near = feedItems(input(listOf(opp("n", "2026-11-20", spec = listOf("all"), city = "x", postedAt = "2020-01-01")), rank = rank))[0]
        val far = feedItems(input(listOf(opp("f", "2026-12-30", spec = listOf("all"), city = "x", postedAt = "2020-01-01")), rank = rank))[0]
        assertEquals(URGENCY_BONUS, near.score - far.score)
    }

    @Test fun kinds() {
        fun k(type: String, subtype: String?, feed: FeedMeta? = null) = feedKind("opp", opp("k", type = type, subtype = subtype, feed = feed))
        assertEquals(FeedKind.contest, k("grant", "competition"))
        assertEquals(FeedKind.scholarship, k("grant", "scholarship"))
        assertEquals(FeedKind.grant, k("grant", null))
        assertEquals(FeedKind.internship, k("company", null))
        assertEquals(FeedKind.mobility, k("intl", null))
        assertEquals(FeedKind.contest, k("grant", null, FeedMeta(category = "olympiad")))
        assertEquals(FeedKind.scholarship, k("grant", null, FeedMeta(category = "scholarship")))
        assertEquals(FeedKind.job, feedKind("job"))
        assertEquals(FeedKind.contest, feedKind("event", event = ev(1, "2026-12-01T06:00:00Z", cat = "hackathon")))
        assertEquals(FeedKind.event, feedKind("event", event = ev(2, "2026-12-01T06:00:00Z", cat = "conf")))
    }
}

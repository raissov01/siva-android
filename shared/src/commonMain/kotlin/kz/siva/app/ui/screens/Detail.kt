package kz.siva.app.ui.screens

import kz.siva.app.logic.plusDays
import kz.siva.app.logic.minusDays
import kz.siva.app.logic.plusWeeks
import kz.siva.app.logic.minusWeeks
import kz.siva.app.logic.plusMonths
import kz.siva.app.logic.minusMonths
import kz.siva.app.logic.withDayOfMonth
import kz.siva.app.logic.isBefore
import kz.siva.app.logic.isAfter
import kz.siva.app.logic.monthValue
import kz.siva.app.logic.dom
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.groupThousands
import kz.siva.app.platform.nowMs
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.OppReminders
import kz.siva.app.net.Api
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.Pin
import kz.siva.app.data.Saved
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.Listing
import kz.siva.app.logic.Qualify
import kz.siva.app.logic.WebRoutes
import kz.siva.app.logic.Sections
import kz.siva.app.logic.StaticData
import kz.siva.app.net.Content
import kz.siva.app.net.LText
import kz.siva.app.net.Opportunity
import kz.siva.app.net.Job
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.openView
import kz.siva.app.ui.components.IconTile
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

/** everything the detail screen shows, whatever the item is */
data class DetailModel(
    val ref: String,
    val kind: String,
    val title: LText,
    val org: LText,
    val icon: String,
    val tone: Int,
    val tags: List<LText>,
    val date: String?,
    val time: String?,
    val deadline: String?,
    val body: LText,
    val lists: List<Pair<LText, List<LText>>>,
    val link: String?,
    val linkLabel: LText,
    val contact: List<String>,
    val place: String?,
    /** the vacancy's key facts under the pay line (hourly, schedule, city) */
    val facts: List<Pair<LText, LText>> = emptyList(),
    /** the pay line of a vacancy */
    val headline: LText? = null,
    /** the heading of the main text, when it has one */
    val bodyHead: LText? = null,
    /** «Дереккөз және тексеру» (job, opportunity) */
    val trust: Trust? = null,
    /** the source block of an opportunity collected from a feed */
    val feed: FeedInfo? = null,
    /** the opportunity itself: «Мен сәйкеспін бе?» and «Мерзімді еске сал» read it */
    val opp: Opportunity? = null,
    /** «do not pay for a job» (vacancy) */
    val safety: Boolean = false,
    /** the site's page of the match check (vacancy) */
    val matchView: String? = null,
)

data class Trust(val source: String, val auto: Boolean, val posted: String, val verified: String, val phone: String?, val email: String?, val site: String?)

data class FeedInfo(
    val note: LText?, val originalUrl: String, val sourceName: String, val category: LText, val applyUrl: String,
    val eventDate: String, val who: String, val funding: LText?, val online: Boolean, val reviewed: Boolean,
)

object DetailMapper {
    private fun l(kk: String, ru: String, en: String) = LText(kk, ru, en)

    private val FUNDING = mapOf(
        "fully" to l("Толық қаржыландырылады", "Полностью финансируется", "Fully funded"), "partly" to l("Ішінара қаржыландырылады", "Частично финансируется", "Partly funded"),
        "none" to l("Қаржыландыру жоқ", "Без финансирования", "No funding"), "unknown" to l("Постта айтылмаған", "В посте не указано", "Not stated in the post"),
    )

    /** the pay line of a vacancy: «750 000 ₸ айына», or «Келісім бойынша» */
    private fun payLine(j: Job): LText = LText(Listing.payText(j, Lang.KK), Listing.payText(j, Lang.RU), Listing.payText(j, Lang.EN))

    fun find(c: Content, ref: String, webBase: String): DetailModel? {
        val kind = ref.substringBefore(':'); val id = ref.substringAfter(':')
        when (kind) {
            "job" -> c.jobs.firstOrNull { it.id == id }?.let { j ->
                val tags = buildList {
                    if (j.today) add(l("Бүгінгі жұмыс", "Работа на сегодня", "Work for today"))
                    j.tags.mapNotNull { StaticData.JOB_TAGS[it] }.forEach(::add)
                }
                val perHour = Listing.hourly(j)
                val facts = buildList {
                    if (perHour > 0) add(l("Сағатына", "В час", "Per hour") to LText("≈ ${groupThousands(perHour.toLong())} ₸", "≈ ${groupThousands(perHour.toLong())} ₸", "≈ ${groupThousands(perHour.toLong())} ₸"))
                    if (j.sched.kk.isNotBlank() || j.sched.ru.isNotBlank()) add(l("Кесте", "График", "Schedule") to j.sched)
                    StaticData.city(j.city)?.let { add(l("Қала", "Город", "City") to it) }
                }
                val pay = payLine(j)
                return DetailModel(ref, kind, j.title, j.org, "briefcase", 2, tags, null, null, j.deadline, j.desc,
                    listOf(l("Талаптар", "Требования", "Requirements") to j.req).filter { it.second.isNotEmpty() } +
                        listOfNotNull(j.apply?.let { l("Қалай өтінім беру", "Как откликнуться", "How to apply") to listOf(it) }),
                    j.sourceUrl.ifBlank { null } ?: j.contact.site, l("Өтінім беру", "Откликнуться", "Apply"),
                    listOfNotNull(j.contact.phone, j.contact.email).filter { it.isNotBlank() }, null,
                    facts = facts, headline = pay, bodyHead = l("Не істеу керек", "Что нужно делать", "What you will do"),
                    trust = Trust(j.sourceUrl, false, j.postedAt, j.verifiedAt.orEmpty(), j.contact.phone, j.contact.email, j.contact.site),
                    safety = true, matchView = "match:${j.id}")
            }
            "opp" -> c.opportunities.firstOrNull { it.id == id }?.let { o ->
                val auto = o.source == "feed" && o.feed != null
                val tags = buildList {
                    add(Listing.typeLabel(o))
                    if (o.funded) add(l("Қаржыландырылады", "Финансируется", "Funded"))
                    if (auto) o.feed?.let { add(l("Автоматты жиналды · ${it.sourceName}", "Собрано автоматически · ${it.sourceName}", "Collected automatically · ${it.sourceName}")) }
                    StaticData.city(o.city)?.let(::add)
                    o.feed?.country?.takeIf { it.isNotBlank() }?.let { add(LText(it, it, it)) }
                }
                val link = o.feed?.applyUrl?.ifBlank { null } ?: o.sourceUrl.ifBlank { null } ?: o.contact.site
                val feed = o.feed?.takeIf { auto }?.let { f ->
                    FeedInfo(f.note, f.originalUrl, f.sourceName, StaticData.FEED_CATS[f.category] ?: StaticData.FEED_CATS.getValue("other"), f.applyUrl,
                        f.eventDate, f.eligibility, if (f.category == "job") null else FUNDING[f.funding] ?: FUNDING.getValue("unknown"), f.online, f.reviewed)
                }
                return DetailModel(ref, kind, o.title, o.org, if (o.type == "grant") "award" else "globe", 0, tags,
                    o.feed?.eventDate?.takeIf { AlmatyDate.isYmd(it) }, null, o.deadline, o.desc,
                    listOf(l("Құжаттар", "Документы", "Documents") to o.docs, l("Қалай рәсімдеу керек", "Как оформить", "How to apply") to o.steps).filter { it.second.isNotEmpty() },
                    link, l("Толығырақ және өтінім", "Подробнее и заявка", "Details and apply"),
                    listOfNotNull(o.contact.phone, o.contact.email).filter { it.isNotBlank() }, null,
                    trust = Trust(o.sourceUrl, auto, o.postedAt, o.verifiedAt.orEmpty(), o.contact.phone, o.contact.email, o.contact.site), feed = feed, opp = o)
            }
            "event" -> c.events.firstOrNull { it.id.toString() == id }?.let { e ->
                val at = AlmatyDate.parseInstant(e.startsAt); val end = AlmatyDate.parseInstant(e.endsAt)
                return DetailModel(ref, kind, e.title, LText(e.university, e.university, e.university), "ticket", 1,
                    listOfNotNull(StaticData.EVENT_CATS[e.cat]), at?.let { AlmatyDate.ymd(it) },
                    at?.let { AlmatyDate.hmOf(it) + (end?.let { x -> "–" + AlmatyDate.hmOf(x) } ?: "") }, null, e.desc, emptyList(),
                    "$webBase/event/${e.id}", l("Сайтта тіркелу", "Регистрация на сайте", "Register on the site"), emptyList(), e.placeText)
            }
            "deal" -> c.discounts.firstOrNull { it.id == id }?.let { d ->
                return DetailModel(ref, kind, d.name, d.what, "tag", 3, listOfNotNull(d.pct.takeIf { it.isNotBlank() }?.let { LText(it, it, it) }, StaticData.DEAL_CATS[d.cat], StaticData.city(d.city)),
                    null, null, d.deadline, d.cond, emptyList(), d.sourceUrl.ifBlank { null } ?: d.contact.site, l("Толығырақ", "Подробнее", "Details"),
                    listOfNotNull(d.contact.phone).filter { it.isNotBlank() }, null)
            }
            "course" -> StaticData.COURSES.firstOrNull { it.id == id }?.let { k ->
                val cert = when (k.cert) { "free" -> l("Тегін сертификат", "Бесплатный сертификат", "Free certificate"); "badge" -> l("Тегін белгі", "Бесплатный бейдж", "Free badge"); else -> l("Сертификат ақылы", "Сертификат платный", "Paid certificate") }
                return DetailModel(ref, kind, k.title, LText(k.platform, k.platform, k.platform), "course", 4,
                    listOf(l("${k.weeks} апта", "${k.weeks} нед.", "${k.weeks} weeks"), cert), null, null, null, LText(), emptyList(), k.url,
                    l("Курсты ашу", "Открыть курс", "Open course"), emptyList(), null)
            }
        }
        return null
    }

    /** the day this item lands on in the calendar: the event's start, else the deadline */
    fun pinDate(m: DetailModel): String? = (m.date ?: m.deadline?.take(10))?.takeIf { AlmatyDate.isYmd(it) }
}

class DetailViewModel(
    contentRepo: ContentRepository,
    private val local: LocalRepository,
    val settings: Prefs,
    api: Api,
    private val account: AccountRepository,
) : ViewModel() {
    val content = contentRepo.content
    val config = contentRepo.config
    private val reminders = OppReminders(api, settings)
    /** the opportunities the student switched «Мерзімді еске сал» on for (never anything the app chose itself) */
    val reminded = settings.reminded

    fun toggleRemind(m: DetailModel, on: Boolean) = viewModelScope.launch {
        val o = m.opp ?: return@launch
        reminders.set(o.id, on, o.title, o.deadline, account.me.value?.user != null)
    }
    fun remindable(m: DetailModel, today: LocalDate): Boolean = m.opp != null && reminders.remindable(m.deadline, today.toString())
    val saved = local.saved.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val pinned = local.pins.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun toggleSave(m: DetailModel, on: Boolean, lang: Lang) = viewModelScope.launch {
        if (on) local.save(Saved(m.ref, m.title.kk, m.title.ru.ifBlank { m.title.kk }, lang.l(m.org), nowMs())) else local.unsave(m.ref)
    }

    val applied = local.apps.map { l -> l.map { it.ref }.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    fun markApplied(m: DetailModel, lang: Lang) = viewModelScope.launch {
        local.putApp(kz.siva.app.data.TrackedApp(m.ref, m.title.kk, m.title.ru.ifBlank { m.title.kk }, lang.l(m.org), "sent", nowMs()))
    }

    fun togglePin(m: DetailModel, on: Boolean) = viewModelScope.launch {
        val date = DetailMapper.pinDate(m) ?: return@launch
        if (on) local.pin(Pin(m.ref, if (m.kind == "deal" || m.kind == "course") "opp" else m.kind, m.title.kk, m.title.ru.ifBlank { m.title.kk }, date,
            m.time?.take(5)?.takeIf { AlmatyDate.isHm(it) } ?: "", created = nowMs()))
        else local.unpin(m.ref)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(nav: NavController, ref: String, vm: DetailViewModel = koinViewModel()) {
    val content by vm.content.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val pinned by vm.pinned.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    val env = LocalAppEnv.current
    val m = DetailMapper.find(content, ref, vm.settings.baseUrl.let { if (it.startsWith("http://127.0.0.1")) env.prodApi else it })
    val isSaved = ref in saved
    val isPinned = ref in pinned
    val applied by vm.applied.collectAsStateWithLifecycle()
    val reminded by vm.reminded.collectAsStateWithLifecycle()
    val config by vm.config.collectAsStateWithLifecycle()
    val prefs by vm.settings.state.collectAsStateWithLifecycle()
    var showCheck by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar(m?.let { lang.l(kindName(it.kind)) } ?: "", onBack = { nav.popBackStack() }) {
            if (m != null) {
                IconButton(onClick = {
                    val text = lang.l(m.title) + (m.link?.let { "\n$it" } ?: "")
                    platform.share(text)
                }) { SIcon(SivaIcons.Share, contentDescription = tr("Бөлісу", "Поделиться", "Share")) }
                DetailMapper.pinDate(m)?.let { pd -> IconButton(onClick = { platform.addToCalendar(lang.l(m.title), LocalDate.parse(pd), m.time, m.place) }) {
                    SIcon(SivaIcons.Timetable, contentDescription = tr("Телефон күнтізбесіне", "В календарь телефона", "Add to phone calendar")) } }
                IconButton(onClick = { vm.toggleSave(m, !isSaved, lang) }, modifier = Modifier.testTag("save")) {
                    SIcon(SivaIcons.Heart, tint = if (isSaved) c.heart else c.muted,
                        contentDescription = if (isSaved) tr("Сақталған", "Сохранено", "Saved") else tr("Сақтау", "Сохранить", "Save"))
                }
            }
        }
        if (m == null) {
            Column(Modifier.padding(16.dp)) {
                if (content.source == "loading") kz.siva.app.ui.components.Loading()
                else Empty(SivaIcons.Search, tr("Бұл жазба енді жоқ: мерзімі өткен не алынып тасталған.", "Этой записи больше нет: срок истёк или её убрали.", "This item is gone: it expired or was removed."))
            }
            return
        }
        val today = AlmatyDate.today()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(kz.siva.app.ui.components.iconOf(m.icon), m.tone, 48.dp)
            Text(lang.l(m.title), style = MaterialTheme.typography.headlineSmall, color = c.text)
            if (lang.l(m.org).isNotBlank()) Text(lang.l(m.org), style = MaterialTheme.typography.bodyLarge, color = c.muted)
            if (m.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                m.tags.forEachIndexed { i, t -> Tag(lang.l(t), if (i == 0) m.tone else -1) }
            }
            if (m.headline != null) SCard(Modifier.fillMaxWidth().testTag("pay")) {
                Text(lang.l(m.headline), style = MaterialTheme.typography.titleLarge, color = c.text)
                for ((k, v) in m.facts) KvRow(lang.l(k), lang.l(v))
            }
            SCard(Modifier.fillMaxWidth()) {
                if (m.date != null) InfoLine(SivaIcons.Calendar, AlmatyDate.fDate(LocalDate.parse(m.date), lang, today) + (m.time?.let { ", $it" } ?: ""))
                m.place?.takeIf { it.isNotBlank() }?.let { InfoLine(SivaIcons.Pin, it) }
                val dl = m.deadline?.take(10)?.takeIf { AlmatyDate.isYmd(it) }
                if (dl != null) {
                    val left = AlmatyDate.daysBetween(today, LocalDate.parse(dl))
                    InfoLine(SivaIcons.Clock, tr("Өтінім мерзімі: ", "Приём заявок до: ", "Deadline: ") + AlmatyDate.fDate(LocalDate.parse(dl), lang, today) +
                        if (left in 0..30) " · " + lang.t("$left күн қалды", "осталось $left дн.", "$left days left") else "")
                } else if (m.date == null && m.kind != "course") InfoLine(SivaIcons.Clock, tr("Мерзімі шектелмеген", "Без срока", "No deadline"))
                for (x in m.contact) InfoLine(if (x.contains('@')) SivaIcons.Mail else SivaIcons.Chat, x)
                if (m.kind == "course") InfoLine(SivaIcons.Globe, lang.l(m.org))
            }
            // the reminder is the student's own switch: off until they turn it on
            val oppId = m.opp?.id
            val canRemind = vm.remindable(m, today)
            val isReminded = oppId != null && oppId in reminded
            if (m.opp != null && (canRemind || isReminded)) SButton(
                if (isReminded) tr("Мерзімі еске салынады", "Напомним о дедлайне", "Deadline reminder is on") else tr("Мерзімді еске сал", "Напомнить о дедлайне", "Remind me of the deadline"),
                { vm.toggleRemind(m, !isReminded) }, Modifier.fillMaxWidth().testTag("remind"), kind = if (isReminded) BtnKind.Secondary else BtnKind.Ghost, icon = SivaIcons.Bell)
            if (lang.l(m.body).isNotBlank()) {
                m.bodyHead?.let { Text(lang.l(it), style = MaterialTheme.typography.titleMedium, color = c.text) }
                Text(lang.l(m.body), style = MaterialTheme.typography.bodyLarge, color = c.text)
            }
            for ((head, list) in m.lists) {
                Text(lang.l(head), style = MaterialTheme.typography.titleMedium, color = c.text)
                list.forEachIndexed { i, x -> Text("${i + 1}. " + lang.l(x), style = MaterialTheme.typography.bodyMedium, color = c.text) }
            }
            if (m.kind == "opp" && m.ref.startsWith("opp:feed-")) Text(tr("Мәтінді ЖИ дереккөздегі жазбадан қысқаша жасады — толығын дереккөзден тексеріңіз.",
                "Текст — краткий пересказ ЖИ по исходной записи; подробности проверьте в источнике.", "This is an AI summary of the source post; check the source for details."),
                style = MaterialTheme.typography.bodySmall, color = c.muted)
            m.feed?.let { FeedCard(it, lang, platform::openUrl) }
            m.opp?.let { o -> MatchCard(o, prefs.course, prefs.spec, showCheck, { showCheck = true }, { nav.navigate(kz.siva.app.ui.Routes.PROFILE) }) }
            if (m.safety) Notice(tr("Қауіпсіздік: жұмысқа орналасу үшін алдын ала ақша төлемеңіз. Төлем мен жұмыс уақыты алдын ала жазылуы тиіс.",
                "Безопасность: не платите деньги за трудоустройство. Оплата и время работы должны быть указаны заранее.",
                "Safety: never pay money to get a job. Pay and working hours must be stated in advance."), icon = SivaIcons.Shield)
            m.trust?.let { TrustCard(it, m, lang, config.reportUrl, vm.settings.baseUrl.let { b -> if (b.startsWith("http://127.0.0.1")) env.prodApi else b }, platform::openUrl) }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            m.link?.let { url -> SButton(lang.l(m.linkLabel), { platform.openUrl(url) }, Modifier.fillMaxWidth(), icon = SivaIcons.Ext) }
            m.matchView?.let { v -> SButton(tr("Сәйкестікті тексеру", "Проверить совпадение", "Check the match"), { nav.openView(v, "") }, Modifier.fillMaxWidth().testTag("match"), kind = BtnKind.Ghost, icon = SivaIcons.Target) }
            val pd = DetailMapper.pinDate(m)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (m.kind == "job" || m.kind == "opp") {
                    if (ref in applied) SButton(tr("Өтінімдерімде", "В заявках", "Applied"), { nav.navigate(kz.siva.app.ui.Routes.APPS) }, Modifier.weight(1f), kind = BtnKind.Secondary, icon = SivaIcons.Check)
                    else SButton(tr("Өтінім бердім", "Откликнулся", "I applied"), { vm.markApplied(m, lang) }, Modifier.weight(1f).testTag("applied"), kind = BtnKind.Ghost, icon = SivaIcons.Briefcase)
                }
                if (pd != null) SButton(if (isPinned) tr("Күнтізбеде", "В календаре", "In calendar") else tr("Күнтізбеге", "В календарь", "To calendar"),
                    { vm.togglePin(m, !isPinned) }, Modifier.weight(1f).testTag("pin"), kind = if (isPinned) BtnKind.Secondary else BtnKind.Ghost,
                    icon = if (isPinned) SivaIcons.Check else SivaIcons.Calendar)
            }
        }
    }
}

@Composable
private fun InfoLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        SIcon(icon, tint = Siva.c.muted, size = 18.dp)
        Spacer(Modifier.padding(start = 10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text)
    }
}

@Composable
private fun KvRow(k: String, v: String, onClick: (() -> Unit)? = null) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Text(k, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(0.4f))
        Text(v, style = MaterialTheme.typography.bodyMedium, color = if (onClick != null) c.primary else c.text, modifier = Modifier.weight(0.6f))
    }
}

/** the source block of an opportunity collected from a feed (feeds.tsx FeedNote) */
@Composable
private fun FeedCard(f: FeedInfo, lang: Lang, open: (String) -> Unit) {
    val c = Siva.c
    SCard(Modifier.fillMaxWidth().testTag("feed-note")) {
        f.note?.let { if (lang.l(it).isNotBlank()) Tag(lang.l(it), 3) }
        Spacer(Modifier.height(6.dp))
        KvRow(tr("Түпнұсқа", "Оригинал", "Original"), f.sourceName.ifBlank { Qualify.hostOf(f.originalUrl) }, { open(f.originalUrl) })
        KvRow(tr("Санаты", "Категория", "Category"), lang.l(f.category))
        if (f.applyUrl.isNotBlank()) KvRow(tr("Өтінім", "Заявка", "Application"), Qualify.hostOf(f.applyUrl), { open(f.applyUrl) })
        if (AlmatyDate.isYmd(f.eventDate)) KvRow(tr("Өтетін күні", "Дата проведения", "Date"), AlmatyDate.fDate(LocalDate.parse(f.eventDate), lang))
        if (f.who.isNotBlank()) KvRow(tr("Кімге", "Для кого", "For whom"), f.who)
        f.funding?.let { KvRow(tr("Қаржыландыру", "Финансирование", "Funding"), lang.l(it)) }
        if (f.online) KvRow(tr("Формат", "Формат", "Format"), tr("Онлайн", "Онлайн", "Online"))
        Spacer(Modifier.height(6.dp))
        Text(if (f.reviewed) tr("Әкімші қарап шықты. Мерзім мен шарттарды түпнұсқадан тексеріңіз.", "Проверено администратором. Сроки и условия сверяйте с оригиналом.", "Checked by an admin. Verify dates and terms against the original.")
            else tr("Сенімді дереккөзден автоматты түрде жарияланды.", "Опубликовано автоматически из надёжного источника.", "Published automatically from a trusted source."),
            style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        SButton(tr("Түпнұсқаны ашу", "Открыть оригинал", "Open the original"), { open(f.originalUrl) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Ext)
    }
}

/** «Мен сәйкеспін бе?» (detail.tsx): the profile against the requirements, shown on tap */
@Composable
private fun MatchCard(o: Opportunity, course: Int, spec: String, shown: Boolean, onShow: () -> Unit, onProfile: () -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val today = AlmatyDate.today()
    SCard(Modifier.fillMaxWidth().testTag("match-card")) {
        Text(tr("Мен сәйкеспін бе?", "Подхожу ли я?", "Am I a fit?"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Text(tr("Профиліңізді талаптармен салыстырамыз", "Сравним ваш профиль с требованиями", "We compare your profile with the requirements"), style = MaterialTheme.typography.bodySmall, color = c.muted)
        Spacer(Modifier.height(8.dp))
        if (!shown) SButton(tr("Тексеру", "Проверить", "Check"), onShow, Modifier.fillMaxWidth().testTag("match-run"))
        else {
            val q = Qualify.check(o, course, spec, lang, today)
            for (r in q.rows) Row(Modifier.padding(vertical = 4.dp)) {
                SIcon(if (r.ok) SivaIcons.Check else if (r.mid) SivaIcons.Info else SivaIcons.X, tint = if (r.ok) c.primary else if (r.mid) c.muted else c.danger, size = 18.dp)
                Spacer(Modifier.padding(start = 10.dp))
                Column { Text(r.title, style = MaterialTheme.typography.bodyMedium, color = c.text); Text(r.you, style = MaterialTheme.typography.bodySmall, color = c.muted) }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (q.ok) tr("Негізгі талаптарға сәйкес келесіз.", "Вы соответствуете основным требованиям.", "You meet the main requirements.")
                else tr("Кейбір талаптарды нақтылау қажет.", "Некоторые требования нужно уточнить.", "Some requirements need clarifying."),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.text)
            Text(tr("Бұл алдын ала бағалау. Соңғы шешімді бағдарлама ұйымдастырушысы қабылдайды.", "Это предварительная оценка. Окончательное решение принимает организатор программы.", "A preliminary estimate. The organiser makes the final decision."),
                style = MaterialTheme.typography.bodySmall, color = c.muted)
            if (!q.ok) SButton(tr("Профильді жаңарту", "Обновить профиль", "Update the profile"), onProfile, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = SivaIcons.Edit)
        }
    }
}

/** «Дереккөз және тексеру» (detail.tsx TrustBlock): where it comes from, when it was checked, the contacts, the report link */
@Composable
private fun TrustCard(t: Trust, m: DetailModel, lang: Lang, reportUrl: String, webBase: String, open: (String) -> Unit) {
    val c = Siva.c
    SCard(Modifier.fillMaxWidth().testTag("trust")) {
        Text(tr("Дереккөз және тексеру", "Источник и проверка", "Source and verification"), style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(4.dp))
        val label = if (t.auto) tr("Дереккөз", "Источник", "Source") else tr("Ресми дереккөз", "Официальный источник", "Official source")
        if (t.source.isBlank()) KvRow(label, tr("Көрсетілмеген", "Не указан", "Not stated")) else KvRow(label, Qualify.hostOf(t.source)) { open(t.source) }
        if (AlmatyDate.isYmd(t.posted.take(10))) KvRow(tr("Жарияланған күні", "Дата публикации", "Published"), AlmatyDate.fDate(LocalDate.parse(t.posted.take(10)), lang))
        if (AlmatyDate.isYmd(t.verified.take(10))) KvRow(tr("Соңғы тексерілген күні", "Последняя проверка", "Last checked"), AlmatyDate.fDate(LocalDate.parse(t.verified.take(10)), lang))
        t.phone?.takeIf { it.isNotBlank() }?.let { p -> KvRow(tr("Телефон", "Телефон", "Phone"), p) { open("tel:" + p.filter { ch -> ch.isDigit() || ch == '+' }) } }
        t.email?.takeIf { it.isNotBlank() }?.let { e -> KvRow("Email", e) { open("mailto:$e") } }
        t.site?.takeIf { it.isNotBlank() }?.let { s2 -> KvRow(tr("Сайт", "Сайт", "Site"), Qualify.hostOf(s2)) { open(s2) } }
        val href = Qualify.reportHref(reportUrl, m.ref.substringAfter(':'), m.kind, webBase + WebRoutes.pathOf(m.ref), lang)
        if (href != null) {
            Spacer(Modifier.height(8.dp))
            SButton(tr("Қате не алаяқтық туралы хабарлау", "Сообщить об ошибке или мошенничестве", "Report an error or a scam"), { open(href) }, Modifier.fillMaxWidth().testTag("report"), kind = BtnKind.Ghost, icon = SivaIcons.Bell)
        }
    }
}

fun kindName(kind: String): LText = when (kind) {
    "job" -> LText("Вакансия", "Вакансия", "Vacancy")
    "opp" -> LText("Мүмкіндік", "Возможность", "Opportunity")
    "event" -> LText("Іс-шара", "Мероприятие", "Event")
    "deal" -> LText("Жеңілдік", "Скидка", "Discount")
    "course" -> LText("Курс", "Курс", "Course")
    else -> LText()
}


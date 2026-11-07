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
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.Pin
import kz.siva.app.data.Saved
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.StaticData
import kz.siva.app.net.Content
import kz.siva.app.net.LText
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Empty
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
)

object DetailMapper {
    private fun l(kk: String, ru: String, en: String) = LText(kk, ru, en)

    fun find(c: Content, ref: String, webBase: String): DetailModel? {
        val kind = ref.substringBefore(':'); val id = ref.substringAfter(':')
        when (kind) {
            "job" -> c.jobs.firstOrNull { it.id == id }?.let { j ->
                val per = when (j.per) { "shift" -> l("ауысым", "смена", "shift"); "hour" -> l("сағ", "час", "hour"); else -> l("ай", "месяц", "month") }
                val tags = buildList {
                    if (j.pay > 0) add(LText("${groupThousands(j.pay)} ₸ / ${per.kk}", "${groupThousands(j.pay)} ₸ / ${per.ru}", "${groupThousands(j.pay)} ₸ / ${per.en}"))
                    StaticData.city(j.city)?.let(::add)
                    j.tags.mapNotNull { StaticData.JOB_TAGS[it] }.forEach(::add)
                    if (j.sched.kk.isNotBlank()) add(j.sched)
                }
                return DetailModel(ref, kind, j.title, j.org, "briefcase", 2, tags, null, null, j.deadline, j.desc,
                    listOf(l("Талаптар", "Требования", "Requirements") to j.req).filter { it.second.isNotEmpty() } +
                        listOfNotNull(j.apply?.let { l("Қалай өтінім беру", "Как откликнуться", "How to apply") to listOf(it) }),
                    j.sourceUrl.ifBlank { null } ?: j.contact.site, l("Өтінім беру", "Откликнуться", "Apply"),
                    listOfNotNull(j.contact.phone, j.contact.email).filter { it.isNotBlank() }, null)
            }
            "opp" -> c.opportunities.firstOrNull { it.id == id }?.let { o ->
                val tags = buildList {
                    StaticData.OPP_TYPES[o.type]?.let(::add)
                    if (o.funded) add(l("Қаржыландырылады", "Финансируется", "Funded"))
                    if (o.req.course > 0) add(l("${o.req.course}-курстан", "с ${o.req.course} курса", "from year ${o.req.course}"))
                    o.req.gpa?.let { add(LText("GPA ≥ $it", "GPA ≥ $it", "GPA ≥ $it")) }
                    o.req.en?.takeIf { it.isNotBlank() }?.let { add(LText("English $it", "English $it", "English $it")) }
                    StaticData.city(o.city)?.let(::add)
                    o.feed?.country?.takeIf { it.isNotBlank() }?.let { add(LText(it, it, it)) }
                }
                val link = o.feed?.applyUrl?.ifBlank { null } ?: o.sourceUrl.ifBlank { null } ?: o.contact.site
                return DetailModel(ref, kind, o.title, o.org, if (o.type == "grant") "award" else "globe", 0, tags,
                    o.feed?.eventDate?.takeIf { AlmatyDate.isYmd(it) }, null, o.deadline, o.desc,
                    listOf(l("Құжаттар", "Документы", "Documents") to o.docs, l("Қадамдар", "Шаги", "Steps") to o.steps).filter { it.second.isNotEmpty() },
                    link, l("Толығырақ және өтінім", "Подробнее и заявка", "Details and apply"),
                    listOfNotNull(o.contact.phone, o.contact.email).filter { it.isNotBlank() }, null)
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
) : ViewModel() {
    val content = contentRepo.content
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
            if (lang.l(m.body).isNotBlank()) Text(lang.l(m.body), style = MaterialTheme.typography.bodyLarge, color = c.text)
            for ((head, list) in m.lists) {
                Text(lang.l(head), style = MaterialTheme.typography.titleMedium, color = c.text)
                list.forEachIndexed { i, x -> Text("${i + 1}. " + lang.l(x), style = MaterialTheme.typography.bodyMedium, color = c.text) }
            }
            if (m.kind == "opp" && m.ref.startsWith("opp:feed-")) Text(tr("Мәтінді ЖИ дереккөздегі жазбадан қысқаша жасады — толығын дереккөзден тексеріңіз.",
                "Текст — краткий пересказ ЖИ по исходной записи; подробности проверьте в источнике.", "This is an AI summary of the source post; check the source for details."),
                style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            m.link?.let { url -> SButton(lang.l(m.linkLabel), { platform.openUrl(url) }, Modifier.fillMaxWidth(), icon = SivaIcons.Ext) }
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

fun kindName(kind: String): LText = when (kind) {
    "job" -> LText("Вакансия", "Вакансия", "Vacancy")
    "opp" -> LText("Мүмкіндік", "Возможность", "Opportunity")
    "event" -> LText("Іс-шара", "Мероприятие", "Event")
    "deal" -> LText("Жеңілдік", "Скидка", "Discount")
    "course" -> LText("Курс", "Курс", "Course")
    else -> LText()
}


package kz.siva.app.feature.campus.mentors

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.Acct
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.ChipRow
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.ErrorText
import kz.siva.app.feature.campus.LabeledCheck
import kz.siva.app.feature.campus.ReportDialog
import kz.siva.app.feature.campus.ReportReason
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.acct
import kz.siva.app.logic.WebRoutes
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

private val title @Composable get() = tr("Менторлар", "Менторы", "Mentors")
private fun ymd(iso: String) = iso.take(10)

/**
 * One entry for the mentors views of the web (`mentors`, `mentors:me`, `mentors:become`): [prm] is the part after `mentors:`.
 * The site has no list of mentors: students ask, an administrator pairs them. «Become a mentor» (an application form with
 * eligibility checks) stays on the site and opens through [onOpenWeb].
 */
@Composable
fun MentorsScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    when (parseMentorsRoute(prm)) {
        MentorsRoute.Home -> MentorsHomeScreen(onBack, onOpen, onOpenWeb, onSignIn)
        MentorsRoute.Me -> MentorsMeScreen(onBack, onSignIn)
        MentorsRoute.Become -> Column(Modifier.fillMaxSize()) {
            TopBar(tr("Ментор болу", "Стать ментором", "Become a mentor"), onBack = onBack)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Notice(tr("Ментор болуға өтінім сайтта толтырылады: 18+, 2–4 курс не түлек.", "Заявка на роль ментора заполняется на сайте: 18+, 2–4 курс или выпускник.", "The mentor application is filled in on the website: 18+, years 2-4 or alumni."))
                SButton(tr("Сайтта ашу", "Открыть на сайте", "Open on the website"), { onOpenWeb(WebRoutes.pathOf("mentors:become")) }, Modifier.fillMaxWidth())
            }
        }
        MentorsRoute.Unknown -> Column(Modifier.fillMaxSize()) { TopBar(title, onBack = onBack); Empty(SivaIcons.Mentor, tr("Бет табылмады", "Страница не найдена", "Page not found"), Modifier.padding(16.dp)) }
    }
}

@Composable
private fun MentorsHomeScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit, onSignIn: () -> Unit, vm: MentorsHomeViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val need by vm.need.collectAsStateWithLifecycle()
    val goal by vm.goal.collectAsStateWithLifecycle()
    val expect by vm.expect.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val after by vm.after.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    LaunchedEffect(acct == Acct.Loading) { if (acct != Acct.Loading) vm.start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val s = st.data
            if (s == null) item { if (st.error != null) ErrorLine(st.error) else Loading() }
            else {
                val minor = s.me != null && s.me.isAdult != true
                val req = s.me?.request
                item {
                    SCard(Modifier.fillMaxWidth()) {
                        Text(tr("Алғашқы айда көмек", "Помощь в первый месяц", "Help in the first month"), style = MaterialTheme.typography.titleMedium, color = Siva.c.text)
                        Text(tr("Әр студентке жеке ментор уәде етпейміз: менторлар — ерікті студенттер. Ментор жетпесе, топтық кездесу ұсынамыз.",
                            "Мы не обещаем личного ментора каждому: менторы — студенты-волонтёры. Если менторов не хватает, предложим групповую встречу.",
                            "We do not promise a personal mentor to everyone: mentors are volunteer students. If there are not enough, we offer a group meeting."),
                            style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 4.dp))
                        s.stats?.let { x ->
                            val days = x.typicalDays?.let { d -> tr("Әдетте жұптау ${d.toInt() + if (d - d.toInt() >= 0.5) 1 else 0} күн алады.", "Обычно подбор занимает ${d.toInt() + if (d - d.toInt() >= 0.5) 1 else 0} дн.", "Matching usually takes ${d.toInt() + if (d - d.toInt() >= 0.5) 1 else 0} days.") }
                                ?: tr("Жұптау уақыты туралы дерек әлі аз.", "Данных о сроке подбора пока мало.", "Not enough data about matching time yet.")
                            Text(tr("Қазір ${x.mentors} ментор, ${x.waiting} сұраныс күтіп тұр.", "Сейчас ${x.mentors} менторов, ${x.waiting} заявок ждут.", "Now ${x.mentors} mentors, ${x.waiting} requests waiting.") + " " + days,
                                style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                if (req != null && req.status != "closed") item {
                    SCard(Modifier.fillMaxWidth()) {
                        Text(tr("Сіздің сұранысыңыз", "Ваша заявка", "Your request"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
                        Text(labelOf(MentorNeeds, req.need, lang), style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                        if (req.goal.isNotBlank()) Text(req.goal, style = MaterialTheme.typography.bodySmall, color = Siva.c.text)
                        ChipRow {
                            Tag(if (req.status == "matched") tr("Ментор табылды", "Ментор найден", "Mentor found") else tr("Күтуде", "Ожидает", "Waiting"), if (req.status == "matched") 2 else -1)
                            Tag(labelOf(MentorExpects, req.expect, lang))
                        }
                        if (after?.groupOnly == true || (after != null && minor)) Text(tr("Сізге топтық менторлық пен университеттегі ашық кеңес сағаттары ұсынылады.", "Вам доступны групповое менторство и открытые часы консультаций в университете.",
                            "Group mentoring and open consultation hours at the university are available to you."), style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
                        if (req.status == "matched") SButton(tr("Жұбымды ашу", "Открыть мою пару", "Open my pair"), { onOpen(CampusRoutes.mentors("me")) }, Modifier.padding(top = 8.dp))
                        else SButton(tr("Сұранысты қайтару", "Отозвать заявку", "Withdraw the request"), { vm.withdraw() }, Modifier.padding(top = 8.dp), kind = BtnKind.Ghost, enabled = !busy)
                        ErrorText(err)
                    }
                } else {
                    item { Text(tr("Не керек?", "Что нужно?", "What do you need?"), style = MaterialTheme.typography.labelMedium, color = Siva.c.muted) }
                    item { ChipRow { MentorNeeds.forEach { (t, _) -> Chip(labelOf(MentorNeeds, t.first, lang), need == t.first, { vm.setNeed(t.first) }) } } }
                    item { SField(goal, vm::setGoal, tr("Нақты не сұрағың келеді?", "Что конкретно хочешь спросить?", "What exactly do you want to ask?"), singleLine = false, minLines = 3) }
                    item { Text("${goal.length} / 300", style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                    if (minor) item { Notice(tr("18-ге толмағандарға жеке ментор берілмейді: сізге топтық менторлық пен ашық кеңес сағаттары ұсынылады.", "Тем, кому нет 18, личный ментор не назначается: вам доступны групповое менторство и открытые часы консультаций.",
                        "A personal mentor is not assigned under 18: group mentoring and open consultation hours are available to you.")) }
                    else {
                        item { Text(tr("Не күтесің?", "Чего ждёшь?", "What do you expect?"), style = MaterialTheme.typography.labelMedium, color = Siva.c.muted) }
                        item { ChipRow { MentorExpects.forEach { (t, _) -> Chip(labelOf(MentorExpects, t.first, lang), expect == t.first, { vm.setExpect(t.first) }) } } }
                    }
                    item { ErrorText(err) }
                    item { SButton(tr("Сұраныс қалдыру", "Оставить заявку", "Leave a request"), { if (acct == Acct.Ready) vm.submit() else onSignIn() }, Modifier.fillMaxWidth(), enabled = need.isNotEmpty(), loading = busy) }
                    if (acct != Acct.Ready) item { Text(tr("Сұраныс үшін Telegram арқылы кіру керек.", "Для заявки нужен вход через Telegram.", "Signing in is needed for a request."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                }
                if (after?.offerGroup == true || minor || s.stats?.freeMentors == 0 || s.groupMeetings.isNotEmpty()) {
                    item { SectionHead(tr("Жақын топтық кездесулер", "Ближайшие групповые встречи", "Upcoming group meetings")) }
                    if (s.groupMeetings.isEmpty()) item { Text(tr("Жақын топтық кездесу әлі жоқ. Ашылса — Telegram-да хабарлаймыз.", "Ближайших групповых встреч пока нет. Когда появятся — сообщим в Telegram.", "No group meetings soon. We will tell you on Telegram when one opens."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                    items(s.groupMeetings, key = { it.id }) { g ->
                        RowItem(g.title, icon = SivaIcons.Calendar, tone = 4, sub = g.startsAt.replace('T', ' ') + if (g.place.isNotBlank()) " · ${g.place}" else "",
                            onClick = { onOpenWeb(WebRoutes.pathOf("event:${g.id}")) })
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.me?.mentorStatus != null) RowItem(tr("Менің менторлығым", "Моё менторство", "My mentoring"), icon = SivaIcons.Mentor, onClick = { onOpen(CampusRoutes.mentors("me")) })
                        else RowItem(tr("Ментор болу", "Стать ментором", "Become a mentor"), icon = SivaIcons.Mentor, sub = tr("2–4 курс студенттері мен түлектер, 18+", "Студенты 2–4 курса и выпускники, 18+", "Years 2-4 and alumni, 18+"), onClick = { onOpen(CampusRoutes.mentors("become")) })
                        if (acct == Acct.Ready && !(req?.status == "matched" && s.me?.mentorStatus == null)) RowItem(tr("Менің жұптарым", "Мои пары", "My pairs"), icon = SivaIcons.User, onClick = { onOpen(CampusRoutes.mentors("me")) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Stars(selected: Int, onPick: (Int) -> Unit) = ChipRow { (1..5).forEach { n -> Chip("$n", selected == n, { onPick(if (selected == n) 0 else n) }) } }

@Composable
private fun MentorsMeScreen(onBack: () -> Unit, onSignIn: () -> Unit, vm: MentorsMeViewModel = koinViewModel()) {
    val mentor by vm.mentor.collectAsStateWithLifecycle()
    val pairs by vm.pairs.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val rematchFor by vm.rematchFor.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    var ending by remember { mutableStateOf<MentorPair?>(null) }
    var reporting by remember { mutableStateOf<MentorPair?>(null) }
    val resumed = tr("Жалғастырдыңыз", "Вы снова активны", "You are active again")
    val paused = tr("Кідіртілді — жаңа менти берілмейді", "Пауза — новых менти не будет", "Paused: no new mentees")
    val thanks = tr("Рақмет!", "Спасибо!", "Thank you!")
    val closedMsg = tr("Жұп жабылды", "Пара закрыта", "The pair is closed")
    val reported = tr("Шағым әкімшіге жіберілді", "Жалоба отправлена администратору", "The report was sent to the administrator")
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.refresh() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Менің менторлығым", "Моё менторство", "My mentoring"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct == Acct.SignedOut) item { SignInCard(tr("Кіріңіз.", "Войдите.", "Sign in."), onSignIn) }
            else {
                msg?.let { m -> item { if (failed) ErrorText(m) else Notice(m) } }
                val m = mentor.data
                if (m != null) item {
                    SCard(Modifier.fillMaxWidth()) {
                        Text(tr("Ментор профилі", "Профиль ментора", "Mentor profile"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
                        Text(m.areas.joinToString(", ") { labelOf(MentorNeeds, it, lang) }, style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                        Text("${labelOf(MentorFormats, m.format, lang)} · " + tr("жұптар ${m.activePairs} / ${m.capacity}", "пары ${m.activePairs} из ${m.capacity}", "pairs ${m.activePairs} of ${m.capacity}"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                        ChipRow {
                            Tag(when (m.status) {
                                "approved" -> tr("Белсенді", "Активен", "Active"); "paused" -> tr("Кідіртілген", "На паузе", "Paused"); "pending" -> tr("Тексерілуде", "На проверке", "Under review")
                                "rejected" -> tr("Қайтарылған", "Отклонено", "Rejected"); else -> tr("Алынған", "Снят", "Removed")
                            }, if (m.status == "approved") 2 else -1, Modifier.padding(top = 6.dp))
                            if (m.badge) Tag(tr("Ментор · расталған", "Ментор · подтверждено", "Mentor, verified"), 3, Modifier.padding(top = 6.dp))
                        }
                        if (m.status == "approved" || m.status == "paused") SButton(if (m.status == "paused") tr("Жалғастыру", "Возобновить", "Resume") else tr("Сессия кезеңі — кідірту", "Сессия — пауза", "Exam period: pause"),
                            { vm.togglePause(m, resumed, paused) }, Modifier.padding(top = 8.dp), kind = BtnKind.Secondary, enabled = !busy)
                    }
                }
                item { SectionHead(tr("Жұптар", "Пары", "Pairs")) }
                val list = pairs.data
                if (list == null) item { if (pairs.error != null) ErrorLine(pairs.error) else Loading() }
                else if (list.isEmpty()) item { Empty(SivaIcons.User, tr("Әзірге жұп жоқ.", "Пар пока нет.", "No pairs yet.")) }
                else items(list, key = { it.id }) { p ->
                    PairCard(p, rematchFor == p.id, busy, vm, thanks, onEnd = { ending = p }, onReport = { reporting = p }, onTelegram = { platform.openUrl("https://t.me/" + it) })
                }
            }
        }
    }
    ending?.let { p -> EndPairDialog({ ending = null }) { reason, score -> vm.end(p, reason, score, closedMsg) } }
    reporting?.let { p ->
        var endPair by remember(p.id) { mutableStateOf(true) }
        val reasons = PairReportReasons.map { (t, en) -> ReportReason(t.first, t.second, t.third, en) }
        ReportDialog({ reporting = null }, reasons = reasons, maxText = 500, extra = {
            if (p.endedAt == null) LabeledCheck(tr("Жұпты да бірден жабу", "Сразу закрыть и пару", "Close the pair at once as well"), endPair) { endPair = it }
        }) { r, t -> vm.report(p, r.key, t, endPair); reported }
    }
}

@Composable
private fun PairCard(p: MentorPair, rematch: Boolean, busy: Boolean, vm: MentorsMeViewModel, thanks: String, onEnd: () -> Unit, onReport: () -> Unit, onTelegram: (String) -> Unit) {
    val lang = LocalLang.current
    var met by remember(p.id) { mutableStateOf<Boolean?>(null) }
    var score by remember(p.id) { mutableStateOf(0) }
    val active = p.endedAt == null
    val continued = tr("Жұп жалғасады", "Пара продолжается", "The pair continues")
    val saved = tr("Жауабыңыз сақталды", "Ответ сохранён", "Your answer is saved")
    val closed = tr("Жұп жабылды", "Пара закрыта", "The pair is closed")
    SCard(Modifier.fillMaxWidth()) {
        Text(if (p.role == "mentor") tr("Сіздің ментиіңіз", "Ваш менти", "Your mentee") else tr("Сіздің менторыңыз", "Ваш ментор", "Your mentor"), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
        Text(p.partner.name, style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
        Text(listOf(p.partner.faculty, p.partner.university, labelOf(MentorNeeds, p.need, lang)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
        Text(tr("${ymd(p.startedAt)} бастап", "с ${ymd(p.startedAt)}", "since ${ymd(p.startedAt)}") + (p.endedAt?.let { tr(" · ${ymd(it)} жабылды", " · закрыта ${ymd(it)}", " · closed ${ymd(it)}") } ?: ""),
            style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
        if (active) {
            val u = p.partner.username
            if (u != null) SButton("@$u", { onTelegram(u) }, Modifier.padding(top = 8.dp), icon = SivaIcons.Send)
            else Text(tr("Байланыс Telegram-бот арқылы өтеді.", "Связь идёт через Telegram-бота.", "Contact goes through the Telegram bot."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
            Text(tr("Әдеп: бір-біріңізді құрметтеңіз; ақша мен жеке қаржылық дерек сұрамаңыз; кездесулер — тек университет аумағында, адам көп жерде не онлайн (ересектерге де).",
                "Правила: уважайте друг друга; не просите деньги и личные финансовые данные; встречи — только на территории вуза, в людном месте или онлайн (для взрослых тоже).",
                "Rules: respect each other; do not ask for money or personal financial data; meet only on the university grounds, in a crowded place or online."),
                style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
        }
        if (active && "check3" in p.due) {
            Text(tr("Кездестіңдер ме?", "Вы встретились?", "Did you meet?"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 10.dp))
            ChipRow { Chip(tr("Иә", "Да", "Yes"), met == true, { met = true }); Chip(tr("Жоқ", "Нет", "No"), met == false, { met = false }) }
            Text(tr("Пайдасы бар ма? (1–5, міндетті емес)", "Есть ли польза? (1–5, необязательно)", "Was it useful? (1-5, optional)"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
            Stars(score) { score = it }
            SButton(tr("Жауап беру", "Ответить", "Answer"), { met?.let { vm.checkin3(p, it, score, thanks) } }, Modifier.padding(top = 6.dp), kind = BtnKind.Secondary, enabled = met != null && !busy)
        }
        if (rematch && p.role == "mentee") SCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(tr("Ешкім кінәлі емес. Басқа ментор іздейік пе?", "Никто не виноват. Поищем другого ментора?", "Nobody is to blame. Shall we look for another mentor?"), style = MaterialTheme.typography.bodySmall, color = Siva.c.text)
            SButton(tr("Иә, басқа ментор", "Да, другого ментора", "Yes, another mentor"), { vm.rematch(p, tr0(lang, "Жаңа сұраныс ашылды", "Открыта новая заявка", "A new request is open")) }, Modifier.padding(top = 6.dp), enabled = !busy)
        }
        if (active && "month" in p.due) {
            Text(tr("Алғашқы ай аяқталды. Жалғастырамыз ба?", "Первый месяц позади. Продолжаем?", "The first month is over. Continue?"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 10.dp))
            Text(tr("Екеуіңіз де «иә» десеңіз ғана жұп жалғасады.", "Пара продолжится, только если оба ответят «да».", "The pair continues only if both say yes."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted)
            ChipRow {
                SButton(tr("Иә", "Да", "Yes"), { vm.month(p, true, continued, saved, closed) }, enabled = !busy)
                SButton(tr("Жоқ", "Нет", "No"), { vm.month(p, false, continued, saved, closed) }, kind = BtnKind.Ghost, enabled = !busy)
            }
        }
        if (!active && p.myScore == null) {
            Text(tr("Жұпты бағалаңыз", "Оцените пару", "Rate the pair"), style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 10.dp))
            ChipRow { (1..5).forEach { n -> Chip("$n", false, { vm.score(p, n, thanks) }) } }
        }
        ChipRow {
            if (active) SButton(tr("Жұпты жабу", "Закрыть пару", "Close the pair"), onEnd, Modifier.padding(top = 8.dp), kind = BtnKind.Ghost)
            SButton(tr("Шағымдану", "Пожаловаться", "Report"), onReport, Modifier.padding(top = 8.dp), kind = BtnKind.Danger)
        }
    }
}

private fun tr0(lang: kz.siva.app.core.Lang, kk: String, ru: String, en: String) = lang.t(kk, ru, en)

@Composable
private fun EndPairDialog(onDismiss: () -> Unit, onEnd: (reason: String, score: Int) -> Unit) {
    var reason by remember { mutableStateOf("") }
    var score by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Siva.c.surface,
        title = { Text(tr("Жұпты жабу", "Закрыть пару", "Close the pair")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SField(reason, { reason = it.take(300) }, tr("Себебі (міндетті емес)", "Причина (необязательно)", "Reason (optional)"), singleLine = false, minLines = 2)
                Text(tr("Баға (міндетті емес)", "Оценка (необязательно)", "Rating (optional)"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                Stars(score) { score = it }
            }
        },
        confirmButton = { SButton(tr("Жабу", "Закрыть", "Close"), { onEnd(reason, score); onDismiss() }, kind = BtnKind.Danger) },
        dismissButton = { SButton(tr("Бас тарту", "Отмена", "Cancel"), onDismiss, kind = BtnKind.Ghost) },
    )
}

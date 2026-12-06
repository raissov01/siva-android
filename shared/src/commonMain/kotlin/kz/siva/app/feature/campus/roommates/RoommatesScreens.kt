package kz.siva.app.feature.campus.roommates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.Acct
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.ChipRow
import kz.siva.app.feature.campus.ConfirmDialog
import kz.siva.app.feature.campus.ContactCard
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.ErrorText
import kz.siva.app.feature.campus.LabeledCheck
import kz.siva.app.feature.campus.ReportApi
import kz.siva.app.feature.campus.ReportDialog
import kz.siva.app.feature.campus.RuleMessages
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.acct
import kz.siva.app.feature.campus.reportText
import kz.siva.app.feature.campus.tenge
import kz.siva.app.net.ApiException
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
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
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val title @Composable get() = tr("Пәтерлес", "Соседи по жилью", "Roommates")
private fun ymd(iso: String) = iso.take(10)

@Composable
private fun SafetyNote() = Text(tr("Пәтерді көрмей ақша аудармаңыз. Алғашқы кездесу — адам көп жерде. Ақша сұраса не күдікті болса — шағымданыңыз.",
    "Не переводите деньги, не увидев жильё. Первая встреча — в людном месте. Если просят деньги или что-то подозрительно — пожалуйтесь.",
    "Do not transfer money before seeing the place. Meet first in a crowded place. If anyone asks for money or something looks suspicious, report it."),
    style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)

/**
 * One entry for every roommates view of the web (`roommates`, `roommates:new`, `roommates:requests`, `roommates:<n>`): [prm]
 * is the part after `roommates:`. Like the web, the whole service needs an account: signed out it shows one sign-in card.
 */
@Composable
fun RoommatesScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    when (val r = parseRmRoute(prm)) {
        RmRoute.Home -> RmHomeScreen(onBack, onOpen, onSignIn)
        RmRoute.New -> RmNewScreen(onBack, onOpen, onSignIn)
        RmRoute.Requests -> RmRequestsScreen(onBack, onOpen, onSignIn)
        is RmRoute.Listing -> RmListingScreen(r.id, onBack, onOpen, onSignIn)
        RmRoute.Unknown -> Column(Modifier.fillMaxSize()) { TopBar(title, onBack = onBack); Empty(SivaIcons.Bed, tr("Бет табылмады", "Страница не найдена", "Page not found"), Modifier.padding(16.dp)) }
    }
}

@Composable
private fun GateSignIn(onSignIn: () -> Unit) = SignInCard(tr("«Пәтерлес» тек кірген студенттерге ашық: хабарландыруда аты-жөн мен байланыс жоқ, олар екі жақ келіскенде ғана ашылады.",
    "«Соседи» доступны только вошедшим студентам: в объявлениях нет имён и контактов, они открываются только по согласию обеих сторон.",
    "Roommates is open to signed-in students only: listings carry no names or contacts, they open only when both sides agree."), onSignIn)

@Composable
private fun ListingCard(l: RmListing, onRequest: (() -> Unit)?, onReport: (() -> Unit)?, onOpen: (() -> Unit)? = null) {
    val lang = LocalLang.current
    SCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        ChipRow {
            Tag(kindLabel(l.kind, lang), if (l.kind == "have_room") 2 else 3)
            Tag(housingLabel(l.housing, lang))
            if (l.sameGender && l.gender != null) Tag(genderOnlyLabel(l.gender, lang))
            if (l.common != null && l.common > 0) Tag(tr("${l.common} ортақ әдет", "общих привычек: ${l.common}", "${l.common} habits in common"), 2)
        }
        Text(l.district, style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 8.dp))
        Text("${tenge(l.budgetMin)} – ${tenge(l.budgetMax)} / ${tr("ай", "мес", "month")}", style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
        Text(tr("Көшу: ${ymd(l.moveIn)}", "Заезд: ${ymd(l.moveIn)}", "Move-in: ${ymd(l.moveIn)}"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
        if (l.habits.isNotEmpty()) ChipRow { l.habits.forEach { Tag(habitLabel(it, lang)) } }
        if (l.about.isNotBlank()) Text(l.about, style = MaterialTheme.typography.bodySmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
        when {
            l.mine -> Text(tr("Сіздің хабарландыруыңыз · ${ymd(l.expiresAt)} дейін", "Ваше объявление · до ${ymd(l.expiresAt)}", "Your listing · until ${ymd(l.expiresAt)}"),
                style = MaterialTheme.typography.labelSmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
            l.myRequest != null -> Tag(when (l.myRequest) {
                "accepted" -> tr("Келісті — «Сұраулар» бөлімін қараңыз", "Согласие — см. «Запросы»", "Accepted: see Requests")
                "declined" -> tr("Бұл жолы келіспеді", "В этот раз не сложилось", "Not this time")
                else -> tr("Сұрау жіберілді", "Запрос отправлен", "Request sent")
            }, -1, Modifier.padding(top = 6.dp))
            onRequest != null -> SButton(tr("Қызығамын", "Интересно", "Interested"), onRequest, Modifier.padding(top = 8.dp), icon = SivaIcons.Heart)
        }
        if (!l.mine && onReport != null) LinkButton(tr("Шағымдану", "Пожаловаться", "Report"), onReport, color = Siva.c.muted)
    }
}

/** the site's RequestSheet: what the owner will see, then send */
@Composable
private fun RequestDialog(onDismiss: () -> Unit, send: suspend () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Siva.c.surface,
        title = { Text(tr("Сұрау жіберу", "Отправить запрос", "Send a request")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Иесіне сіздің курсыңыз, университетіңіз және хабарландыруыңыздың қысқаша түйіні көрсетіледі. Атыңыз бен байланысыңыз — ол келіссе ғана.",
                    "Владельцу покажем ваш курс, университет и кратко ваше объявление. Имя и контакты — только если он согласится.",
                    "The owner will see your year, university and a short summary of your listing. Your name and contacts only if they agree."))
                ErrorText(err)
            }
        },
        confirmButton = {
            SButton(tr("Жіберу", "Отправить", "Send"), {
                busy = true; err = null
                scope.launch {
                    try { send(); onDismiss() } catch (e: ApiException) { err = e.message }
                    busy = false
                }
            }, loading = busy)
        },
        dismissButton = { SButton(tr("Бас тарту", "Отмена", "Cancel"), onDismiss, kind = BtnKind.Ghost) },
    )
}

@Composable
private fun GenderCard(gender: String?, onPick: (String?) -> Unit) {
    SCard(Modifier.fillMaxWidth()) {
        Text(tr("Жынысыңыз", "Ваш пол", "Your gender"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
        Text(tr("Тек «тек өз жынысым» шарты үшін керек. Профильде де, хабарландыруда да көрсетілмейді.", "Нужен только для условия «только мой пол». Не показывается ни в профиле, ни в объявлении.",
            "Only needed for the \"my gender only\" condition. Not shown in the profile or in the listing."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
        ChipRow {
            Chip(tr("Қыз", "Девушка", "Girl"), gender == "f", { onPick("f") }, Modifier.padding(top = 8.dp))
            Chip(tr("Ұл", "Парень", "Boy"), gender == "m", { onPick("m") }, Modifier.padding(top = 8.dp))
            Chip(tr("Көрсетпеу", "Не указывать", "Do not say"), gender == null, { onPick(null) }, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun RmHomeScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: RoommatesHomeViewModel = koinViewModel(), reports: ReportApi = koinInject()) {
    val my by vm.my.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val match by vm.match.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val housing by vm.housing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    var requestFor by remember { mutableStateOf<RmListing?>(null) }
    var reportFor by remember { mutableStateOf<RmListing?>(null) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { GateSignIn(onSignIn) }
            else {
                val mine = my.data?.listing
                item {
                    ChipRow {
                        if (mine == null) SButton(tr("Хабарландыру беру", "Разместить объявление", "Post a listing"), { onOpen(CampusRoutes.roommates("new")) }, icon = SivaIcons.Plus)
                        SButton(tr("Сұраулар", "Запросы", "Requests"), { onOpen(CampusRoutes.roommates("requests")) }, kind = BtnKind.Ghost)
                    }
                }
                message?.let { m -> item { ErrorText(m) } }
                my.data?.let { me -> item { GenderCard(me.gender) { vm.setGender(it) } } }
                if (mine != null) {
                    item { SectionHead(tr("Менің хабарландыруым", "Моё объявление", "My listing")) }
                    item { ListingCard(mine, null, null) }
                    item { SButton(tr("Хабарландыруды жабу", "Закрыть объявление", "Close the listing"), { closing = true }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
                }
                item {
                    ChipRow {
                        Chip(tr("Барлығы", "Все", "All"), !match, { vm.setMatch(false) })
                        Chip(tr("Маған сай", "Подходят мне", "Matches for me"), match, { vm.setMatch(true) })
                    }
                }
                if (!match) item {
                    ChipRow {
                        Chip(tr("Кез келген", "Любые", "Any"), kind.isEmpty(), { vm.setKind("") })
                        Chip(tr("Бөлмесі бар", "Есть комната", "Has a room"), kind == "have_room", { vm.setKind("have_room") })
                        Chip(tr("Бірге іздейді", "Ищут вместе", "Looking together"), kind == "looking", { vm.setKind("looking") })
                        Chip(tr("Жатақхана", "Общежитие", "Dorm"), housing == "dorm", { vm.toggleHousing("dorm") })
                        Chip(tr("Пәтер", "Квартира", "Flat"), housing == "flat", { vm.toggleHousing("flat") })
                    }
                }
                (list.error ?: my.error)?.let { e -> item { ErrorLine(e) } }
                val data = list.data
                if (data == null) { if (list.error == null) item { Loading() } }
                else if (data.needListing) item {
                    Empty(SivaIcons.Bed, tr("«Маған сай» тізімі сіздің хабарландыруыңызға қарап құралады.", "Список «Подходят мне» строится по вашему объявлению.", "The \"Matches for me\" list is built from your listing."),
                        action = { SButton(tr("Хабарландыру беру", "Разместить объявление", "Post a listing"), { onOpen(CampusRoutes.roommates("new")) }, kind = BtnKind.Secondary) })
                } else {
                    val others = data.listings.filter { !it.mine }
                    if (others.isEmpty()) item { Empty(SivaIcons.Bed, tr("Әзірге сәйкес хабарландыру жоқ. Өзіңіз жариялаңыз — басқалар сізді табады.", "Подходящих объявлений пока нет. Разместите своё — вас найдут.", "No matching listings yet. Post your own: others will find you.")) }
                    else items(others, key = { it.id }) { l -> ListingCard(l, { requestFor = l }, { reportFor = l }, { onOpen(CampusRoutes.roommates(l.id.toString())) }) }
                }
                my.data?.let { me -> item { Text(tr("Бүгін ${me.requestsToday}/${me.dailyLimit} сұрау.", "Сегодня запросов: ${me.requestsToday}/${me.dailyLimit}.", "Requests today: ${me.requestsToday}/${me.dailyLimit}."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) } }
                item { SafetyNote() }
            }
        }
    }
    requestFor?.let { l -> RequestDialog({ requestFor = null }) { vm.request(l.id) } }
    reportFor?.let { l -> ReportDialog({ reportFor = null }) { r, t -> reports.send("roommate_listing", l.id.toString(), reportText(r, t, lang)); null } }
    if (closing) ConfirmDialog(tr("Хабарландыруды жабу керек пе?", "Закрыть объявление?", "Close the listing?"), { my.data?.listing?.let { vm.close(it.id) } }, { closing = false })
}

@Composable
private fun RmListingScreen(id: Long, onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: RmListingViewModel = koinViewModel(), reports: ReportApi = koinInject()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    var requestFor by remember { mutableStateOf<RmListing?>(null) }
    var reportFor by remember { mutableStateOf<RmListing?>(null) }
    LaunchedEffect(id, acct) { if (acct == Acct.Ready) vm.open(id) }
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { GateSignIn(onSignIn) }
            else {
                val l = st.data
                if (l == null) item {
                    if (st.error?.code == "not_found") Empty(SivaIcons.Bed, tr("Хабарландыру табылмады", "Объявление не найдено", "Listing not found"))
                    else if (st.error != null) ErrorLine(st.error) else Loading()
                } else {
                    item { ListingCard(l, if (l.status == "active") ({ requestFor = l }) else null, { reportFor = l }) }
                    item { SButton(tr("Барлық хабарландыру", "Все объявления", "All listings"), { onOpen(CampusRoutes.roommates()) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
                    item { SafetyNote() }
                }
            }
        }
    }
    requestFor?.let { l -> RequestDialog({ requestFor = null }) { vm.request(l.id) } }
    reportFor?.let { l -> ReportDialog({ reportFor = null }) { r, t -> reports.send("roommate_listing", l.id.toString(), reportText(r, t, lang)); null } }
}

@Composable
private fun RmNewScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: RmNewViewModel = koinViewModel()) {
    val my by vm.my.collectAsStateWithLifecycle()
    val d by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val tried by vm.tried.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Хабарландыру беру", "Разместить объявление", "Post a listing"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { GateSignIn(onSignIn) }
            else {
                val me = my.data
                if (me == null) item { if (my.error != null) ErrorLine(my.error) else Loading() }
                else if (me.listing != null) item {
                    Empty(SivaIcons.Bed, tr("Бір адамға бір белсенді хабарландыру. Жаңасын беру үшін бұрынғысын жабыңыз.", "Одно активное объявление на человека. Чтобы создать новое, закройте прежнее.", "One active listing per person. Close the old one to post a new one."),
                        action = { SButton(tr("Хабарландыруым", "Моё объявление", "My listing"), { onOpen(CampusRoutes.roommates()) }, kind = BtnKind.Secondary) })
                } else {
                    val problem = rmProblem(d, me.gender)
                    item { ChipRow { listOf("looking", "have_room").forEach { k -> Chip(kindLabel(k, lang), d.kind == k, { vm.edit { it.copy(kind = k) } }) } } }
                    item { ChipRow { listOf("flat", "dorm").forEach { h -> Chip(housingLabel(h, lang), d.housing == h, { vm.edit { it.copy(housing = h) } }) } } }
                    item { SField(d.district, { v -> vm.edit { it.copy(district = v.take(RmLimits.DISTRICT)) } }, tr("Аудан не жатақхана", "Район или общежитие", "District or dorm"), placeholder = tr("Сарыарқа ауданы", "Район Сарыарка", "Saryarka district")) }
                    item { SField(d.budgetMin, { v -> vm.edit { it.copy(budgetMin = v.filter { c -> c.isDigit() }.take(8)) } }, tr("Бюджет, ₸ — бастап", "Бюджет, ₸ — от", "Budget, KZT: from"), keyboard = KeyboardType.Number) }
                    item { SField(d.budgetMax, { v -> vm.edit { it.copy(budgetMax = v.filter { c -> c.isDigit() }.take(8)) } }, tr("дейін", "до", "to"), keyboard = KeyboardType.Number) }
                    item { SField(d.moveIn, { v -> vm.edit { it.copy(moveIn = v.take(10)) } }, tr("Көшу күні (ЖЖЖЖ-АА-КК)", "Дата заезда (ГГГГ-ММ-ДД)", "Move-in date (YYYY-MM-DD)"), keyboard = KeyboardType.Number) }
                    item { Text(tr("Әдеттер (${d.habits.size}/${RmLimits.HABITS})", "Привычки (${d.habits.size}/${RmLimits.HABITS})", "Habits (${d.habits.size}/${RmLimits.HABITS})"), style = MaterialTheme.typography.labelMedium, color = Siva.c.muted) }
                    item { ChipRow { RmHabits.forEach { (k, _) -> Chip(habitLabel(k, lang), k in d.habits, { vm.toggleHabit(k) }) } } }
                    item {
                        SField(d.about, { v -> vm.edit { it.copy(about = v.take(RmLimits.ABOUT)) } }, tr("Өзім туралы (міндетті емес)", "О себе (необязательно)", "About me (optional)"), singleLine = false, minLines = 3)
                    }
                    item { Text(tr("Телефон, @username, сілтеме жазбаңыз — байланыс келісімнен кейін ашылады.", "Не пишите телефон, @username, ссылки — контакты откроются после согласия.", "Do not write a phone, @username or links: contacts open after agreement."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                    item { LabeledCheck(tr("Тек өз жынысым: басқаларға хабарландыру мүлде көрінбейді", "Только мой пол: другим объявление не видно вовсе", "My gender only: others will not see the listing at all"), d.sameGender) { v -> vm.edit { it.copy(sameGender = v) } } }
                    if (d.sameGender && me.gender == null) item { GenderCard(me.gender) { vm.setGender(it) } }
                    if (problem.isNotEmpty() && (tried || problem == "has_contact")) item { ErrorText(RuleMessages.of(problem, lang)) }
                    item { ErrorText(err) }
                    item { SButton(tr("Жариялау", "Опубликовать", "Publish"), { vm.submit { onOpen(CampusRoutes.roommates()) } }, Modifier.fillMaxWidth(), loading = busy) }
                    item { Text(tr("Хабарландыру 30 күннен соң өзі жабылады.", "Объявление закроется само через 30 дней.", "The listing closes by itself after 30 days."), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted) }
                }
            }
        }
    }
}

@Composable
private fun RmRequestsScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: RmRequestsViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.refresh() }
    fun status(s: String) = when (s) { "accepted" -> lang.t("Келісті", "Согласие", "Accepted"); "declined" -> lang.t("Келіспеді", "Отказ", "Declined"); else -> lang.t("Жауап күтілуде", "Ждёт ответа", "Waiting for an answer") }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сұраулар", "Запросы", "Requests"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { GateSignIn(onSignIn) }
            else {
                msg?.let { m -> item { ErrorText(m) } }
                val data = st.data
                if (data == null) item { if (st.error != null) ErrorLine(st.error) else Loading() }
                else {
                    val incoming = data.filter { it.incoming }; val outgoing = data.filter { !it.incoming }
                    item { SectionHead(tr("Маған келген", "Входящие", "Incoming")) }
                    if (incoming.isEmpty()) item { Text(tr("Әзірге сұрау жоқ.", "Запросов пока нет.", "No requests yet."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                    items(incoming, key = { "in${it.id}" }) { r ->
                        SCard(Modifier.fillMaxWidth()) {
                            Text(listOfNotNull(r.course?.let { c -> tr("$c-курс", "$c курс", "year $c") }, r.university).joinToString(" · ").ifBlank { tr("Студент", "Студент", "Student") },
                                style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                            r.listing?.let { l -> Text("${housingLabel(l.housing, lang)} · ${l.district} · ${tenge(l.budgetMin)} – ${tenge(l.budgetMax)}", style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                                ?: Text(tr("Хабарландыруы жоқ", "Без объявления", "No listing"), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                            Tag(status(r.status), -1, Modifier.padding(top = 6.dp))
                            if (r.status == "pending") ChipRow {
                                SButton(tr("Жоқ", "Нет", "No"), { vm.decide(r.id, false) }, Modifier.padding(top = 8.dp), kind = BtnKind.Ghost)
                                SButton(tr("Келісемін", "Согласен", "Agree"), { vm.decide(r.id, true) }, Modifier.padding(top = 8.dp))
                            }
                            r.contact?.let { c -> ContactCard(c.name, c.username, c.email, c.telegramUrl, tr("Байланыс", "Контакт", "Contact"), Modifier.padding(top = 8.dp)) }
                        }
                    }
                    item { SectionHead(tr("Мен жібергендер", "Отправленные", "Sent")) }
                    if (outgoing.isEmpty()) item { Text(tr("Сіз әлі сұрау жібермедіңіз.", "Вы ещё не отправляли запросов.", "You have not sent any requests yet."), style = MaterialTheme.typography.bodySmall, color = Siva.c.muted) }
                    items(outgoing, key = { "out${it.id}" }) { r ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            r.listing?.let { l -> RowItem(l.district, icon = SivaIcons.Bed, sub = status(r.status), onClick = { onOpen(CampusRoutes.roommates(r.listingId.toString())) }) }
                            r.contact?.let { c -> ContactCard(c.name, c.username, c.email, c.telegramUrl, tr("Байланыс", "Контакт", "Contact")) }
                        }
                    }
                }
            }
        }
    }
}

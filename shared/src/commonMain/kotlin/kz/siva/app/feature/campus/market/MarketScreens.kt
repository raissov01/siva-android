package kz.siva.app.feature.campus.market

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import kz.siva.app.feature.campus.ConfirmDialog
import kz.siva.app.feature.campus.ErrorLine
import kz.siva.app.feature.campus.ErrorText
import kz.siva.app.feature.campus.LabeledCheck
import kz.siva.app.feature.campus.ReportDialog
import kz.siva.app.feature.campus.ReportReason
import kz.siva.app.feature.campus.SignInCard
import kz.siva.app.feature.campus.acct
import kz.siva.app.feature.campus.agoDays
import kz.siva.app.logic.WebRoutes
import kz.siva.app.platform.LocalPlatform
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
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private fun ymd(iso: String) = iso.take(10)

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)

@Composable
private fun marketNote() = Note(tr("Тек тегін. Сату, дәрі-дәрмек, алкоголь, темекі, құжаттар, жануарлар, қару, ақша мен карталар — тыйым салынған.",
    "Только бесплатно. Продажа, лекарства, алкоголь, табак, документы, животные, оружие, деньги и карты — запрещены.",
    "Free only. Selling, medicines, alcohol, tobacco, documents, animals, weapons, money and cards are prohibited."))

/**
 * One entry for every market view of the web (`market`, `market:<id>`, `market:new`, `market:mine`): [prm] is the part
 * after `market:`. Photos are not shown (no image loader in the app yet) and cannot be uploaded: both go to the site via [onOpenWeb].
 */
@Composable
fun MarketScreen(prm: String, onBack: () -> Unit, onOpen: (route: String) -> Unit, onOpenWeb: (path: String) -> Unit, onSignIn: () -> Unit) {
    when (val r = parseMarketRoute(prm)) {
        MarketRoute.Grid -> MarketGridScreen(onBack, onOpen)
        MarketRoute.New -> MarketNewScreen(onBack, onOpen, onOpenWeb, onSignIn)
        MarketRoute.Mine -> MarketMineScreen(onBack, onOpen, onSignIn)
        is MarketRoute.Item -> MarketItemScreen(r.id, onBack, onOpen, onOpenWeb, onSignIn)
        MarketRoute.Unknown -> Column(Modifier.fillMaxSize()) {
            TopBar(tr("Тегін заттар", "Отдам даром", "Free stuff"), onBack = onBack)
            Empty(SivaIcons.Gift, tr("Бет табылмады", "Страница не найдена", "Page not found"), Modifier.padding(16.dp))
        }
    }
}

private val gridTitle @Composable get() = tr("Тегін заттар", "Отдам даром", "Free stuff")

@Composable
private fun MarketGridScreen(onBack: () -> Unit, onOpen: (String) -> Unit, vm: MarketGridViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val f by vm.filters.collectAsStateWithLifecycle()
    val more by vm.nextBefore.collectAsStateWithLifecycle()
    val season by vm.season.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    LaunchedEffect(acct == Acct.Loading) { if (acct != Acct.Loading) vm.start() }
    val own = acct == Acct.Ready && !me?.user?.university.isNullOrBlank()
    Column(Modifier.fillMaxSize()) {
        TopBar(gridTitle, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (season?.active == true) item {
                SCard(Modifier.fillMaxWidth(), fill = Siva.c.primarySoft) {
                    Text(tr("Көшіп жатырсың ба? Заттарыңды жаңа студенттерге бер", "Переезжаешь? Отдай вещи новым студентам", "Moving out? Give your things to new students"),
                        style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                    SButton(tr("Зат беру", "Отдать вещь", "Give an item"), { onOpen(CampusRoutes.market("new")) }, Modifier.padding(top = 10.dp), kind = BtnKind.Secondary)
                }
            }
            item {
                ChipRow {
                    SButton(tr("Зат беру", "Отдать вещь", "Give an item"), { onOpen(CampusRoutes.market("new")) }, icon = SivaIcons.Plus)
                    if (acct != Acct.SignedOut) SButton(tr("Менің заттарым", "Мои вещи", "My items"), { onOpen(CampusRoutes.market("mine")) }, kind = BtnKind.Ghost)
                }
            }
            if (own) item {
                ChipRow {
                    Chip(tr("Менің университетім", "Мой университет", "My university"), !f.allUniversities, { vm.setUniversity(false) })
                    Chip(tr("Барлық университет", "Все университеты", "All universities"), f.allUniversities, { vm.setUniversity(true) })
                }
            }
            item {
                ChipRow {
                    Chip(tr("Барлығы", "Все", "All"), f.category.isEmpty(), { vm.setCategory("") })
                    MarketCats.forEach { c -> Chip(c.t(lang), f.category == c.key, { vm.setCategory(c.key) }) }
                }
            }
            item {
                ChipRow {
                    Chip(tr("Кез келген жағдай", "Любое состояние", "Any condition"), f.condition.isEmpty(), { vm.setCondition("") })
                    MarketConditions.forEach { c -> Chip(c.t(lang), f.condition == c.key, { vm.setCondition(c.key) }) }
                }
            }
            st.error?.let { e -> item { ErrorLine(e) } }
            val list = st.data
            if (list == null) { if (st.error == null) item { Loading() } }
            else if (list.isEmpty()) item {
                Empty(SivaIcons.Gift, tr("Әзірге зат жоқ. Семестр соңында көп болады — керек емес заттарыңды бірінші болып бер.",
                    "Пока вещей нет. В конце семестра их будет больше — отдай ненужное первым.",
                    "No items yet. There will be more at the end of the semester: be the first to give."),
                    action = { SButton(tr("Зат беру", "Отдать вещь", "Give an item"), { onOpen(CampusRoutes.market("new")) }, kind = BtnKind.Secondary) })
            } else {
                items(list, key = { it.id }) { it ->
                    val badge: (@Composable RowScope.() -> Unit)? = if (it.status == "reserved") { { Tag(tr("Брондалды", "Забронировано", "Reserved")) } } else null
                    RowItem(it.title, icon = SivaIcons.Gift, tone = 2,
                        sub = listOf(labelOf(MarketConditions, it.condition, lang), agoDays(it.daysAgo, lang)).joinToString(" · "),
                        onClick = { onOpen(CampusRoutes.market(it.id.toString())) }, trailing = badge)
                }
                if (more != null) item { SButton(tr("Тағы көрсету", "Показать ещё", "Show more"), { vm.loadMore() }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost) }
            }
            item { marketNote() }
        }
    }
}

@Composable
private fun MarketItemScreen(id: Long, onBack: () -> Unit, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit, onSignIn: () -> Unit,
                             vm: MarketItemViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    var report by remember { mutableStateOf(false) }
    val thanks = tr("Шағым жіберілді. Рақмет!", "Жалоба отправлена. Спасибо!", "Report sent. Thank you!")
    val already = tr("Сіз бұрын шағымдандыңыз", "Вы уже жаловались", "You have already reported this")
    LaunchedEffect(id) { vm.open(id) }
    val it = st.data
    Column(Modifier.fillMaxSize()) {
        TopBar(gridTitle, onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (it == null) item {
                if (st.error?.code == "item_not_found" || st.error?.code == "not_found") Empty(SivaIcons.Gift, tr("Зат табылмады", "Вещь не найдена", "Item not found"))
                else if (st.error != null) ErrorLine(st.error) else Loading()
            } else {
                item {
                    Text(it.title, style = MaterialTheme.typography.headlineSmall, color = Siva.c.text)
                    ChipRow {
                        Tag(tr("Тегін", "Бесплатно", "Free"), 2)
                        Tag(labelOf(MarketCats, it.category, lang))
                        Tag(labelOf(MarketConditions, it.condition, lang))
                        if (it.status == "reserved") Tag(tr("Брондалды", "Забронировано", "Reserved"), 3)
                    }
                }
                if (it.photos.isNotEmpty()) item {
                    RowItem(tr("Фото: ${it.photos.size}", "Фото: ${it.photos.size}", "Photos: ${it.photos.size}"), icon = SivaIcons.Image, tone = 4,
                        sub = tr("Фотоларды сайтта көріңіз", "Фото смотрите на сайте", "See the photos on the website"), onClick = { onOpenWeb(WebRoutes.pathOf("market:${it.id}")) })
                }
                if (it.desc.isNotBlank()) item { Text(it.desc, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowItem(it.pickup?.takeIf { p -> p.isNotBlank() } ?: tr("Университет аумағында", "На территории университета", "On the university grounds"), icon = SivaIcons.Pin, sub = it.university)
                        RowItem(agoDays(it.daysAgo, lang), icon = SivaIcons.Clock, sub = tr("${ymd(it.expiresAt)} дейін", "до ${ymd(it.expiresAt)}", "until ${ymd(it.expiresAt)}"))
                        it.author?.let { a -> RowItem(a.name, icon = SivaIcons.User, sub = a.username?.let { u -> "@$u" }) }
                    }
                }
                item {
                    val tg = it.author?.telegramUrl
                    when {
                        it.mine -> SButton(tr("Менің заттарым", "Мои вещи", "My items"), { onOpen(CampusRoutes.market("mine")) }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary)
                        tg != null -> SButton(tr("Жазу", "Написать", "Message"), { platform.openUrl(tg) }, Modifier.fillMaxWidth(), icon = SivaIcons.Send)
                        it.author == null -> SignInCard(tr("Жариялаушының аты, Telegram-ы және нақты алу орны тек кірген студенттерге көрінеді.",
                            "Имя, Telegram и точное место видны только вошедшим студентам.", "The poster's name, Telegram and the exact place are shown to signed-in students only."), onSignIn)
                        it.contactHidden == "minor" -> Notice(tr("Байланыс 18 жастан асқан студенттерге ғана көрсетіледі.", "Контакты показываются только студентам старше 18 лет.", "Contacts are shown to students over 18 only."))
                    }
                }
                item { Note(tr("Кездесу тек университет аумағында не адам көп жерде. Ақша сұраса — шағымданыңыз.", "Встречайтесь только на территории вуза или в людном месте. Если просят деньги — пожалуйтесь.", "Meet only on the university grounds or in a crowded place. If they ask for money, report it.")) }
                if (!it.mine) item { LinkButton(tr("Шағымдану", "Пожаловаться", "Report"), { if (acct == Acct.Ready) report = true else onSignIn() }, color = Siva.c.muted) }
            }
        }
    }
    if (report && it != null) {
        val reasons = MarketReportReasons.map { ReportReason(it.key, it.kk, it.ru, it.en) }
        ReportDialog(onDismiss = { report = false }, reasons = reasons, maxText = 300) { r, text ->
            if (vm.report(r.key, text).alreadyReported) already else thanks
        }
    }
}

@Composable
private fun MarketNewScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit, onSignIn: () -> Unit, vm: MarketPublishViewModel = koinViewModel()) {
    val step by vm.step.collectAsStateWithLifecycle()
    val f by vm.form.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    var agree by remember { mutableStateOf(false) }
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.start() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Зат беру", "Отдать вещь", "Give an item"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item {
                SignInCard(tr("Зат беру үшін Telegram арқылы кіріңіз: алушылар сізге Telegram-да жазады.", "Чтобы отдать вещь, войдите через Telegram: вам напишут в Telegram.",
                    "Sign in to give an item: people will message you on Telegram."), onSignIn)
            } else when (val s = step) {
                PublishStep.Loading -> item { Loading() }
                is PublishStep.Failed -> item { ErrorText(s.message) }
                PublishStep.Pending -> item {
                    Empty(SivaIcons.Clock, tr("Затыңыз тексерілуде: жаңа аккаунттың алғашқы заты әкімші қарағаннан кейін көрінеді.", "Вещь на проверке: первая вещь нового аккаунта появится после просмотра администратором.",
                        "Your item is under review: a new account's first item appears after an administrator looks at it."),
                        action = { SButton(tr("Менің заттарым", "Мои вещи", "My items"), { onOpen(CampusRoutes.market("mine")) }, kind = BtnKind.Secondary) })
                }
                PublishStep.Rules -> {
                    item { SCard(Modifier.fillMaxWidth()) {
                        Text(tr("Тек тегін", "Только бесплатно", "Free only"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                        Note(tr("Баға, «символдық ақы», айырбас — жоқ. Сату ұсынысы шағым арқылы өшіріледі.", "Никаких цен, «символической платы» и обмена. Предложения о продаже удаляются по жалобам.", "No prices, no \"symbolic fee\", no swaps. Selling offers are removed after reports."))
                        Text(tr("Тыйым салынған заттар", "Запрещённые вещи", "Prohibited items"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 8.dp))
                        Note(tr("Дәрі-дәрмек, алкоголь мен темекі, құжаттар мен студенттік билеттер, жануарлар, қару, ақша мен төлем карталары.", "Лекарства, алкоголь и табак, документы и студенческие билеты, животные, оружие, деньги и платёжные карты.", "Medicines, alcohol and tobacco, documents and student cards, animals, weapons, money and payment cards."))
                        Text(tr("Кездесу", "Встреча", "Meeting"), style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 8.dp))
                        Note(tr("Тек университет аумағында не адам көп жерде. Жеке қаржылық деректерді ешкімге бермеңіз.", "Только на территории университета или в людном месте. Никому не передавайте личные финансовые данные.", "Only on the university grounds or in a crowded place. Never share personal financial data."))
                    } }
                    item { LabeledCheck(tr("Ережелермен келісемін", "Согласен(на) с правилами", "I agree to the rules"), agree) { agree = it } }
                    item { ErrorText(err) }
                    item { SButton(tr("Жалғастыру", "Продолжить", "Continue"), { vm.accept() }, Modifier.fillMaxWidth(), enabled = agree) }
                }
                is PublishStep.Blocked -> item { BlockedCard(s.code, s.me, onOpen, onOpenWeb) }
                is PublishStep.Form -> {
                    item { Note(tr("Тек тегін: баға жазылмайды. Алушылар сізге Telegram-да жазады.", "Только бесплатно: цену не указывают. Получатели напишут вам в Telegram.", "Free only: no price. People will message you on Telegram.")) }
                    item { SField(f.title, { v -> vm.edit { it.copy(title = v.take(MarketLimits.TITLE)) } }, tr("Атауы", "Название", "Title")) }
                    item { Text(tr("Санаты", "Категория", "Category"), style = MaterialTheme.typography.labelMedium, color = Siva.c.muted) }
                    item { ChipRow { MarketCats.forEach { c -> Chip(c.t(lang), f.category == c.key, { vm.edit { it.copy(category = c.key) } }) } } }
                    item { Text(tr("Жағдайы", "Состояние", "Condition"), style = MaterialTheme.typography.labelMedium, color = Siva.c.muted) }
                    item { ChipRow { MarketConditions.forEach { c -> Chip(c.t(lang), f.condition == c.key, { vm.edit { it.copy(condition = c.key) } }) } } }
                    item { SField(f.desc, { v -> vm.edit { it.copy(desc = v.take(MarketLimits.DESC)) } }, tr("Сипаттама", "Описание", "Description"), singleLine = false, minLines = 3) }
                    item {
                        SField(f.pickup, { v -> vm.edit { it.copy(pickup = v.take(MarketLimits.PICKUP)) } }, tr("Қай жерден алуға болады", "Где забрать", "Where to pick it up"),
                            placeholder = tr("Мысалы: 4-корпус, кіреберіс", "Например: 4-й корпус, вход", "For example: building 4, the entrance"))
                    }
                    item { Note(tr("Нақты орынды тек кірген студенттер көреді.", "Точное место видят только вошедшие студенты.", "Only signed-in students see the exact place.")) }
                    item {
                        RowItem(tr("Фото қосу", "Добавить фото", "Add photos"), icon = SivaIcons.Image, tone = 4,
                            sub = tr("Фото жүктеу сайтта: алдымен затты жариялаңыз, не сайтта толтырыңыз", "Загрузка фото — на сайте: опубликуйте здесь без фото или заполните на сайте", "Photo upload is on the website: publish here without photos, or fill it in there"),
                            onClick = { onOpenWeb(WebRoutes.pathOf("market:new")) })
                    }
                    val me = (step as PublishStep.Form).me
                    item { Note(tr("Бүгін: ${me.today} / ${me.dailyLimit}. Зат тегін беріледі — баға жазылмайды.", "Сегодня: ${me.today} из ${me.dailyLimit}. Вещь отдаётся бесплатно — цену не указывают.", "Today: ${me.today} of ${me.dailyLimit}. The item is free: no price.")) }
                    item { ErrorText(err) }
                    item { SButton(tr("Жариялау", "Опубликовать", "Publish"), { vm.submit { id -> onOpen(CampusRoutes.market(id.toString())) } }, Modifier.fillMaxWidth(), enabled = f.canSend(), loading = busy) }
                }
            }
        }
    }
}

@Composable
private fun BlockedCard(code: String, me: MarketMe, onOpen: (String) -> Unit, onOpenWeb: (String) -> Unit) {
    val until = me.banUntil?.let { ymd(it) }
    val msg = when (code) {
        "consent_required" -> tr("Аккаунтты қолдану үшін келісім керек.", "Чтобы пользоваться аккаунтом, нужно согласие.", "You need to give consent to use the account.")
        "no_account" -> tr("Профильде университет көрсетілмеген. Баптаулар → «Аккаунтпен синхрондау» басыңыз.", "В профиле не указан университет. Нажмите Настройки → «Синхронизировать с аккаунтом».", "No university in the profile. Open Settings and sync with your account.")
        "no_username" -> tr("Сатып алушы сізге жаза алуы үшін Telegram-да username орнатыңыз. Сосын шығып, қайта кіріңіз — username жаңарады.", "Чтобы вам могли написать, установите username в Telegram. Затем выйдите и войдите снова — username обновится.", "Set a username in Telegram so people can message you, then sign out and in again.")
        "minor" -> tr("Зат жариялау 18 жастан бастап. Заттарды қарап, жариялаушыға жаза аласыз.", "Публиковать вещи можно с 18 лет. Смотреть вещи и писать авторам — можно.", "Publishing is for 18 and over. You can still browse and message the givers.")
        "banned" -> tr("Жариялау уақытша тоқтатылған${if (until != null) ": $until дейін" else ""}.", "Публикация временно приостановлена${if (until != null) ": до $until" else ""}.", "Publishing is paused${if (until != null) " until $until" else ""}.")
        "daily_limit" -> tr("Бүгінге шек: күніне ${me.dailyLimit} зат. Ертең қайталаңыз.", "Лимит на сегодня: ${me.dailyLimit} вещи в день. Попробуйте завтра.", "Today's limit: ${me.dailyLimit} items a day. Try again tomorrow.")
        else -> tr("Әзірге жариялау мүмкін емес.", "Пока опубликовать нельзя.", "You cannot publish yet.")
    }
    SCard(Modifier.fillMaxWidth()) {
        Text(msg, style = MaterialTheme.typography.bodyMedium, color = Siva.c.text)
        if (code == "no_account" || code == "no_username") SButton(tr("Баптауларға өту", "Открыть настройки", "Open settings"), { onOpenWeb(WebRoutes.pathOf("settings")) }, Modifier.padding(top = 10.dp), kind = BtnKind.Secondary)
    }
}

@Composable
private fun MarketMineScreen(onBack: () -> Unit, onOpen: (String) -> Unit, onSignIn: () -> Unit, vm: MarketMineViewModel = koinViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val busyId by vm.busyId.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val acct = vm.session.acct()
    val lang = LocalLang.current
    var confirm by remember { mutableStateOf<MarketItem?>(null) }
    val thanks = tr("Берілді. Рақмет!", "Отдано. Спасибо!", "Given. Thank you!")
    val badge = tr("Берілді! Сізге «Жомарт» белгісі берілді", "Отдано! Вам присвоен значок «Щедрый»", "Given! You earned the \"Generous\" badge")
    val extended = tr("30 күнге ұзартылды", "Продлено на 30 дней", "Extended by 30 days")
    val deleted = tr("Өшірілді", "Удалено", "Deleted")
    LaunchedEffect(acct) { if (acct == Acct.Ready) vm.refresh() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Менің заттарым", "Мои вещи", "My items"), onBack = onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (acct == Acct.Loading) item { Loading() }
            else if (acct != Acct.Ready) item { SignInCard(tr("Заттарыңызды көру үшін кіріңіз.", "Войдите, чтобы увидеть свои вещи.", "Sign in to see your items."), onSignIn) }
            else {
                item { SButton(tr("Зат беру", "Отдать вещь", "Give an item"), { onOpen(CampusRoutes.market("new")) }, Modifier.fillMaxWidth(), icon = SivaIcons.Plus) }
                msg?.let { m -> item { Notice(m) } }
                st.error?.let { e -> item { ErrorLine(e) } }
                val list = st.data
                if (list == null) { if (st.error == null) item { Loading() } }
                else if (list.isEmpty()) item { Empty(SivaIcons.Gift, tr("Сіз әлі зат жарияламадыңыз.", "Вы ещё ничего не публиковали.", "You have not published anything yet.")) }
                else items(list, key = { it.id }) { it ->
                    val editable = it.status == "active" || it.status == "reserved"
                    SCard(Modifier.fillMaxWidth()) {
                        Text(it.title, style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                        Text(listOf(labelOf(MarketCats, it.category, lang), agoDays(it.daysAgo, lang),
                            if (editable) tr("${ymd(it.expiresAt)} дейін", "до ${ymd(it.expiresAt)}", "until ${ymd(it.expiresAt)}") else "").filter { s -> s.isNotEmpty() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
                        val (sl, tone) = when (it.status) {
                            "active" -> tr("Белсенді", "Активно", "Active") to 2
                            "reserved" -> tr("Брондалды", "Забронировано", "Reserved") to 3
                            "given" -> tr("Берілді", "Отдано", "Given") to 2
                            "pending" -> tr("Тексерілуде", "На проверке", "Under review") to -1
                            "expired" -> tr("Мерзімі бітті", "Срок истёк", "Expired") to -1
                            else -> tr("Жасырылған", "Скрыто", "Hidden") to 1
                        }
                        Tag(sl, tone, Modifier.padding(top = 6.dp))
                        val note = when {
                            it.status == "hidden" && it.hiddenReason == "reports" -> tr("Шағымдар бойынша жасырылды — әкімші тексереді.", "Скрыто по жалобам — проверит администратор.", "Hidden after reports: an administrator will check.")
                            it.status == "hidden" -> tr("Әкімші жасырды.", "Скрыто администратором.", "Hidden by an administrator.")
                            it.status == "pending" -> tr("Жаңа аккаунттың алғашқы заты — әкімші қарағаннан кейін көрінеді.", "Первая вещь нового аккаунта — появится после проверки.", "A new account's first item appears after a check.")
                            it.status == "expired" -> tr("30 күн өтті. Әлі берсеңіз — қайта жариялаңыз.", "Прошло 30 дней. Если ещё отдаёте — опубликуйте заново.", "30 days passed. If you still give it away, publish it again.")
                            else -> ""
                        }
                        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = Modifier.padding(top = 6.dp))
                        if (editable) {
                            val busy = busyId == it.id
                            ChipRow {
                                SButton(if (it.status == "reserved") tr("Броннан алу", "Снять бронь", "Unreserve") else tr("Брондалды", "Забронировано", "Reserved"), { vm.toggleReserved(it) }, kind = BtnKind.Secondary, enabled = !busy)
                                SButton(tr("Берілді", "Отдано", "Given"), { vm.give(it, thanks, badge) }, icon = SivaIcons.Check, enabled = !busy)
                                SButton(tr("Ұзарту", "Продлить", "Extend"), { vm.extend(it, extended) }, kind = BtnKind.Ghost, enabled = !busy)
                                SButton(tr("Өшіру", "Удалить", "Delete"), { confirm = it }, kind = BtnKind.Danger, enabled = !busy)
                            }
                        }
                    }
                }
            }
        }
    }
    confirm?.let { item -> ConfirmDialog(tr("Затты өшіру керек пе?", "Удалить вещь?", "Delete the item?"), { vm.delete(item, deleted) }, { confirm = null }) }
}

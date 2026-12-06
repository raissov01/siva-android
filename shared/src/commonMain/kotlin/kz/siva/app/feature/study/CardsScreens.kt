package kz.siva.app.feature.study

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import kz.siva.app.ui.web.PlatformBackHandler
import org.koin.compose.viewmodel.koinViewModel

/** «Карточкалар»: the decks, making one from a lecture text, a deck's cards and the «Оқу» / «Емтихан режимі» pass.
    Answers the web views `cards`, `deck:<id>` and `study`. */
@Composable
fun CardsScreen(onBack: () -> Unit, onOpenWeb: (path: String) -> Unit = {}, vm: CardsViewModel = koinViewModel()) {
    var deckId by rememberSaveable { mutableStateOf<String?>(null) }
    val decks by vm.decks.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val up: () -> Unit = {
        if (session != null) {
            vm.endStudy()
        } else if (deckId != null) {
            deckId = null
        } else {
            onBack()
        }
    }
    PlatformBackHandler(enabled = session != null || deckId != null) { up() }
    Column(Modifier.fillMaxSize()) {
        TopBar(
            decks.firstOrNull { it.id == deckId }?.name ?: tr("Карточкалар", "Карточки", "Flashcards"),
            onBack = { up() },
        )
        CardsPane(vm, deckId, { deckId = it }, onOpenWeb)
    }
}

/** the cards content (no title bar): used by the Cards screen and the «Оқу құралдары» tab */
@Composable
internal fun CardsPane(vm: CardsViewModel, deckId: String?, setDeck: (String?) -> Unit, onOpenWeb: (String) -> Unit) {
    val decks by vm.decks.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val deck = decks.firstOrNull { it.id == deckId }
    val s = session
    when {
        s != null -> StudyPass(vm, s)
        deck != null -> DeckView(vm, deck, onDeleted = { setDeck(null) })
        else -> DeckList(vm, decks, setDeck, onOpenWeb)
    }
}

@Composable
private fun DeckList(vm: CardsViewModel, decks: List<Deck>, open: (String?) -> Unit, onOpenWeb: (String) -> Unit) {
    val lang = LocalLang.current
    var name by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var nameError by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    val fallback = tr("Жаңа жиын", "Новый набор", "New deck")
    LaunchedEffect(toast) { if (toast != null) { delay(2500); toast = null } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        toast?.let { t -> item { Notice(t) } }
        item {
            RowItem(
                tr("Квиз жасау", "Создать квиз", "Make a quiz"),
                sub = tr("Конспект жүктеу немесе мәтінді қою", "Загрузить конспект или вставить текст", "Upload notes or paste text"),
                icon = SivaIcons.Cards, onClick = { onOpenWeb("/quiz/new?notes=1") },
            )
        }
        if (decks.isEmpty()) {
            item { Empty(SivaIcons.Cards, tr("Әзірге жиын жоқ", "Пока нет наборов", "No decks yet")) }
        } else {
            items(decks, key = { it.id }) { d -> RowItem(d.name, sub = cardsText(d.cards.size, lang), icon = SivaIcons.Cards, onClick = { open(d.id) }) }
        }
        item {
            SCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Дәріс мәтінінен жасау", "Создать из текста лекции", "Make from lecture text"), style = MaterialTheme.typography.titleLarge, color = Siva.c.text)
                    Hint(
                        tr(
                            "«Термин — анықтама» немесе «Термин: анықтама» түріндегі жолдар карточкаға айналады.",
                            "Строки вида «Термин — определение» или «Термин: определение» превратятся в карточки.",
                            "Lines like “Term — definition” or “Term: definition” become cards.",
                        ),
                    )
                    SField(
                        name, { name = it; nameError = false }, tr("Жиын атауы", "Название набора", "Deck name"),
                        placeholder = tr("мысалы: Статистика, 3-апта", "например: Статистика, неделя 3", "e.g. Statistics, week 3"),
                        error = if (nameError) tr("Міндетті өріс", "Обязательное поле", "Required") else null,
                        modifier = Modifier.testTag("deck-name"),
                    )
                    SField(
                        text, { text = it }, tr("Мәтін", "Текст", "Text"), singleLine = false, minLines = 4,
                        placeholder = tr(
                            "Медиана — реттелген қатардың ортасындағы мән\nМода: ең жиі кездесетін мән",
                            "Медиана — значение в середине упорядоченного ряда\nМода: самое частое значение",
                            "Median — the middle value of an ordered series\nMode: the most frequent value",
                        ),
                        modifier = Modifier.testTag("deck-text"),
                    )
                    SButton(tr("Жиын құру", "Создать набор", "Create deck"), {
                        if (name.isBlank()) nameError = true
                        else {
                            val d = vm.createDeck(name, text, fallback)
                            toast = when (lang) {
                                kz.siva.app.core.Lang.KK -> "${d.cards.size} карточка қосылды"
                                kz.siva.app.core.Lang.RU -> "Добавлено карточек: ${d.cards.size}"
                                kz.siva.app.core.Lang.EN -> "Cards added: ${d.cards.size}"
                            }
                            name = ""; text = ""
                            open(d.id)
                        }
                    }, Modifier.fillMaxWidth().testTag("deck-create"), icon = SivaIcons.Plus)
                }
            }
        }
    }
}

@Composable
private fun DeckView(vm: CardsViewModel, deck: Deck, onDeleted: () -> Unit) {
    val c = Siva.c
    var q by remember(deck.id) { mutableStateOf("") }
    var a by remember(deck.id) { mutableStateOf("") }
    var qError by remember { mutableStateOf(false) }
    var aError by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    val added = tr("Қосылды", "Добавлено", "Added")
    LaunchedEffect(toast) { if (toast != null) { delay(2000); toast = null } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        toast?.let { t -> item { Notice(t) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SButton(tr("Оқу", "Учить", "Learn"), { vm.startStudy(deck.id, StudySession.LEARN) }, Modifier.weight(1f), icon = SivaIcons.Cards, enabled = deck.cards.isNotEmpty())
                SButton(
                    tr("Емтихан режимі", "Режим экзамена", "Exam mode"), { vm.startStudy(deck.id, StudySession.EXAM) }, Modifier.weight(1f),
                    kind = BtnKind.Secondary, icon = SivaIcons.Target, enabled = deck.cards.isNotEmpty(),
                )
            }
        }
        if (deck.cards.isEmpty()) {
            item { Empty(SivaIcons.Cards, tr("Карточка жоқ. Төменнен қосыңыз.", "Карточек нет. Добавьте ниже.", "No cards. Add one below.")) }
        } else {
            items(deck.cards.size, key = { it }) { i ->
                val card = deck.cards[i]
                RowItem(
                    card.q, sub = card.a + (if (!card.src.isNullOrEmpty()) " · " + card.src else ""),
                    trailing = {
                        IconButton(onClick = { vm.deleteCard(deck.id, i) }) {
                            SIcon(SivaIcons.Trash, tint = c.muted, contentDescription = tr("Жою", "Удалить", "Delete"))
                        }
                    },
                )
            }
        }
        item {
            SCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Карточка қосу", "Добавить карточку", "Add a card"), style = MaterialTheme.typography.titleMedium, color = c.text)
                    SField(
                        q, { q = it; qError = false }, tr("Сұрақ / термин", "Вопрос / термин", "Question / term"),
                        error = if (qError) tr("Міндетті өріс", "Обязательное поле", "Required") else null, modifier = Modifier.testTag("card-q"),
                    )
                    SField(
                        a, { a = it; aError = false }, tr("Жауап", "Ответ", "Answer"), singleLine = false, minLines = 2,
                        error = if (aError) tr("Міндетті өріс", "Обязательное поле", "Required") else null, modifier = Modifier.testTag("card-a"),
                    )
                    SButton(tr("Қосу", "Добавить", "Add"), {
                        qError = q.isBlank(); aError = a.isBlank()
                        if (vm.addCard(deck.id, q, a)) { q = ""; a = ""; toast = added }
                    }, Modifier.fillMaxWidth().testTag("card-add"), icon = SivaIcons.Plus)
                }
            }
        }
        item {
            SButton(tr("Жиынды жою", "Удалить набор", "Delete deck"), { confirm = true }, Modifier.fillMaxWidth(), kind = BtnKind.Danger, icon = SivaIcons.Trash)
        }
    }
    if (confirm) {
        ConfirmDialog(
            tr("Жиынды жою керек пе?", "Удалить набор?", "Delete this deck?"),
            onYes = { confirm = false; vm.deleteDeck(deck.id); onDeleted() }, onDismiss = { confirm = false },
        )
    }
}

/** the flat flip card: the web's .flash */
@Composable
internal fun FlashCard(eyebrow: String, text: String, hint: String?, cite: String?, onClick: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 200.dp).clip(shape).border(1.dp, c.line, shape).clickable(onClick = onClick).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Eyebrow(eyebrow)
        Text(text, style = MaterialTheme.typography.titleLarge, color = c.text, textAlign = TextAlign.Center)
        if (!cite.isNullOrEmpty()) Text(cite, style = MaterialTheme.typography.labelSmall, color = c.muted)
        if (hint != null) Hint(hint)
    }
}

@Composable
private fun StudyPass(vm: CardsViewModel, s: StudySession) {
    val c = Siva.c
    if (s.finished) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Eyebrow(if (s.mode == StudySession.EXAM) tr("Емтихан режимі", "Режим экзамена", "Exam mode") else tr("Оқу", "Учёба", "Study"))
            Text("${s.percent}%", style = MaterialTheme.typography.displaySmall, color = c.text)
            Text(
                tr("Бірінші реттен ${s.firstOk} / ${s.total} дұрыс", "С первого раза верно: ${s.firstOk} из ${s.total}", "Right on the first try: ${s.firstOk} of ${s.total}"),
                style = MaterialTheme.typography.bodyLarge, color = c.text,
            )
            Hint(
                if (s.wrong.isNotEmpty()) tr("Қате жауаптар қайталанды. Ертең тағы өтіп шығыңыз.", "Ошибки были повторены. Пройдите ещё раз завтра.", "Mistakes were repeated. Go through it again tomorrow.")
                else tr("Тамаша! Барлығын білесіз.", "Отлично! Вы знаете всё.", "Great! You know it all."),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SButton(tr("Қайта бастау", "Начать заново", "Start again"), { vm.startStudy(s.deckId, s.mode) }, Modifier.weight(1f))
                SButton(tr("Жиынға оралу", "К набору", "Back to the deck"), { vm.endStudy() }, Modifier.weight(1f), kind = BtnKind.Ghost)
            }
        }
        return
    }
    val card = s.queue.first()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Hint(tr("Қалды", "Осталось", "Left") + ": ${s.queue.size}")
            Hint(tr("Дұрыс", "Верно", "Right") + ": ${s.firstOk}")
        }
        FlashCard(
            eyebrow = if (s.flipped) tr("Жауап", "Ответ", "Answer") else tr("Сұрақ", "Вопрос", "Question"),
            text = if (s.flipped) card.a else card.q,
            hint = if (s.flipped) null else if (s.mode == StudySession.EXAM) tr("Алдымен ойша жауап беріңіз, сосын түртіңіз", "Сначала ответьте мысленно, затем нажмите", "Answer in your head first, then tap")
            else tr("Жауапты көру үшін түртіңіз", "Нажмите, чтобы увидеть ответ", "Tap to see the answer"),
            cite = null, onClick = { vm.flip() },
        )
        if (s.flipped) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SButton(tr("Қайталау керек", "Повторить", "Repeat"), { vm.grade(false) }, Modifier.weight(1f), kind = BtnKind.Danger, icon = SivaIcons.X)
                SButton(tr("Білемін", "Знаю", "I know"), { vm.grade(true) }, Modifier.weight(1f), icon = SivaIcons.Check)
            }
        }
        if (s.mode == StudySession.EXAM) {
            Hint(tr("Емтихан режимінде кеңес жоқ: қате жауаптар соңында қайта беріледі.", "В режиме экзамена нет подсказок: ошибки вернутся в конце.", "No hints in exam mode: mistakes come back at the end."))
        }
        LinkButton(tr("Аяқтау", "Закончить", "Finish"), { vm.endStudy() })
    }
}

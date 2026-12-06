package kz.siva.app.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kz.siva.app.core.LocalLang
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.services.rememberFilePicker
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/* The sheets of «Студент ағыны» (social.tsx): the ⋯ menu, report (with the crisis card after «self-harm»), appeal,
   hidden authors, the composer. Material's bottom sheet in the app's flat colours, as Sections.kt uses it. */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Siva.c
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface,
        shape = RoundedCornerShape(topStart = Radii.r, topEnd = Radii.r), tonalElevation = 0.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, sub: String? = null, danger: Boolean = false, tag: String = "", onClick: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.r)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).border(1.dp, c.line, shape).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 10.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        SIcon(icon, tint = if (danger) c.danger else c.muted, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) c.danger else c.text, style = MaterialTheme.typography.titleSmall)
            if (sub != null) Text(sub, color = c.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Head(text: String) = Text(text, color = Siva.c.text, style = MaterialTheme.typography.titleLarge)

/** the ⋯ menu: copy the link, «Қызық емес», hide the author, report (others' items), delete (own) */
@Composable
fun ItemMenuSheet(target: String, mine: Boolean, onDismiss: () -> Unit, onCopyLink: (() -> Unit)?, onNotInterested: (() -> Unit)?,
                  muteLabel: String?, onMute: () -> Unit, onReport: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val lang = LocalLang.current
    SocialSheet(onDismiss) {
        Head(if (target == "post") lang.t("Жазба", "Запись", "Post") else lang.t("Пікір", "Комментарий", "Comment"))
        if (onCopyLink != null) MenuRow(SivaIcons.Copy, lang.t("Сілтемені көшіру", "Копировать ссылку", "Copy link")) { onDismiss(); onCopyLink() }
        if (onNotInterested != null && !mine) MenuRow(SivaIcons.X, lang.t("Қызық емес", "Не интересно", "Not interested"),
            lang.t("Мұндай жазбалар азырақ ұсынылады", "Такие записи будут предлагаться реже", "Posts like this will be suggested less")) { onDismiss(); onNotInterested() }
        if (!mine && muteLabel != null) MenuRow(SivaIcons.Shield, muteLabel, tag = "sf-mute") { onDismiss(); onMute() }
        if (!mine) MenuRow(SivaIcons.Flag, lang.t("Шағымдану", "Пожаловаться", "Report"), tag = "sf-report") { onReport() }
        else MenuRow(SivaIcons.Trash, lang.t("Өшіру", "Удалить", "Delete"), danger = true, tag = "sf-delete") { confirm = true }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = Siva.c.surface, tonalElevation = 0.dp,
        text = { Text(if (target == "post") lang.t("Жазбаны өшіру керек пе?", "Удалить запись?", "Delete the post?") else lang.t("Пікірді өшіру керек пе?", "Удалить комментарий?", "Delete the comment?"), color = Siva.c.text) },
        confirmButton = { LinkButton(lang.t("Өшіру", "Удалить", "Delete"), { confirm = false; onDismiss(); onDelete() }, color = Siva.c.danger) },
        dismissButton = { LinkButton(lang.t("Бас тарту", "Отмена", "Cancel"), { confirm = false }) },
    )
}

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.sm)).clickable(role = Role.RadioButton, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).clip(CircleShape).border(1.dp, if (selected) c.primary else c.lineStrong, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(c.primary))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, color = c.text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** after a «self-harm» report: whom to call (the card promises only the review) */
@Composable
fun ColumnScope.CrisisCard(onClose: () -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    val lines = mapOf(
        "150" to ("Балалар мен жасөспірімдерге арналған ұлттық сенім телефоны" to "Национальный телефон доверия для детей и молодёжи"),
        "111" to ("Отбасы, әйелдер мен балалар мәселелері бойынша байланыс орталығы" to "Контакт-центр по вопросам семьи, женщин и детей"),
        "112" to ("Төтенше жағдай: өмірге қауіп болса" to "Экстренная служба: если есть угроза жизни"),
    )
    Head(lang.t("Шағымыңыз қабылданды", "Ваша жалоба принята", "Your report was received"))
    Text(lang.t("Модератор тез арада қарайды. Егер біреу қазір қауіпте болса, күтпеңіз — осы нөмірлерге хабарласыңыз:", "Модератор скоро проверит запись. Если кому-то угрожает опасность прямо сейчас, не ждите — позвоните:",
        "A moderator will check soon. If someone is in danger right now, do not wait — call:"), color = c.text, style = MaterialTheme.typography.bodyMedium)
    for (n in KZ_HELPLINES) {
        val l = lines.getValue(n)
        MenuRow(SivaIcons.Bell, n, lang.t(l.first, l.second, l.second), tag = "sf-helpline-$n") { platform.openUrl("tel:$n") }
    }
    Text(lang.t("Досыңызға жазып, жанында болыңыз. Модераторлар тәулік бойы кезекшілік етпейді.", "Напишите другу и побудьте рядом. Модераторы не дежурят круглосуточно.",
        "Write to your friend and stay close. Moderators are not on duty around the clock."), color = c.muted, style = MaterialTheme.typography.bodySmall)
    SButton(lang.t("Жабу", "Закрыть", "Close"), onClose, Modifier.fillMaxWidth())
}

@Composable
fun ReportSheet(state: SheetState, onDismiss: () -> Unit, onSend: (reason: String, note: String) -> Unit) {
    val lang = LocalLang.current
    var reason by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(state.done) { if (state.done) onDismiss() }
    SocialSheet(onDismiss) {
        if (state.crisis) { CrisisCard(onDismiss); return@SocialSheet }
        Head(lang.t("Шағымдану", "Пожаловаться", "Report"))
        for (k in REPORT_REASONS) {
            val tx = REASON_TEXT.getValue(k)
            RadioRow(lang.t(tx.first, tx.second, tx.second), reason == k) { reason = k }
        }
        SField(note, { note = it.take(SocialRules.note) }, lang.t("Толығырақ (міндетті емес)", "Подробнее (необязательно)", "Details (optional)"), singleLine = false, minLines = 2)
        Text(lang.t("Шағымданушының аты авторға ешқашан айтылмайды.", "Автор никогда не узнает, кто пожаловался.", "The author never learns who reported."), color = Siva.c.muted, style = MaterialTheme.typography.bodySmall)
        state.error?.let { Notice(it, danger = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SButton(lang.t("Бас тарту", "Отмена", "Cancel"), onDismiss, Modifier.weight(1f), kind = BtnKind.Ghost)
            SButton(lang.t("Жіберу", "Отправить", "Send"), { onSend(reason, note) }, Modifier.weight(1f).testTag("sf-report-send"), enabled = reason.isNotEmpty(), loading = state.busy)
        }
    }
}

@Composable
fun AppealSheet(state: SheetState, onDismiss: () -> Unit, onSend: (note: String) -> Unit) {
    val lang = LocalLang.current
    var note by remember { mutableStateOf("") }
    LaunchedEffect(state.done) { if (state.done) onDismiss() }
    SocialSheet(onDismiss) {
        Head(lang.t("Қайта қарауды сұрау", "Попросить пересмотреть", "Ask for a review"))
        Text(lang.t("Әр шешімге бір рет. Неге қате деп ойлайсыз — қысқаша жазыңыз.", "Один раз на решение. Коротко напишите, почему считаете его ошибкой.", "Once per decision. Briefly say why you think it is wrong."),
            color = Siva.c.muted, style = MaterialTheme.typography.bodySmall)
        SField(note, { note = it.take(SocialRules.note) }, lang.t("Түсіндірме (міндетті емес)", "Пояснение (необязательно)", "Explanation (optional)"), singleLine = false, minLines = 2)
        state.error?.let { Notice(it, danger = true) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SButton(lang.t("Бас тарту", "Отмена", "Cancel"), onDismiss, Modifier.weight(1f), kind = BtnKind.Ghost)
            SButton(lang.t("Жіберу", "Отправить", "Send"), { onSend(note) }, Modifier.weight(1f), loading = state.busy)
        }
    }
}

/** «Жасырылғандар»: the channels and students the viewer hid, each with «Қайтару» */
@Composable
fun MutesSheet(state: MutesUi, onDismiss: () -> Unit, onRetry: () -> Unit, onRestore: (SocialMute) -> Unit) {
    val lang = LocalLang.current
    val c = Siva.c
    SocialSheet(onDismiss) {
        Head(lang.t("Жасырылғандар", "Скрытые", "Hidden"))
        Text(lang.t("Бұл арналар мен пайдаланушылардың жазбалары сіздің лентаңызда көрсетілмейді.", "Записи этих каналов и пользователей не показываются в вашей ленте.",
            "Posts of these channels and users are not shown in your feed."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        val list = state.list
        when {
            state.error != null && list == null -> { Notice(state.error.message, danger = !state.error.offline); SButton(lang.t("Қайталау", "Повторить", "Retry"), onRetry, kind = BtnKind.Ghost) }
            list == null -> Loading()
            list.isEmpty() -> Text(lang.t("Жасырылған арна не пайдаланушы жоқ. Оны жазбаның ⋯ мәзірінен жасауға болады.", "Скрытых каналов и пользователей нет. Скрыть можно в меню ⋯ у записи.",
                "No hidden channels or users. You can hide one from a post's ⋯ menu."), color = c.muted, style = MaterialTheme.typography.bodySmall)
            else -> list.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(SocialAuthor(m.type, m.name, m.handle, m.avatarUrl, false), small = true)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, color = c.text, style = MaterialTheme.typography.titleSmall)
                        Text(if (m.type == "channel") lang.t("Арна", "Канал", "Channel") else lang.t("Пайдаланушы", "Пользователь", "User"), color = c.muted, style = MaterialTheme.typography.labelSmall)
                    }
                    SButton(lang.t("Қайтару", "Вернуть", "Restore"), { onRestore(m) }, kind = BtnKind.Ghost, enabled = state.busy != m.id)
                }
            }
        }
        SButton(lang.t("Жабу", "Закрыть", "Close"), onDismiss, Modifier.fillMaxWidth(), kind = BtnKind.Secondary)
    }
}

private fun mimeOf(name: String, given: String): String {
    if (given.startsWith("image/")) return if (given == "image/jpg") "image/jpeg" else given
    return when (name.substringAfterLast('.', "").lowercase()) { "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; else -> given }
}

/** «Жаңа пост» */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposerSheet(ui: ComposerUi, topics: List<SocialTopic>, onDismiss: () -> Unit, onEdit: ((PostDraft) -> PostDraft) -> Unit, onDiscard: () -> Unit,
                  onUpload: (ByteArray, String, String) -> Unit, onRemovePic: (String) -> Unit, onSubmit: () -> Unit) {
    val lang = LocalLang.current
    val c = Siva.c
    val picker = rememberFilePicker(listOf("image/jpeg", "image/png", "image/webp"), maxBytes = SocialRules.imageBytes) { f -> if (f != null) onUpload(f.bytes, f.name, mimeOf(f.name, f.mime)) }
    SocialSheet(onDismiss) {
        if (ui.pending) {
            Head(lang.t("Жазба модерацияда", "Запись на модерации", "The post is in moderation"))
            Text(lang.t("Модератор тексерген соң жазбаңыз лентада бәріне көрінеді. Әзірге оны тек сіз көресіз.", "После проверки модератором запись появится в ленте для всех. Пока её видите только вы.",
                "After a moderator checks it, everyone will see your post in the feed. For now only you see it."), color = c.text, style = MaterialTheme.typography.bodyMedium)
            SButton(lang.t("Түсінікті", "Понятно", "Got it"), onDismiss, Modifier.fillMaxWidth())
            return@SocialSheet
        }
        val d = ui.draft
        val lock = trustLock(ui.me)
        val linkLocked = lock?.links == true
        val imagesLocked = lock?.images == true
        val sendable = if (linkLocked) d.copy(link = "") else d
        val issues = draftIssues(sendable, ui.pics.size, ui.uploading)
        fun show(k: String) = issues.contains(k) && (ui.tried || (k == "link" && d.link.isNotBlank()) || k == "body_long" || k == "title" || k == "poll_long" || k == "poll_dup")
        Head(lang.t("Жаңа пост", "Новый пост", "New post"))
        Text(lang.t("Тақырып", "Тема", "Topic"), color = c.muted, style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            topics.forEach { t -> Chip(topicTitle(t, lang), d.topic == t.slug, { onEdit { it.copy(topic = t.slug) } }) }
        }
        if (show("topic")) Text(lang.t("Тақырыпты таңдаңыз", "Выберите тему", "Choose a topic"), color = c.danger, style = MaterialTheme.typography.bodySmall)
        SField(d.title, { v -> onEdit { it.copy(title = v) } }, lang.t("Тақырыбы (міндетті емес)", "Заголовок (необязательно)", "Title (optional)"),
            error = if (show("title")) lang.t("Тақырыбы ${SocialRules.title} таңбадан аспасын", "Заголовок не длиннее ${SocialRules.title} символов", "Title at most ${SocialRules.title} characters") else null)
        val n = d.body.trim().length
        SField(d.body, { v -> onEdit { it.copy(body = v.take(SocialRules.body + 100)) } }, lang.t("Мәтін", "Текст", "Text"), singleLine = false, minLines = 5,
            error = when {
                show("body_short") -> lang.t("Мәтін кемінде ${SocialRules.bodyMin} таңба болсын", "Текст не короче ${SocialRules.bodyMin} символов", "Text at least ${SocialRules.bodyMin} characters")
                show("body_long") -> lang.t("Мәтін ${SocialRules.body} таңбадан аспасын", "Текст не длиннее ${SocialRules.body} символов", "Text at most ${SocialRules.body} characters")
                else -> null
            })
        Text("$n / ${SocialRules.body}", color = if (n > SocialRules.body) c.danger else c.muted, style = MaterialTheme.typography.labelSmall)
        if (lock != null) Notice(if (lock.demoted) {
            when {
                lock.links && lock.images -> lang.t("Модератор жазбаңызды өшіргендіктен ${lock.days} күн ішінде сілтеме мен сурет қосуға болмайды.", "Модератор удалил вашу запись, поэтому ещё ${lock.days} дн. нельзя добавлять ссылки и изображения.", "A moderator removed your post, so for ${lock.days} more days you cannot add links or images.")
                lock.links -> lang.t("Модератор жазбаңызды өшіргендіктен ${lock.days} күн ішінде сілтеме қосуға болмайды.", "Модератор удалил вашу запись, поэтому ещё ${lock.days} дн. нельзя добавлять ссылки.", "A moderator removed your post, so for ${lock.days} more days you cannot add links.")
                else -> lang.t("Модератор жазбаңызды өшіргендіктен ${lock.days} күн ішінде сурет қосуға болмайды.", "Модератор удалил вашу запись, поэтому ещё ${lock.days} дн. нельзя добавлять изображения.", "A moderator removed your post, so for ${lock.days} more days you cannot add images.")
            }
        } else {
            when {
                lock.links && lock.images -> lang.t("Жаңа аккаунтта сілтеме мен сурет жоқ. Ашылады: ${lock.days} күннен және ${lock.comments} пікір жариялағаннан кейін.", "В новом аккаунте нет ссылок и изображений. Откроется через ${lock.days} дн. и после ${lock.comments} опубликованных комментариев.", "A new account has no links or images. They open in ${lock.days} days and after ${lock.comments} published comments.")
                lock.links -> lang.t("Жаңа аккаунтта сілтеме жоқ. Ашылады: ${lock.days} күннен және ${lock.comments} пікір жариялағаннан кейін.", "В новом аккаунте нет ссылок. Откроются через ${lock.days} дн. и после ${lock.comments} опубликованных комментариев.", "A new account has no links. They open in ${lock.days} days and after ${lock.comments} published comments.")
                else -> lang.t("Жаңа аккаунтта сурет жоқ. Ашылады: ${lock.days} күннен және ${lock.comments} пікір жариялағаннан кейін.", "В новом аккаунте нет изображений. Откроются через ${lock.days} дн. и после ${lock.comments} опубликованных комментариев.", "A new account has no images. They open in ${lock.days} days and after ${lock.comments} published comments.")
            }
        })
        SField(d.link, { v -> onEdit { it.copy(link = v) } }, lang.t("Сілтеме (міндетті емес)", "Ссылка (необязательно)", "Link (optional)"), keyboard = KeyboardType.Uri,
            placeholder = "https://", enabled = !(linkLocked && d.link.isEmpty()),
            error = if (show("link")) lang.t("Сілтеме https:// деп басталып, кодталған түрі 500 таңбадан аспауы керек (кирилл әріптері ұзартады)", "Ссылка должна начинаться с https://, а в закодированном виде быть не длиннее 500 символов (кириллица удлиняет)", "The link must start with https:// and be at most 500 characters encoded (Cyrillic makes it longer)") else null)
        if (linkLocked && d.link.isNotEmpty()) Text(lang.t("Сілтеме жарияланбайды: оны өшіре аласыз.", "Ссылка не будет опубликована: её можно стереть.", "The link will not be published: you can erase it."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        Text(lang.t("Суреттер (${SocialRules.images}-ке дейін)", "Изображения (до ${SocialRules.images})", "Images (up to ${SocialRules.images})"), color = c.muted, style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(Radii.sm)
            ui.pics.forEachIndexed { i, p ->
                Box(Modifier.size(72.dp).clip(shape).border(1.dp, c.line, shape)) {
                    BytesImage(p.bytes, lang.t("${i + 1}-сурет", "Изображение ${i + 1}", "Image ${i + 1}"), Modifier.size(72.dp))
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(CircleShape).background(c.surface).border(1.dp, c.line, CircleShape)
                        .clickable(role = Role.Button) { onRemovePic(p.id) }, contentAlignment = Alignment.Center) {
                        SIcon(SivaIcons.X, tint = c.text, size = 14.dp, contentDescription = lang.t("${i + 1}-суретті алып тастау", "Убрать изображение ${i + 1}", "Remove image ${i + 1}"))
                    }
                }
            }
            if (ui.pics.size + ui.uploading < SocialRules.images && !imagesLocked) {
                Column(Modifier.size(72.dp).clip(shape).border(1.dp, c.lineStrong, shape).clickable(role = Role.Button, enabled = ui.uploading == 0) { picker() },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    SIcon(SivaIcons.Camera, tint = c.muted, size = 22.dp)
                    Text(if (ui.uploading > 0) lang.t("Жүктелуде…", "Загрузка…", "Uploading…") else lang.t("Қосу", "Добавить", "Add"), color = c.muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (d.poll) {
            val opts = pollInputs(d)
            Text(lang.t("Сауалнама", "Опрос", "Poll"), color = c.muted, style = MaterialTheme.typography.labelMedium)
            opts.forEachIndexed { i, o ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SField(o, { v -> onEdit { it.copy(options = pollInputs(it).mapIndexed { j, x -> if (j == i) v else x }) } }, lang.t("${i + 1}-нұсқа", "Вариант ${i + 1}", "Option ${i + 1}"),
                        modifier = Modifier.weight(1f), error = if (o.trim().length > SocialRules.pollOption) "${o.trim().length} / ${SocialRules.pollOption}" else null)
                    if (opts.size > SocialRules.pollMin) LinkButton(lang.t("Алып тастау", "Убрать", "Remove"), { onEdit { it.copy(options = pollInputs(it).filterIndexed { j, _ -> j != i }) } })
                }
            }
            if (opts.size < SocialRules.pollMax) SButton(lang.t("Нұсқа қосу", "Добавить вариант", "Add option"), { onEdit { it.copy(options = pollInputs(it) + "") } }, kind = BtnKind.Ghost, icon = SivaIcons.Plus)
            Text(lang.t("Ұзақтығы", "Длительность", "Duration"), color = c.muted, style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (k in POLL_DAYS) Chip(when (k) { 1 -> lang.t("1 күн", "1 день", "1 day"); 3 -> lang.t("3 күн", "3 дня", "3 days"); else -> lang.t("7 күн", "7 дней", "7 days") }, pollDays(d) == k, { onEdit { it.copy(days = k) } })
            }
            if (show("poll_few")) Text(lang.t("Кемінде екі нұсқа жазыңыз", "Заполните хотя бы два варианта", "Fill in at least two options"), color = c.danger, style = MaterialTheme.typography.bodySmall)
            if (show("poll_long")) Text(lang.t("Әр нұсқа ${SocialRules.pollOption} таңбадан аспасын", "Каждый вариант не длиннее ${SocialRules.pollOption} символов", "Each option at most ${SocialRules.pollOption} characters"), color = c.danger, style = MaterialTheme.typography.bodySmall)
            if (show("poll_dup")) Text(lang.t("Нұсқалар қайталанбасын", "Варианты не должны повторяться", "Options must not repeat"), color = c.danger, style = MaterialTheme.typography.bodySmall)
            Text(lang.t("Әр студент бір рет дауыс береді, дауысты өзгертуге болмайды. Нәтижені дауыс бергендер мен сіз көресіз.", "Каждый студент голосует один раз, без изменения голоса. Результаты видят проголосовавшие и вы.",
                "Each student votes once, without changing the vote. Voters and you see the results."), color = c.muted, style = MaterialTheme.typography.bodySmall)
            LinkButton(lang.t("Сауалнаманы алып тастау", "Убрать опрос", "Remove the poll"), { onEdit { it.copy(poll = false) } })
        } else SButton(lang.t("Сауалнама қосу", "Добавить опрос", "Add a poll"), { onEdit { it.copy(poll = true) } }, kind = BtnKind.Ghost, icon = SivaIcons.Chart)
        Text(lang.t("Жеке деректер, қорлау, жарнама жоқ. Кейбір жазбалар модерациядан кейін шығады.", "Без личных данных, оскорблений и рекламы. Некоторые записи выходят после модерации.",
            "No personal data, insults or ads. Some posts appear after moderation."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        FeedRules()
        ui.me?.let { me ->
            Text(lang.t("Бүгін қалды: ${me.limits.postsLeft} / ${me.limits.postsPerDay} пост", "Сегодня осталось: ${me.limits.postsLeft} из ${me.limits.postsPerDay} постов", "Left today: ${me.limits.postsLeft} of ${me.limits.postsPerDay} posts") +
                if (me.postsHeld) ". " + lang.t("Алғашқы жазбалар модератор тексергеннен кейін шығады.", "Первые записи выходят после проверки модератором.", "First posts appear after a moderator checks them.") else "",
                color = c.text, style = MaterialTheme.typography.bodySmall)
        }
        if (d != PostDraft() || ui.pics.isNotEmpty()) LinkButton(lang.t("Черновикті өшіру", "Удалить черновик", "Discard the draft"), onDiscard)
        ui.error?.let { Notice(it, danger = true) }
        SButton(lang.t("Жариялау", "Опубликовать", "Publish"), onSubmit, Modifier.fillMaxWidth().testTag("sf-publish"),
            enabled = !(ui.uploading > 0 || (ui.me != null && ui.me.limits.postsLeft < 1)), loading = ui.busy)
    }
}

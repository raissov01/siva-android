package kz.siva.app.feature.social

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.nowMs
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/* Pieces of «Студент ағыны» shared by the feed and the post page (social.tsx): author line, body with links, images,
   deadline badge, poll, reactions of the viewer's variant, the moderation note, the post card, the toast. Flat: solid
   fills and 1px lines only. */

fun topicTitle(t: SocialTopicRef, lang: Lang): String = when (lang) { Lang.KK -> t.titleKk.ifBlank { t.titleRu }; else -> t.titleRu.ifBlank { t.titleKk } }
fun topicTitle(t: SocialTopic, lang: Lang): String = topicTitle(SocialTopicRef(t.slug, t.titleKk, t.titleRu), lang)

@Composable
fun agoText(iso: String): String {
    val lang = LocalLang.current
    return when (val r = relTime(iso, nowMs())) {
        RelTime.Now -> lang.t("қазір", "сейчас", "now")
        is RelTime.Min -> lang.t("${r.n} мин", "${r.n} мин", "${r.n} min")
        is RelTime.H -> lang.t("${r.n} сағ", "${r.n} ч", "${r.n} h")
        is RelTime.D -> lang.t("${r.n} күн", "${r.n} дн.", "${r.n} d")
        is RelTime.Date -> AlmatyDate.fDate(AlmatyDate.today(r.at), lang)
    }
}

private fun isGone(a: SocialAuthor) = a.name == "[deleted]"

/** the picture when it is ours, otherwise the first letter of the name (students never have one) */
@Composable
fun Avatar(a: SocialAuthor, small: Boolean = false) {
    val c = Siva.c
    val size = if (small) 28.dp else 36.dp
    val src = if (isGone(a)) null else ownMedia(a.avatarUrl)
    val letter = if (isGone(a)) "?" else a.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    val shape = CircleShape
    Box(Modifier.size(size).clip(shape).background(if (a.type == "channel") c.primarySoft else c.surface2).border(1.dp, c.line, shape), contentAlignment = Alignment.Center) {
        if (src != null) RemoteImage(src, null, Modifier.size(size))
        else Text(letter, color = if (a.type == "channel") c.primary else c.muted, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
fun AuthorName(a: SocialAuthor) {
    val c = Siva.c
    if (isGone(a)) { Text(tr("Жойылған", "Удалено", "Deleted"), color = c.muted, style = MaterialTheme.typography.labelLarge); return }
    val v = if (a.type == "channel") tr("Расталған арна", "Проверенный канал", "Verified channel") else tr("Расталған студент", "Подтверждённый студент", "Verified student")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(a.name, color = c.text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (a.verified) { Spacer(Modifier.width(4.dp)); SIcon(SivaIcons.Badge, tint = c.primary, size = 14.dp, contentDescription = v) }
    }
}

/** plain text with clickable links (opened in the phone's browser) */
@Composable
fun Linked(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, muted: Boolean = false) {
    val c = Siva.c
    val platform = LocalPlatform.current
    val styles = TextLinkStyles(SpanStyle(color = c.primary, textDecoration = TextDecoration.Underline))
    val s = remember(text, c) {
        buildAnnotatedString {
            for (seg in splitLinks(text)) when (seg) {
                is Segment.Text -> append(seg.v)
                is Segment.Link -> withLink(LinkAnnotation.Url(seg.href, styles) { platform.openUrl(seg.href) }) { append(seg.v) }
            }
        }
    }
    Text(s, modifier, color = if (muted) c.muted else c.text, style = MaterialTheme.typography.bodyMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Body(text: String, clamp: Boolean, onOpened: () -> Unit = {}) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    val long = clamp && needsClamp(text)
    Linked(text, maxLines = if (long && !open) 6 else Int.MAX_VALUE)
    if (long) LinkButton(if (open) tr("жасыру", "свернуть", "show less") else tr("толығырақ", "подробнее", "more"), { if (!open) onOpened(); open = !open })
}

@Composable
fun Images(post: SocialPost) {
    val list = post.images.mapNotNull { im -> ownMedia(im.url)?.let { it to im } }.take(SocialRules.images)
    if (list.isEmpty()) return
    val lang = LocalLang.current
    val shape = RoundedCornerShape(Radii.sm)
    if (list.size == 1) {
        val (src, im) = list[0]
        val ratio = if (im.w > 0 && im.h > 0) (im.w.toFloat() / im.h).coerceIn(0.6f, 2f) else 1.5f
        RemoteImage(src, lang.t("1-сурет", "Изображение 1", "Image 1"), Modifier.fillMaxWidth().aspectRatio(ratio).clip(shape).border(1.dp, Siva.c.line, shape))
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { i, (src, _) ->
                    val n = r * 2 + i + 1
                    RemoteImage(src, lang.t("$n-сурет", "Изображение $n", "Image $n"), Modifier.weight(1f).aspectRatio(1f).clip(shape).border(1.dp, Siva.c.line, shape))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun DeadlineBadge(ymd: String?) {
    val d = deadlineDays(ymd, almatyYmd(nowMs())) ?: return
    val lang = LocalLang.current
    val date = runCatching { AlmatyDate.fDate(LocalDate.parse(ymd!!), lang) }.getOrDefault(ymd ?: "")
    Tag(if (d == 0) lang.t("Мерзімі бүгін, $date", "Срок сегодня, $date", "Due today, $date") else lang.t("Мерзімі $date, $d күн қалды", "Срок $date, осталось $d дн.", "Due $date, $d days left"),
        tone = if (d <= 3) 1 else 3)
}

/** three dots (the web's ⋯ icon; drawn, not a glyph) */
@Composable
fun DotsButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Siva.c
    Row(modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { Box(Modifier.size(4.dp).clip(CircleShape).background(c.muted)) }
    }
}

@Composable
private fun ActBtn(label: String, onClick: () -> Unit, pressed: Boolean = false, content: @Composable () -> Unit) {
    Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(Radii.pill)).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) { content() }
}

/** the reaction control of the viewer's A/B variant: ▲ score ▼ (votes) or ♥ count (likes); `readOnly` (the write kill
    switch) shows the counts only */
@Composable
fun Reactions(variant: String, up: Int, down: Int, likes: Int, vote: Int, liked: Boolean, onReact: (ReactAction) -> Unit, small: Boolean = false, readOnly: Boolean = false) {
    val c = Siva.c
    val s = if (small) 16.dp else 18.dp
    val v = reactionView(variant, up, down, likes, vote, liked)
    val num = MaterialTheme.typography.labelMedium
    when (v) {
        is ReactionView.Votes -> if (readOnly) {
            Text(v.score.toString(), color = c.text, style = num, modifier = Modifier.padding(horizontal = 8.dp).semantics { contentDescription = "${v.score}" })
        } else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("sf-votes")) {
            ActBtn(tr("Жоғары дауыс", "Голос за", "Upvote"), { onReact(ReactAction.Vote(nextVote(v.vote, 1))) }, v.vote == 1) {
                SIcon(SivaIcons.Chev, Modifier.rotate(-90f), tint = if (v.vote == 1) c.primary else c.muted, size = s)
            }
            Text(v.score.toString(), color = if (v.vote != 0) c.primary else c.text, style = num)
            ActBtn(tr("Төмен дауыс", "Голос против", "Downvote"), { onReact(ReactAction.Vote(nextVote(v.vote, -1))) }, v.vote == -1) {
                SIcon(SivaIcons.Chev, Modifier.rotate(90f), tint = if (v.vote == -1) c.danger else c.muted, size = s)
            }
        }
        is ReactionView.Likes -> if (readOnly) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            SIcon(SivaIcons.Heart, tint = c.muted, size = s); Spacer(Modifier.width(4.dp)); Text(v.likes.toString(), color = c.text, style = num)
        } else ActBtn(tr("Ұнату, ${v.likes}", "Нравится, ${v.likes}", "Like, ${v.likes}"), { onReact(ReactAction.Like(!v.liked)) }, v.liked) {
            SIcon(SivaIcons.Heart, Modifier.testTag("sf-like"), tint = if (v.liked) c.heart else c.muted, size = s); Spacer(Modifier.width(4.dp))
            Text(v.likes.toString(), color = if (v.liked) c.heart else c.text, style = num)
        }
    }
}

/** A post's poll: the results once the server sends the counts, otherwise the choice (signed-in, published, writable). */
@Composable
fun PollBlock(post: SocialPost, signedIn: Boolean, writable: Boolean, busy: Boolean, onVote: (Long) -> Unit, onSignIn: () -> Unit) {
    val poll = post.poll ?: return
    if (poll.options.isEmpty()) return
    val c = Siva.c
    val lang = LocalLang.current
    val left = pollLeft(poll, nowMs())
    val status = when {
        left == null -> lang.t("Аяқталды", "Завершён", "Closed")
        left.unit == "d" -> lang.t("${left.n} күн қалды", "Осталось ${left.n} дн.", "${left.n} d left")
        left.unit == "h" -> lang.t("${left.n} сағ қалды", "Осталось ${left.n} ч", "${left.n} h left")
        else -> lang.t("${left.n} мин қалды", "Осталось ${left.n} мин", "${left.n} min left")
    }
    val shape = RoundedCornerShape(Radii.sm)
    when (val v = pollView(poll)) {
        is PollView.Results -> Column(Modifier.fillMaxWidth().testTag("sf-poll-results"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in v.rows) {
                Box(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(shape).border(1.dp, if (r.mine) c.primary else c.line, shape)) {
                    Box(Modifier.matchParentSize()) {
                        if (r.pct > 0) Box(Modifier.fillMaxHeight().fillMaxWidth(r.pct / 100f).background(if (r.lead) c.primarySoft else c.surface2))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (r.mine) { SIcon(SivaIcons.Check, tint = c.primary, size = 14.dp, contentDescription = lang.t("(сіздің таңдауыңыз)", "(ваш выбор)", "(your choice)")); Spacer(Modifier.width(6.dp)) }
                        Text(r.text, color = c.text, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (r.lead) FontWeight.SemiBold else FontWeight.Normal), modifier = Modifier.weight(1f))
                        Text("${r.pct}%", color = c.text, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Text(lang.t("${v.total} дауыс", "Голосов: ${v.total}", "${v.total} votes") + " · " + (if (v.closed || left == null) lang.t("Аяқталды", "Завершён", "Closed") else status),
                color = c.muted, style = MaterialTheme.typography.labelSmall)
        }
        is PollView.Choose -> {
            var pick by remember(post.id) { mutableStateOf<Long?>(null) }
            val open = post.status == "published" && left != null && writable
            Column(Modifier.fillMaxWidth().testTag("sf-poll"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (o in v.options) {
                    val sel = pick == o.id
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).border(1.dp, if (sel) c.primary else c.line, shape)
                        .clickable(enabled = open && signedIn && !busy, role = Role.RadioButton) { pick = o.id }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).clip(CircleShape).border(1.dp, if (sel) c.primary else c.lineStrong, CircleShape), contentAlignment = Alignment.Center) {
                            if (sel) Box(Modifier.size(10.dp).clip(CircleShape).background(c.primary))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(o.text, color = c.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(status, color = c.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    if (open) {
                        if (signedIn) SButton(if (busy) lang.t("Жіберілуде…", "Отправка…", "Sending…") else lang.t("Дауыс беру", "Проголосовать", "Vote"),
                            { pick?.let(onVote) }, kind = BtnKind.Secondary, enabled = pick != null && !busy)
                        else SButton(lang.t("Дауыс беру үшін кіріңіз", "Войдите, чтобы проголосовать", "Sign in to vote"), onSignIn, kind = BtnKind.Secondary)
                    }
                }
            }
        }
    }
}

/** «Ағын ережелері» (expandable) */
@Composable
fun FeedRules() {
    var open by rememberSaveable { mutableStateOf(false) }
    val c = Siva.c
    Column {
        LinkButton(tr("Ағын ережелері", "Правила ленты", "Feed rules"), { open = !open })
        if (open) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                tr("Қорлау, біреуді әдейі қудалау (буллинг), қорқыту жоқ.", "Без оскорблений, травли и угроз.", "No insults, bullying or threats."),
                tr("Өзіңіздің де, басқаның да телефонын, ЖСН-ін, мекенжайын жарияламаңыз: мұндай жазба модераторға кетеді.", "Не публикуйте телефоны, ИИН и адреса — ни свои, ни чужие: такая запись уходит модератору.", "Do not post phone numbers, IINs or addresses, yours or anyone's: such a post goes to a moderator."),
                tr("Емтихан билеттері мен жауаптарын жарияламаңыз, сатпаңыз.", "Не публикуйте и не продавайте экзаменационные билеты и ответы.", "Do not post or sell exam tickets and answers."),
                tr("Жарнама, спам, жалған вакансия мен «кепілді грант» жоқ.", "Без рекламы, спама, фейковых вакансий и «гарантированных грантов».", "No ads, spam, fake vacancies or «guaranteed grants»."),
                tr("Пән мен шешімді сынауға болады, адамды аты-жөнімен қаралауға болмайды.", "Критиковать предмет и решения можно, порочить людей по имени — нельзя.", "You may criticise a subject or a decision, not defame people by name."),
                tr("Жазба жасырылса не өшірілсе, себебін хабарламадан көресіз және бір рет қайта қарауды сұрай аласыз.", "Если запись скрыта или удалена, вы увидите причину в уведомлении и сможете один раз попросить пересмотреть.", "If a post is hidden or removed, you will see why in a notification and may ask for a review once."),
                tr("Кірген студенттер сізді «Аты Т.» деп көреді, кірмегендер — «Студент». Модераторлар авторды біледі.", "Вошедшие студенты видят вас как «Имя Ф.», невошедшие — «Студент». Модераторы знают автора.", "Signed-in students see you as «Name S.», others as «Student». Moderators know the author."),
                tr("SIVA — студенттердің бейресми қосымшасы, университеттің ресми қосымшасы емес.", "SIVA — неофициальное студенческое приложение, не официальное приложение университета.", "SIVA is an unofficial student app, not the university's official app."),
            ).forEach { Text("· $it", color = c.muted, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** the author's view of a held or removed item: why, and «Қайта қарауды сұрау» once */
@Composable
fun ModerationNote(m: SocialModeration, removed: Boolean, onAppeal: () -> Unit) {
    val c = Siva.c
    val lang = LocalLang.current
    val why = m.reason?.let { REASON_TEXT[it] }?.let { lang.t(it.first, it.second, it.second) } ?: ""
    val text = when {
        removed -> lang.t("Модератор өшірді. Себебі: ${why.ifEmpty { "ереже бұзу" }}.", "Удалено модератором. Причина: ${why.ifEmpty { "нарушение правил" }}.", "Removed by a moderator. Reason: ${why.ifEmpty { "a rule broken" }}.")
        m.hold == "reports" -> lang.t("Шағымдардан кейін уақытша жасырылды. Себебі: $why. Модератор қарайды.", "Временно скрыто после жалоб. Причина: $why. Модератор проверит.", "Temporarily hidden after reports. Reason: $why. A moderator will check.")
        m.hold == "trust" -> lang.t("Жаңа аккаунттың алғашқы жазбалары модератор тексергеннен кейін шығады.", "Первые записи нового аккаунта выходят после проверки модератором.", "A new account's first posts appear after a moderator checks them.")
        m.reason == "personal_data" -> lang.t("Мәтінде телефон нөмірі не ЖСН бар сияқты. Модератор тексергенше мұны тек сіз көресіз.", "Похоже, в тексте есть номер телефона или ИИН. Пока модератор не проверит, это видите только вы.", "The text seems to contain a phone number or IIN. Until a moderator checks, only you see it.")
        else -> lang.t("Мәтінді сүзгі ұстады. Модератор тексергенше мұны тек сіз көресіз.", "Текст задержан фильтром. Пока модератор не проверит, это видите только вы.", "The text was held by the filter. Until a moderator checks, only you see it.")
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.sm)).background(c.surface2).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, color = c.text, style = MaterialTheme.typography.bodySmall)
        if (m.appeal == "open") Text(lang.t("Қайта қарау сұралды. Әкімші шешімін хабарламамен айтамыз.", "Пересмотр запрошен. Решение администратора придёт в уведомлениях.", "Review requested. The admin's decision will come in notifications."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        if (m.appeal == "upheld") Text(lang.t("Қайта қаралды: шешім өзгеріссіз қалды.", "Пересмотрено: решение оставлено в силе.", "Reviewed: the decision stands."), color = c.muted, style = MaterialTheme.typography.bodySmall)
        if (m.canAppeal) SButton(lang.t("Қайта қарауды сұрау", "Попросить пересмотреть", "Ask for a review"), onAppeal, kind = BtnKind.Secondary)
        FeedRules()
    }
}

/** «Тағы N арнада» */
@Composable
fun AlsoIn(post: SocialPost) {
    val links = alsoInLinks(post)
    if (links.isEmpty()) return
    var open by remember(post.id) { mutableStateOf(false) }
    val platform = LocalPlatform.current
    val c = Siva.c
    LinkButton(tr("Тағы ${links.size} арнада", "Ещё в каналах: ${links.size}", "Also in ${links.size} channels"), { open = !open })
    if (open) Column(Modifier.padding(start = 6.dp)) {
        links.forEach { l ->
            val href = l.href
            if (href != null) LinkButton(l.name, { platform.openUrl(href) }) else Text(l.name, color = c.muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(6.dp))
        }
    }
}

/** what a card can do; the screen decides where each action goes */
class PostCallbacks(
    val onOpen: (() -> Unit)? = null,
    val onTopic: ((String) -> Unit)? = null,
    val onReact: (ReactAction) -> Unit,
    val onMenu: () -> Unit,
    val onComments: () -> Unit,
    val onShare: () -> Unit,
    val onPollVote: (Long) -> Unit,
    val onAppeal: () -> Unit,
    val onSignIn: () -> Unit,
    val onOpened: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PostCard(post: SocialPost, variant: String?, signedIn: Boolean, writable: Boolean, pollBusy: Boolean, detail: Boolean, cb: PostCallbacks, modifier: Modifier = Modifier) {
    val c = Siva.c
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    val shape = RoundedCornerShape(Radii.r)
    val live = post.status == "published"
    val why = if (detail) "" else whyText(post.why, lang.code)
    Column(modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(14.dp).testTag("sf-post-${post.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.author)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                AuthorName(post.author)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val tt = topicTitle(post.topic, lang)
                    val onTopic = cb.onTopic
                    Text(tt, color = c.muted, style = MaterialTheme.typography.labelSmall,
                        modifier = if (onTopic != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { onTopic(post.topic.slug) } else Modifier)
                    Text(" · ", color = c.muted, style = MaterialTheme.typography.labelSmall)
                    Text(agoText(post.createdAt), color = c.muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            DotsButton(lang.t("Тағы әрекеттер", "Ещё действия", "More actions"), cb.onMenu)
        }
        if (post.status != "published" || post.deadline != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (post.status == "pending") Tag(lang.t("Модерацияда", "На модерации", "In moderation"), tone = 3)
            if (post.status == "removed") Tag(lang.t("Жасырылған", "Скрыто", "Hidden"), tone = 1)
            DeadlineBadge(post.deadline)
        }
        val mod = post.moderation
        if (mod != null && post.my.isAuthor) ModerationNote(mod, post.status == "removed", cb.onAppeal)
        val title = post.title.orEmpty()
        val onOpen = cb.onOpen
        if (title.isNotEmpty()) Text(title, color = c.text, style = if (detail) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            modifier = if (!detail && onOpen != null) Modifier.clickable(role = Role.Button) { cb.onOpened(); onOpen() } else Modifier)
        Body(post.body, clamp = !detail, onOpened = cb.onOpened)
        Images(post)
        PollBlock(post, signedIn, writable, pollBusy, cb.onPollVote, cb.onSignIn)
        val link = post.link
        val linkHref = link?.let { safeHref(it.url) }
        if (link != null && linkHref != null) {
            val ls = RoundedCornerShape(Radii.sm)
            Row(Modifier.fillMaxWidth().clip(ls).border(1.dp, c.line, ls).clickable(role = Role.Button) { cb.onOpened(); platform.openUrl(linkHref) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(link.domain.ifEmpty { shortUrl(linkHref) }, color = c.muted, style = MaterialTheme.typography.labelSmall)
                    Text(link.title.ifEmpty { shortUrl(linkHref) }, color = c.text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                SIcon(SivaIcons.Ext, tint = c.muted, size = 16.dp)
            }
        }
        val sourceHref = if (post.kind == "channel") safeHref(post.sourceUrl) else null
        if (sourceHref != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.t("Дереккөз", "Источник", "Source") + ": ", color = c.muted, style = MaterialTheme.typography.labelSmall)
            Text(shortUrl(sourceHref), color = c.primary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable(role = Role.Button) { platform.openUrl(sourceHref) })
        }
        AlsoIn(post)
        if (why.isNotEmpty()) Text(lang.t("Неге көрсетілді: $why", "Почему показано: $why", "Why you see this: $why"), color = c.muted, style = MaterialTheme.typography.labelSmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (variant != null && live) Reactions(variant, post.counts.up, post.counts.down, post.counts.likes, post.my.vote, post.my.liked, cb.onReact, readOnly = !writable)
            ActBtn(lang.t("Пікірлер, ${post.counts.comments}", "Комментарии, ${post.counts.comments}", "Comments, ${post.counts.comments}"), { if (!detail) cb.onOpened(); cb.onComments() }) {
                SIcon(SivaIcons.Chat, tint = c.muted, size = 18.dp); Spacer(Modifier.width(4.dp))
                Text(post.counts.comments.toString(), color = c.text, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.weight(1f))
            if (live) ActBtn(if (post.my.saved) lang.t("Сақталғаннан алу", "Убрать из сохранённых", "Remove from saved") else lang.t("Сақтау", "Сохранить", "Save"),
                { cb.onReact(ReactAction.Save(!post.my.saved)) }, post.my.saved) {
                SIcon(SivaIcons.Bookmark, tint = if (post.my.saved) c.primary else c.muted, size = 18.dp)
            }
            ActBtn(lang.t("Бөлісу", "Поделиться", "Share"), cb.onShare) { SIcon(SivaIcons.Share, tint = c.muted, size = 18.dp) }
        }
    }
}

/** the toast: a flat bar with an optional «Қайтару», gone after a few seconds */
@Composable
fun ToastBar(t: SocialToast?, onDismiss: (Long) -> Unit, modifier: Modifier = Modifier) {
    if (t == null) return
    val c = Siva.c
    LaunchedEffect(t.id) { delay(if (t.undo != null) 6000 else 3500); onDismiss(t.id) }
    val shape = RoundedCornerShape(Radii.sm)
    Row(modifier.fillMaxWidth().padding(12.dp).widthIn(max = 560.dp).clip(shape).background(c.text).border(1.dp, c.text, shape).padding(horizontal = 14.dp, vertical = 10.dp)
        .testTag("sf-toast"), verticalAlignment = Alignment.CenterVertically) {
        Text(t.text, color = c.surface, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        val undo = t.undo
        if (t.undoLabel != null && undo != null) LinkButton(t.undoLabel, { onDismiss(t.id); undo() }, color = c.surface)
    }
}

/** «N күн қалды» (lib/format.ts daysLeftTxt) */
fun daysLeftTxt(n: Int, lang: Lang): String = when {
    n < 0 -> lang.t("Мерзімі өтті", "Срок прошёл", "Deadline passed")
    n == 0 -> lang.t("Бүгін соңғы күн", "Сегодня последний день", "Last day today")
    else -> lang.t("$n күн қалды", "Осталось $n ${plural(n, "день", "дня", "дней")}", "$n days left")
}

private fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10; val m100 = n % 100
    return if (m10 == 1 && m100 != 11) one else if (m10 in 2..4 && m100 !in 12..14) few else many
}

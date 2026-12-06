package kz.siva.app.feature.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.plusWeeks
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/* Pieces shared by the official-timetable and group screens. House style: flat, solid fills, 1px lines, no emoji. */

fun kindLabel(kind: String, lang: Lang): String = when (kind) {
    "practice" -> lang.t("Практика", "Практика", "Practice")
    "lab" -> lang.t("Зертханалық", "Лабораторная", "Lab")
    else -> lang.t("Дәріс", "Лекция", "Lecture")
}

fun parityLabel(parity: String, lang: Lang): String = when (parity) {
    TtLogic.NUM -> lang.t("Алым апта", "Числитель", "Numerator week")
    TtLogic.DEN -> lang.t("Бөлім апта", "Знаменатель", "Denominator week")
    else -> lang.t("Әр апта", "Каждую неделю", "Every week")
}

fun langLabel(l: String, lang: Lang): String = when (l) {
    "kk" -> lang.t("қазақ тобы", "казахская группа", "Kazakh group")
    "ru" -> lang.t("орыс тобы", "русская группа", "Russian group")
    "en" -> lang.t("ағылшын тобы", "английская группа", "English group")
    else -> l
}

/** «20.11 14:05» of a moment, on Almaty time */
fun stampOf(ms: Long): String {
    if (ms <= 0) return ""
    val at = Instant.fromEpochMilliseconds(ms)
    return TtLogic.ddmm(AlmatyDate.ymd(at)) + " " + AlmatyDate.hmOf(at)
}

/** «Ресми кесте · жаңартылды 20.11» */
fun officialStamp(o: Official, lang: Lang): String {
    val upd = TtLogic.ddmm(o.updatedAt)
    return lang.t("Ресми кесте", "Официальное расписание", "Official timetable") +
        if (upd.isNotEmpty()) " · " + lang.t("жаңартылды", "обновлено", "updated") + " " + upd else ""
}

/** one class line: «08:00–09:50», kind, room, teacher, week parity; tags for a cancelled / changed class */
@Composable
fun ClassRow(o: TtLogic.Occurrence, tagNext: String? = null) {
    val lang = LocalLang.current
    val room = if (o.room.isNotBlank()) lang.t("аудитория", "аудитория", "room") + " " + o.room else ""
    val parts = listOf(kindLabel(o.entry.kind, lang), room, o.entry.teacher, if (o.entry.parity != TtLogic.EVERY) parityLabel(o.entry.parity, lang) else "")
        .filter { it.isNotBlank() }
    val sub = buildString {
        append(o.t).append('–').append(o.end)
        if (parts.isNotEmpty()) append(" · ").append(parts.joinToString(", "))
        if (o.note.isNotBlank()) append("\n").append(o.note)
    }
    val tag = when {
        o.cancelled -> lang.t("Болмайды", "Отменена", "Cancelled") to 1
        o.changed -> lang.t("Өзгерді", "Изменена", "Changed") to 3
        tagNext != null -> tagNext to 2
        else -> null
    }
    RowItem(o.title, sub = sub, icon = SivaIcons.Book, tone = 0, trailing = { if (tag != null) Tag(tag.first, tag.second) })
}

/** a weekday pill: today has a 1px accent ring, the picked one is filled */
@Composable
private fun DayChip(label: String, count: Int, selected: Boolean, today: Boolean, onClick: () -> Unit) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.sm)
    val ring = when { selected -> c.text; today -> c.primary; else -> c.line }
    Column(
        Modifier.clip(shape).background(if (selected) c.text else c.surface)
            .border(BorderStroke(if (today && !selected) 2.dp else 1.dp, ring), shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) c.surface else c.text, maxLines = 1)
        Text(if (count > 0) count.toString() else "·", style = MaterialTheme.typography.labelSmall, color = if (selected) c.surface else c.muted, maxLines = 1)
    }
}

/**
 * The week of classes: weekday pills with their class counts (today ringed), «Барлығы» for the whole week, one day's
 * list below. [semesterStart] (a group's) turns on the numerator / denominator weeks and the week arrows; the
 * official timetable has none (every class is weekly). One-day changes of [overrides] are applied to their date.
 */
@Composable
fun WeekView(entries: List<GroupEntry>, overrides: List<GroupOverride>, semesterStart: String?, today: LocalDate, modifier: Modifier = Modifier) {
    val lang = LocalLang.current
    val c = Siva.c
    var shift by remember { mutableIntStateOf(0) }
    var picked by remember { mutableIntStateOf(-2) } // -2 = today's weekday, -1 = the whole week
    val anchor = today.plusWeeks(shift.toLong())
    val week = remember(entries, overrides, semesterStart, anchor) { TtLogic.week(entries, overrides, semesterStart, anchor) }
    val todayIdx = AlmatyDate.weekdayMon(today)
    val sel = if (picked == -2) todayIdx else picked
    val short = AlmatyDate.WEEK_SHORT.getValue(lang)
    val long = AlmatyDate.WEEK_LONG.getValue(lang)
    val parity = TtLogic.parseDate(semesterStart)?.let { TtLogic.weekParity(it, anchor) }
    val nowMin = AlmatyDate.nowMinutes()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (semesterStart != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { shift -= 1 }) { SIcon(SivaIcons.Back, contentDescription = tr("Алдыңғы апта", "Прошлая неделя", "Previous week")) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(AlmatyDate.fDate(week.first().first, lang, today) + " – " + AlmatyDate.fDate(week.last().first, lang, today),
                        style = MaterialTheme.typography.titleSmall, color = c.text)
                    if (parity != null) Text(parityLabel(parity, lang), style = MaterialTheme.typography.bodySmall, color = c.muted)
                }
                IconButton(onClick = { shift += 1 }) { SIcon(SivaIcons.Chev, contentDescription = tr("Келесі апта", "Следующая неделя", "Next week")) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            week.forEachIndexed { i, (d, list) ->
                DayChip(short[i] + " " + d.day, list.size, sel == i, shift == 0 && i == todayIdx, { picked = i })
            }
            DayChip(tr("Барлығы", "Все", "All"), week.sumOf { it.second.size }, sel == -1, false, { picked = -1 })
        }
        val days = if (sel == -1) week.filter { it.second.isNotEmpty() } else listOf(week[sel])
        if (days.isEmpty() || days.all { it.second.isEmpty() }) {
            Empty(SivaIcons.Timetable, if (sel == -1) tr("Бұл аптада сабақ жоқ.", "На этой неделе пар нет.", "No classes this week.")
                else tr("Бұл күні сабақ жоқ.", "В этот день пар нет.", "No classes on this day."))
        } else {
            for ((d, list) in days) {
                val isToday = d == today
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(long[AlmatyDate.weekdayMon(d)] + ", " + AlmatyDate.fDate(d, lang, today), style = MaterialTheme.typography.titleSmall, color = c.text)
                    if (isToday) { Spacer(Modifier.width(8.dp)); Tag(tr("Бүгін", "Сегодня", "Today"), 0) }
                }
                if (list.isEmpty()) Text(tr("Бұл күні сабақ жоқ.", "В этот день пар нет.", "No classes on this day."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                val next = if (isToday) TtLogic.nextOf(list, nowMin) else null
                for (o in list) {
                    val tag = if (o === next) (if (AlmatyDate.isHm(o.t) && AlmatyDate.toMin(o.t) <= nowMin) tr("Қазір", "Сейчас", "Now") else tr("Келесі", "Далее", "Next")) else null
                    ClassRow(o, tag)
                }
            }
        }
    }
}

/** «Құрылғыдағы көшірме: DD.MM HH:MM»: shown while the refresh fails, so a stale week is not taken for the current one */
@Composable
fun CopyNote(savedAt: Long, offline: Boolean) {
    val when_ = stampOf(savedAt)
    Notice(
        tr("Жаңартылмады: құрылғыдағы көшірме көрсетіліп тұр", "Не обновилось: показана копия на устройстве", "Not refreshed: showing the copy on this device") +
            (if (when_.isNotEmpty()) " · $when_" else "") +
            (if (offline) "\n" + tr("Интернет жоқ.", "Нет связи с сервером.", "No connection.") else ""),
    )
}

/** the groups could not be loaded and there is no copy on the device: say so and offer a retry */
@Composable
fun Unavailable(title: String, message: String?, onRetry: () -> Unit, onOpenWeb: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Empty(SivaIcons.Feedback, title, action = {
            if (!message.isNullOrBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
            SButton(tr("Қайта жүктеу", "Загрузить снова", "Try again"), onRetry, icon = SivaIcons.Sync)
            if (onOpenWeb != null) SButton(tr("Сайтта ашу", "Открыть на сайте", "Open on the website"), onOpenWeb, kind = BtnKind.Ghost, icon = SivaIcons.Ext)
        })
    }
}

/** a guest: the timetable of a group needs an account */
@Composable
fun SignInNeeded(text: String, onSignIn: (() -> Unit)?) {
    Empty(SivaIcons.User, text, action = {
        if (onSignIn != null) SButton(tr("Кіру", "Войти", "Sign in"), onSignIn, icon = SivaIcons.Send)
    })
}

/** a text link: tap target of at least 44dp */
fun Modifier.clickableLink(onClick: () -> Unit): Modifier = this.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onClick)

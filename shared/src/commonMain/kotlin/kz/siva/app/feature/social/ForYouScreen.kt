package kz.siva.app.feature.social

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.datetime.LocalDate
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.logic.StaticData
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.Tag
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

private fun pair(p: Pair2, lang: Lang, en: String) = lang.t(p.first, p.second, en)

private fun groupLabel(g: FeedGroup?, lang: Lang): String =
    if (g == null) pair(FEED_LABEL_ALL, lang, FEED_LABEL_EN[null] ?: "All") else pair(FEED_LABEL.getValue(g), lang, FEED_LABEL_EN[g] ?: g.name)

private fun eventTitle(e: kz.siva.app.net.ContentEvent, lang: Lang) = if (lang == Lang.KK) e.titleKk.ifBlank { e.titleRu.orEmpty() } else e.titleRu?.ifBlank { null } ?: e.titleKk

/** «N күн қалды»; an event shows its date too, an item without a deadline says so (feed.tsx leftText) */
private fun leftText(x: FeedItem, lang: Lang): String {
    if (x.left == NO_DEADLINE) return lang.t("Мерзімі шектелмеген", "Без срока", "No deadline")
    val days = daysLeftTxt(x.left, lang)
    val start = x.event?.let { localDay(it.startsAt) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return days
    return AlmatyDate.fDate(start, lang) + ", " + days.lowercase()
}

/** /foryou: «Саған сай». `onOpenItem(kind, id)` gets "opp" | "job" | "event" and the item's id. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ForYouScreen(onBack: () -> Unit, onOpenItem: (kind: String, id: String) -> Unit, onEditProfile: (() -> Unit)? = null, vm: ForYouViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Саған сай", "Подобрано для тебя", "Picked for you"), onBack)
        if (ui.loading) { Loading(Modifier.testTag("fy-loading")); return@Column }
        PullToRefreshBox(isRefreshing = ui.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            val list = ui.list
            LazyColumn(Modifier.fillMaxSize().testTag("fy-list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item("chips") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FEED_FILTERS.forEach { g -> Chip(groupLabel(g, lang), ui.filter == g, { vm.pick(g) }) }
                        Chip(tr("Көрілгенді жасыру", "Скрыть просмотренное", "Hide seen"), ui.hideSeen, { vm.toggleHideSeen() }, Modifier.testTag("fy-hide-seen"))
                    }
                }
                ui.error?.let { e -> item("error") { Notice(e.message, danger = !e.offline) } }
                if (!ui.ranked) item("hint") {
                    SCard(padding = PaddingValues(0.dp)) {
                        RowItem(tr("Факультет пен курсты көрсетіңіз", "Укажите факультет и курс", "Add your faculty and year"),
                            sub = tr("Профиль толса, мүмкіндіктер сізге қарай сұрыпталады.", "Когда профиль заполнен, возможности подбираются под вас.", "With a filled profile, opportunities are sorted for you."),
                            icon = SivaIcons.Target, onClick = onEditProfile)
                    }
                }
                if (list.isEmpty()) item("empty") {
                    Empty(SivaIcons.Search, if (ui.filter == null) tr("Әзірге ештеңе жоқ — жаңалары жарияланғанда осында шығады.", "Пока ничего нет — новое появится здесь.", "Nothing yet — new items will show up here.")
                        else tr("Бұл сүзгіде ештеңе жоқ.", "В этом фильтре ничего нет.", "Nothing in this filter."), Modifier.testTag("fy-empty"),
                        action = if (ui.filter != null) ({ SButton(tr("Барлығына қайту", "Вернуться ко всем", "Back to all"), { vm.pick(null) }, kind = BtnKind.Ghost) }) else null)
                } else {
                    item("count") { Text(tr("Табылды: ${list.size}", "Найдено: ${list.size}", "Found: ${list.size}"), color = c.muted, style = MaterialTheme.typography.labelSmall) }
                    items(ui.page, key = { it.key }) { x ->
                        val kind = feedKind(x)
                        val title = x.opp?.let { lt(it.title) } ?: x.job?.let { lt(it.title) } ?: x.event?.let { eventTitle(it, lang) } ?: ""
                        val org = when {
                            x.opp != null -> lt(x.opp.org)
                            x.job != null -> lt(x.job.org) + (StaticData.city(x.job.city)?.let { ", " + lt(it) } ?: "")
                            else -> x.event?.placeText.orEmpty()
                        }
                        SCard(Modifier.fillMaxWidth().testTag("fy-item-${x.key}"), onClick = { vm.opened(x); onOpenItem(x.kind, x.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SIcon(iconOf(KIND_ICON.getValue(kind)), tint = c.primary, size = 14.dp)
                                Spacer(Modifier.width(4.dp))
                                Tag(pair(KIND_LABEL.getValue(kind), lang, KIND_LABEL_EN[kind] ?: kind.name), tone = 2)
                            }
                            Text(title, color = c.text, style = MaterialTheme.typography.titleMedium)
                            if (org.isNotBlank()) Text(org, color = c.muted, style = MaterialTheme.typography.bodySmall)
                            val urgent = x.left <= URGENT_DAYS
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SIcon(SivaIcons.Clock, tint = if (urgent) c.danger else c.muted, size = 13.dp)
                                Spacer(Modifier.width(4.dp))
                                Text(leftText(x, lang), color = if (urgent) c.danger else c.muted, style = MaterialTheme.typography.labelSmall)
                            }
                            x.reason?.let { r ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SIcon(SivaIcons.Target, tint = c.primary, size = 13.dp)
                                    Spacer(Modifier.width(4.dp))
                                    val en = x.signals.firstOrNull()?.let { REASONS_EN[it] } ?: r.second
                                    Text(lang.t(r.first, r.second, en), color = c.primary, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    if (list.size > ui.shown) item("more") {
                        SButton(tr("Тағы көрсету", "Показать ещё", "Show more"), { vm.more() }, Modifier.fillMaxWidth().testTag("fy-more"), kind = BtnKind.Ghost)
                    }
                }
            }
        }
    }
}

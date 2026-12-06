package kz.siva.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.LocalLang
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import kz.siva.app.logic.Nav
import kz.siva.app.logic.NavSections
import kz.siva.app.net.Api
import kz.siva.app.net.AppConfig
import kz.siva.app.net.Content
import kz.siva.app.net.MeResp
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.IconTile
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/** the catalog context (lib/nav.ts NavCtx) from the config, the feed and the account; pure so it can be tested */
fun navCtxOf(cfg: AppConfig, content: Content, me: MeResp?, social: Boolean) = Nav.NavCtx(
    features = cfg.features,
    sections = NavSections.SectionData.of(content, cfg.features),
    signedIn = me?.user != null,
    console = me?.user != null && (me.console || me.user.role == "admin"),
    platonus = cfg.platonus,
    social = social,
)

/** what the four tabs, search and the header read: the catalog context (switches, feed, account, «Студент ағыны») */
class CatalogViewModel(content: ContentRepository, account: AccountRepository, private val api: Api) : ViewModel() {
    /** «Студент ағыны» has no config switch of its own on the web: it shows once GET /api/social/topics answers 200 */
    private val social = MutableStateFlow(false)
    val ctx: StateFlow<Nav.NavCtx> = combine(content.config, content.content, account.me, social) { cfg, c, me, soc -> navCtxOf(cfg, c, me, soc) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Nav.NavCtx())
    val content = content.content

    init {
        viewModelScope.launch {
            content.config.map { it.features.isNotEmpty() && it.features["social_feed"] != false }.distinctUntilChanged().collect { on ->
                social.value = on && runCatching { api.get("/api/social/topics") }.isSuccess
            }
        }
    }
}

/* ---------- tiles ---------- */

/** one tile of a 4-column grid: the icon square and the short name (lib/nav.ts tileLabel) */
@Composable
fun ModuleTile(m: Nav.NavModule, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Siva.c
    val label = lt(Nav.tileLabel(m))
    Column(
        modifier.clip(RoundedCornerShape(Radii.sm)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }.padding(vertical = 8.dp, horizontal = 2.dp).testTag("tile-" + m.id),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconTile(iconOf(m.icon), toneOf(m), 48.dp)
        Spacer(Modifier.heightIn(min = 6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 15.sp)
    }
}

/** a stable pastel per hub, so a category reads as one colour family */
private fun toneOf(m: Nav.NavModule) = when (m.hub) { "learn" -> 0; "opportunities" -> 2; "campus-life" -> 3; else -> 4 }

@Composable
fun TileGrid(items: List<Nav.NavModule>, onOpen: (Nav.NavModule) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        for (row in items.chunked(4)) {
            Row(Modifier.fillMaxWidth()) {
                for (m in row) ModuleTile(m, { onOpen(m) }, Modifier.weight(1f))
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun openerFor(nav: NavController): (Nav.NavModule) -> Unit {
    val lang = LocalLang.current
    return { m -> nav.openModule(m, lang.l(m.label)) }
}

/* ---------- «Барлығы» ---------- */

/** «Барлық қызметтер» (all.tsx): a search field over the module list, then every category as a 4-column grid
    (primary items, then «Тағы», then the console entry). */
@Composable
fun AllScreen(nav: NavController, vm: CatalogViewModel = koinViewModel()) {
    val ctx by vm.ctx.collectAsStateWithLifecycle()
    val c = Siva.c
    var q by remember { mutableStateOf("") }
    val open = openerFor(nav)
    LazyColumn(Modifier.fillMaxSize().testTag("all"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SField(q, { q = it }, tr("Қызметті іздеу", "Поиск сервиса", "Find a service"),
                trailing = { SIcon(SivaIcons.Search, tint = c.muted, size = 20.dp) }, modifier = Modifier.testTag("all-search"))
        }
        if (q.isNotBlank()) {
            val hits = Nav.searchModules(q, ctx)
            item { SectionHead(tr("Табылды", "Найдено", "Found")) }
            item {
                if (hits.isEmpty()) Text(tr("Мұндай бөлім жоқ.", "Такого раздела нет.", "No such section."), style = MaterialTheme.typography.bodySmall, color = c.muted)
                else TileGrid(hits, open)
            }
            item { LinkButton(tr("Жұмыс, грант, іс-шара ішінен іздеу", "Искать среди вакансий, грантов, событий", "Search jobs, grants, events"), { nav.navigate(Routes.search(q.trim())) }) }
            return@LazyColumn
        }
        for (sec in Nav.allSections(ctx)) {
            item(key = "h-" + sec.hub.id) {
                val label = lt(sec.hub.label)
                SectionHead(label, more = if (sec.hub.id == "opportunities" || sec.hub.id == "campus-life") ({
                    LinkButton(tr("Тізім", "Списком", "List"), { nav.navigate(Routes.hub(sec.hub.id)) })
                }) else null)
            }
            item(key = "g-" + sec.hub.id) { TileGrid(sec.items, open) }
        }
    }
}

/* ---------- «Оқу» ---------- */

/** the «Оқу» tab (hub.tsx LearnHub): the academic core as tiles, the study tools as chips, «ask the AI», the rest as rows */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnScreen(nav: NavController, vm: CatalogViewModel = koinViewModel()) {
    val ctx by vm.ctx.collectAsStateWithLifecycle()
    val lay = Nav.learnLayout(ctx)
    val open = openerFor(nav)
    val lang = LocalLang.current
    LazyColumn(Modifier.fillMaxSize().testTag("learn"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TileGrid(lay.main, open) }
        if (lay.tools.isNotEmpty()) {
            item { SectionHead(tr("Оқу құралдары", "Учебные инструменты", "Study tools")) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in lay.tools) Chip(lang.l(Nav.tileLabel(m)), false, { open(m) }, icon = iconOf(m.icon), modifier = Modifier.testTag("tool-" + m.id))
                }
            }
        }
        item {
            RowItem(tr("ЖИ-ден сұрау", "Спросить ИИ", "Ask the AI"), sub = tr("Тақырыпты түсіндір, емтиханға квиз жаса", "Объяснить тему, сделать квиз к экзамену", "Explain a topic, make an exam quiz"),
                icon = SivaIcons.Spark, tone = 0, onClick = { nav.openTab("ai") }, modifier = Modifier.testTag("learn-ai"))
        }
        items(lay.more, key = { it.id }) { m -> RowItem(lang.l(m.label), sub = lang.l(Nav.descOf(m, ctx)), icon = iconOf(m.icon), tone = 0, onClick = { open(m) }) }
    }
}

/* ---------- the profile hub (avatar) ---------- */

/** the «Профиль» category as rows (the site's «Мен» page list), the console entry apart at the bottom */
@Composable
fun ProfileHubRows(nav: NavController, ctx: Nav.NavCtx) {
    val lang = LocalLang.current
    val m = Nav.hubMenu("profile", ctx)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (x in m.primary + m.more + m.console) {
            RowItem(lang.l(x.label), sub = lang.l(Nav.descOf(x, ctx)), icon = iconOf(x.icon), tone = 4, onClick = { nav.openModule(x, lang.l(x.label)) },
                modifier = Modifier.testTag("profile-" + x.id))
        }
    }
}

/* ---------- the root header ---------- */

/** the header of the four tabs (Shell.tsx on a root screen): the tab's title, the tab's own [actions] (the AI chat's
    «clear»), search, the bell with the unread count, the round avatar (the profile) */
@Composable
fun RootHeader(title: String, nav: NavController, unread: Int, initial: String, actions: @Composable RowScope.() -> Unit = {}) {
    val c = Siva.c
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
            IconButton(onClick = { nav.navigate(Routes.search()) }, modifier = Modifier.testTag("hdr-search")) {
                SIcon(SivaIcons.Search, tint = c.text, contentDescription = tr("Іздеу", "Поиск", "Search"))
            }
            // the count sits over the button, not inside it: IconButton clips its content to a circle, which cut the
            // pill into a drop shape
            Box {
                IconButton(onClick = { nav.navigate(Routes.INBOX) }, modifier = Modifier.testTag("hdr-bell")) {
                    SIcon(SivaIcons.Bell, tint = c.text, contentDescription = tr("Хабарламалар", "Уведомления", "Notifications") + if (unread > 0) " ($unread)" else "")
                }
                if (unread > 0) {
                    Box(Modifier.align(Alignment.TopEnd).offset(x = (-4).dp, y = 6.dp).defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(RoundedCornerShape(999.dp)).background(c.danger).padding(horizontal = 4.dp).testTag("hdr-unread"),
                        contentAlignment = Alignment.Center) {
                        Text(if (unread > 9) "9+" else unread.toString(), color = c.onPrimary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                Modifier.padding(start = 4.dp, end = 4.dp).size(36.dp).clip(CircleShape).background(c.primarySoft).border(1.dp, c.line, CircleShape)
                    .clickable(role = Role.Button) { nav.navigate(Routes.PROFILE) }.testTag("hdr-avatar")
                    .semantics { contentDescription = "Профиль" },
                contentAlignment = Alignment.Center,
            ) {
                if (initial.isNotBlank()) Text(initial, color = c.primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                else SIcon(SivaIcons.User, tint = c.primary, size = 18.dp)
            }
        }
    }
}

/* ---------- search ---------- */

/** «Іздеу»: the sections (modules) that match, then the feed items that match (the same query) */
@Composable
fun SearchScreen(nav: NavController, initial: String, vm: CatalogViewModel = koinViewModel()) {
    val ctx by vm.ctx.collectAsStateWithLifecycle()
    val content by vm.content.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    var q by remember { mutableStateOf(initial) }
    val open = openerFor(nav)
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Іздеу", "Поиск", "Search"), onBack = { nav.popBackStack() })
        LazyColumn(Modifier.fillMaxSize().testTag("search"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SField(q, { q = it }, tr("Не іздейсің?", "Что ищешь?", "What are you looking for?"), trailing = { SIcon(SivaIcons.Search, tint = c.muted, size = 20.dp) }, modifier = Modifier.testTag("search-q")) }
            if (q.isBlank()) return@LazyColumn
            val mods = Nav.searchModules(q, ctx)
            if (mods.isNotEmpty()) {
                item { SectionHead(tr("Бөлімдер", "Разделы", "Sections")) }
                item { TileGrid(mods.take(8), open) }
            }
            val hits = kz.siva.app.ui.screens.searchContent(content, q, lang, kz.siva.app.logic.AlmatyDate.today())
            if (hits.isNotEmpty()) {
                item { SectionHead(tr("Мүмкіндіктер", "Возможности", "Opportunities")) }
                items(hits, key = { "s" + it.ref }) { h -> kz.siva.app.ui.screens.ItemRow(h, onClick = { nav.navigate(Routes.detail(h.ref)) }) }
            }
            if (mods.isEmpty() && hits.isEmpty()) item {
                kz.siva.app.ui.components.Empty(SivaIcons.Search, tr("Ештеңе табылмады.", "Ничего не найдено.", "Nothing found."))
            }
        }
    }
}

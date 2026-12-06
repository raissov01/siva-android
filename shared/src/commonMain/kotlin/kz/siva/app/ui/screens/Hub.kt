package kz.siva.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kz.siva.app.core.LocalLang
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.logic.Nav
import kz.siva.app.ui.CatalogViewModel
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.openModule
import kz.siva.app.ui.theme.Siva
import org.koin.compose.viewmodel.koinViewModel

/**
 * The list pages of the categories Мүмкіндіктер (/opportunities) and Кампус (/campus-life), opened from «Барлығы»
 * (hub.tsx HubScreen): the primary modules of the category with their descriptions, then the collapsed «Тағы» group
 * with the rarely used ones (lib/nav.ts). Modules switched off, or with nothing in them right now, are not listed.
 */
@Composable
fun HubScreen(nav: NavController, id: String, vm: CatalogViewModel = koinViewModel()) {
    val ctx by vm.ctx.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val hub = Nav.hubById(id)
    val menu = Nav.hubMenu(id, ctx)
    var more by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar(hub?.let { lt(it.label) } ?: "", onBack = { nav.popBackStack() })
        LazyColumn(Modifier.fillMaxSize().testTag("hub-$id"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hub == null || (menu.primary.isEmpty() && menu.more.isEmpty())) item {
                Empty(SivaIcons.Search, tr("Бұл бөлімде әзірге ештеңе жоқ. Кейінірек қараңыз.", "В этом разделе пока ничего нет. Загляните позже.", "Nothing here yet. Check back later."))
            }
            items(menu.primary, key = { it.id }) { m ->
                RowItem(lang.l(m.label), sub = lang.l(Nav.descOf(m, ctx)), icon = iconOf(m.icon), tone = 0, onClick = { nav.openModule(m, lang.l(m.label)) }, modifier = Modifier.testTag("hub-row-" + m.id))
            }
            if (menu.more.isNotEmpty()) {
                item(key = "more-toggle") {
                    RowItem(lang.l(Nav.MORE_LABEL), icon = SivaIcons.More, tone = 0, onClick = { more = !more }, modifier = Modifier.testTag("hub-more"),
                        trailing = { SIcon(if (more) SivaIcons.Up else SivaIcons.Down, tint = Siva.c.muted, size = 18.dp) })
                }
                if (more) items(menu.more, key = { "m-" + it.id }) { m ->
                    RowItem(lang.l(m.label), sub = lang.l(Nav.descOf(m, ctx)), icon = iconOf(m.icon), tone = 0, onClick = { nav.openModule(m, lang.l(m.label)) }, modifier = Modifier.testTag("hub-row-" + m.id))
                }
            }
            item(key = "search") {
                RowItem(tr("Бөлім таппадыңыз ба? Іздеу", "Не нашли раздел? Поиск", "Can't find a section? Search"), icon = SivaIcons.Search, tone = 0,
                    onClick = { nav.navigate(Routes.search()) }, modifier = Modifier.testTag("hub-search"))
            }
        }
    }
}

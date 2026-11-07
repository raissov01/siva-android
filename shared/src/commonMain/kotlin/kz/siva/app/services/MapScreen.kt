package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.urlEncode
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons

/** one pin on the map: [label] is the number on the campus plan */
data class MapPin(val id: String, val lat: Double, val lon: Double, val label: String, val kind: String)

/** MapLibre on Android (OpenFreeMap tiles); on iOS a placeholder until the MapLibre iOS view is wired (phase 3) */
@Composable
expect fun CampusMapView(pins: List<MapPin>, selected: String?, onPick: (String) -> Unit, modifier: Modifier)

@Composable
fun MapScreen(nav: NavController) {
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    var kind by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf<String?>(null) }
    val places = Campus.PLACES.filter { kind.isEmpty() || it.kind == kind }
    val pins = places.filter { it.lat != null && it.lon != null }.map { MapPin(it.id, it.lat!!, it.lon!!, if (it.n > 0) it.n.toString() else "•", it.kind) }
    val list = rememberLazyListState()
    LaunchedEffect(sel) { sel?.let { id -> places.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { list.animateScrollToItem(it) } } }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Кампус картасы", "Карта кампуса", "Campus map"), onBack = { nav.popBackStack() })
        CampusMapView(pins, sel, { sel = it }, Modifier.fillMaxWidth().height(300.dp).testTag("campus-map"))
        LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip(tr("Барлығы", "Все", "All"), kind.isEmpty(), { kind = "" }) }
            item { Chip(tr("Оқу корпустары", "Учебные корпуса", "Study"), kind == "study", { kind = "study" }) }
            item { Chip(tr("Жатақханалар", "Общежития", "Dorms"), kind == "dorm", { kind = "dorm" }) }
            item { Chip(tr("Басқа", "Другое", "Other"), kind == "other", { kind = "other" }) }
        }
        LazyColumn(state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(places, key = { it.id }) { p ->
                RowItem((if (p.n > 0) "${p.n}. " else "") + lang.l(p.name), sub = listOf(p.address, lang.l(p.has)).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = if (p.kind == "dorm") SivaIcons.Bed else if (p.kind == "study") SivaIcons.Building else SivaIcons.Pin,
                    tone = if (p.id == sel) 1 else when (p.kind) { "study" -> 4; "dorm" -> 0; else -> 3 },
                    onClick = {
                        sel = p.id
                        val q = if (p.lat != null) "${p.lat},${p.lon}" else urlEncode("Астана, " + p.address)
                        platform.openUrl("https://www.google.com/maps/search/?api=1&query=$q")
                    })
            }
            item { Text(tr("Нысанды басқанда — картадан жол.", "Нажмите на здание — маршрут на карте.", "Tap a building for directions."), color = kz.siva.app.ui.theme.Siva.c.muted) }
        }
    }
}

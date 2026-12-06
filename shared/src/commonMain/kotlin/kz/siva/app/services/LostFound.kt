package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.ui.Routes
import kz.siva.app.logic.AlmatyDate
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Loading
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import org.koin.compose.viewmodel.koinViewModel

/* «Жоғалған заттар» browse (GET /api/lostfound/posts, anonymous). Posting and claims open the website for now. */
@Serializable data class LfPost(val id: Long = 0, val kind: String = "lost", val category: String = "", val title: String = "", val desc: String = "",
                                val building: String = "", val room: String = "", val happenedOn: String = "", val handedTo: String = "", val status: String = "")
@Serializable private data class LfResp(val posts: List<LfPost> = emptyList())

class LostFoundViewModel(private val api: Api) : ViewModel() {
    val posts = MutableStateFlow<List<LfPost>?>(null)
    val error = MutableStateFlow<ApiException?>(null)
    val kind = MutableStateFlow("")
    fun load() = viewModelScope.launch {
        error.value = null
        try { posts.value = ApiJson.decodeFromString(LfResp.serializer(), api.get("/api/lostfound/posts?limit=50" + if (kind.value.isNotEmpty()) "&kind=${kind.value}" else "")).posts }
        catch (e: ApiException) { error.value = e; if (posts.value == null) posts.value = emptyList() }
    }
}

@Composable
fun LostFoundScreen(nav: NavController, vm: LostFoundViewModel = koinViewModel()) {
    val posts by vm.posts.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    val kind by vm.kind.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val platform = LocalPlatform.current
    val tr0 = tr("Жоғалған заттар", "Бюро находок", "Lost & found")
    LaunchedEffect(kind) { vm.load() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Жоғалған заттар", "Бюро находок", "Lost & found"), onBack = { nav.popBackStack() })
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("Барлығы", "Все", "All"), kind.isEmpty(), { vm.kind.value = "" })
            Chip(tr("Жоғалды", "Потеряно", "Lost"), kind == "lost", { vm.kind.value = "lost" })
            Chip(tr("Табылды", "Найдено", "Found"), kind == "found", { vm.kind.value = "found" })
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            err?.let { e -> item { Notice(e.message, danger = !e.offline) } }
            val list = posts
            if (list == null) item { Loading() }
            else if (list.isEmpty()) item { Empty(SivaIcons.Lostfound, tr("Әзірге хабарландыру жоқ.", "Объявлений пока нет.", "No posts yet.")) }
            else items(list, key = { it.id }) { p ->
                RowItem(p.title, sub = listOf(if (p.kind == "found") lang.t("Табылды", "Найдено", "Found") else lang.t("Жоғалды", "Потеряно", "Lost"),
                    listOf(p.building, p.room).filter { it.isNotBlank() }.joinToString(", "),
                    runCatching { AlmatyDate.fDate(kotlinx.datetime.LocalDate.parse(p.happenedOn), lang) }.getOrDefault(p.happenedOn), p.desc).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = SivaIcons.Lostfound, tone = if (p.kind == "found") 2 else 1, onClick = { nav.navigate(Routes.web("/lostfound", tr0)) })
            }
            item { SButton(tr("Хабарландыру беру", "Подать объявление", "Post a notice"), { nav.navigate(Routes.web("/lostfound", tr0)) }, kind = BtnKind.Ghost, icon = SivaIcons.Plus) }
        }
    }
}

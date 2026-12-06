package kz.siva.app.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.net.LText
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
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
import org.koin.compose.viewmodel.koinViewModel

/* Clubs (docs/clubs.md, frontend/src/lib/clubs.ts) */
@Serializable data class ClubMy(val status: String = "", val admin: Boolean = false)
@Serializable data class Club(
    val id: Long = 0, @SerialName("name_kk") val nameKk: String = "", @SerialName("name_ru") val nameRu: String? = null, val direction: String = "other",
    @SerialName("summary_kk") val summaryKk: String? = null, @SerialName("summary_ru") val summaryRu: String? = null,
    @SerialName("about_kk") val aboutKk: String? = null, @SerialName("about_ru") val aboutRu: String? = null,
    val room: String? = null, @SerialName("schedule_kk") val scheduleKk: String? = null, @SerialName("schedule_ru") val scheduleRu: String? = null,
    @SerialName("telegram_url") val telegramUrl: String? = null, @SerialName("instagram_url") val instagramUrl: String? = null,
    @SerialName("join_mode") val joinMode: String = "request", @SerialName("join_link") val joinLink: String? = null,
    val recruiting: Boolean = false, val members: Int = 0, val my: ClubMy? = null,
) {
    fun name(l: Lang) = l.l(LText(nameKk, nameRu ?: ""))
    fun summary(l: Lang) = l.l(LText(summaryKk ?: "", summaryRu ?: ""))
    fun about(l: Lang) = l.l(LText(aboutKk ?: "", aboutRu ?: ""))
    fun schedule(l: Lang) = l.l(LText(scheduleKk ?: "", scheduleRu ?: ""))
}
@Serializable data class ClubPost(val id: Long = 0, @SerialName("body_kk") val bodyKk: String = "", @SerialName("body_ru") val bodyRu: String? = null,
                                  @SerialName("link_url") val linkUrl: String? = null, @SerialName("created_at") val createdAt: String = "")
@Serializable data class ClubDetail(val club: Club = Club(), val posts: List<ClubPost> = emptyList())
@Serializable private data class ClubsResp(val clubs: List<Club> = emptyList())
@Serializable private data class JoinResp(val status: String = "")

val DIRECTIONS = listOf(
    "it" to LText("IT", "IT", "IT"), "science" to LText("Ғылым", "Наука", "Science"), "debate" to LText("Дебат", "Дебаты", "Debate"),
    "sport" to LText("Спорт", "Спорт", "Sport"), "art" to LText("Өнер мен музыка", "Искусство и музыка", "Art and music"),
    "volunteer" to LText("Еріктілер", "Волонтёрство", "Volunteering"), "media" to LText("Медиа", "Медиа", "Media"),
    "business" to LText("Бизнес, стартап", "Бизнес, стартапы", "Business"), "languages" to LText("Тілдер", "Языки", "Languages"),
    "kvn" to LText("КВН, юмор", "КВН, юмор", "Comedy"), "culture" to LText("Мәдениет", "Культура", "Culture"), "other" to LText("Басқа", "Другое", "Other"),
)

class ClubsRepository(private val api: Api) {
    suspend fun list(): List<Club> = ApiJson.decodeFromString(ClubsResp.serializer(), api.get("/api/clubs")).clubs
    suspend fun detail(id: Long): ClubDetail = ApiJson.decodeFromString(ClubDetail.serializer(), api.get("/api/clubs/$id"))
    suspend fun join(id: Long, message: String): String =
        ApiJson.decodeFromString(JoinResp.serializer(), api.post("/api/clubs/$id/join", buildJsonObject { put("message", message) })).status
    suspend fun leave(id: Long) { api.delete("/api/clubs/$id/join") }
}

data class ClubsUi(val loading: Boolean = true, val clubs: List<Club> = emptyList(), val detail: ClubDetail? = null, val busy: Boolean = false,
                   val error: ApiException? = null, val info: String? = null)

class ClubsViewModel(private val repo: ClubsRepository, account: AccountRepository) : ViewModel() {
    private val _ui = MutableStateFlow(ClubsUi())
    val ui = _ui.asStateFlow()
    val signedIn = account.signedIn
    private fun act(block: suspend () -> Unit) {
        _ui.value = _ui.value.copy(busy = true, error = null)
        viewModelScope.launch { try { block() } catch (e: ApiException) { _ui.value = _ui.value.copy(error = e) } finally { _ui.value = _ui.value.copy(busy = false, loading = false) } }
    }
    fun load() = act { _ui.value = _ui.value.copy(clubs = repo.list()) }
    fun open(id: Long) = act { _ui.value = _ui.value.copy(detail = repo.detail(id)) }
    fun join(id: Long, msg: String, sentText: String) = act { repo.join(id, msg); _ui.value = _ui.value.copy(detail = repo.detail(id), info = sentText) }
    fun leave(id: Long) = act { repo.leave(id); _ui.value = _ui.value.copy(detail = repo.detail(id)) }
}

private fun dirIndex(d: String) = DIRECTIONS.indexOfFirst { it.first == d }.coerceAtLeast(0)

@Composable
fun ClubsScreen(nav: NavController, vm: ClubsViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    var dir by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.load() }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Клубтар", "Клубы", "Clubs"), onBack = { nav.popBackStack() })
        val dirs = DIRECTIONS.filter { d -> ui.clubs.any { it.direction == d.first } }
        if (dirs.size > 1) LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip(tr("Барлығы", "Все", "All"), dir.isEmpty(), { dir = "" }) }
            items(dirs, key = { it.first }) { d -> Chip(lang.l(d.second), dir == d.first, { dir = d.first }) }
        }
        // the chip row brings its own 16dp; without it (one direction or none) the list needs its own top gap
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (dirs.size > 1) 0.dp else 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ui.error?.let { e -> item { Notice(e.message, danger = !e.offline) } }
            if (ui.loading) item { Loading() }
            else if (ui.clubs.isEmpty()) item { Empty(SivaIcons.Users, tr("Әзірге клуб жоқ.", "Клубов пока нет.", "No clubs yet.")) }
            items(ui.clubs.filter { dir.isEmpty() || it.direction == dir }, key = { it.id }) { cl ->
                RowItem(cl.name(lang), sub = listOf(cl.summary(lang), lang.t("${cl.members} мүше", "${cl.members} участн.", "${cl.members} members")).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = SivaIcons.Users, tone = dirIndex(cl.direction) % 5, onClick = { nav.navigate(Routes.club(cl.id)) },
                    trailing = { if (cl.my?.status == "member") Tag(lang.t("Мүшесіз", "Вы участник", "Member"), 2) else if (cl.recruiting) Tag(lang.t("Қабылдап жатыр", "Набор", "Recruiting"), 0) })
            }
        }
    }
}

@Composable
fun ClubScreen(nav: NavController, id: Long, vm: ClubsViewModel = koinViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    val c = Siva.c
    val platform = LocalPlatform.current
    var msg by remember { mutableStateOf("") }
    LaunchedEffect(id) { vm.open(id) }
    val d = ui.detail?.takeIf { it.club.id == id }
    Column(Modifier.fillMaxSize()) {
        TopBar(d?.club?.name(lang) ?: tr("Клуб", "Клуб", "Club"), onBack = { nav.popBackStack() })
        if (d == null) { if (ui.error != null) Notice(ui.error!!.message, Modifier.padding(16.dp), danger = true) else Loading(); return }
        val cl = d.club
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Tag(lang.l(DIRECTIONS[dirIndex(cl.direction)].second), dirIndex(cl.direction) % 5)
            if (cl.about(lang).isNotBlank()) Text(cl.about(lang), style = MaterialTheme.typography.bodyLarge, color = c.text)
            SCard {
                if (cl.schedule(lang).isNotBlank()) Text(lang.t("Кесте: ", "Расписание: ", "Schedule: ") + cl.schedule(lang), style = MaterialTheme.typography.bodyMedium, color = c.text)
                cl.room?.takeIf { it.isNotBlank() }?.let { Text(lang.t("Орны: ", "Место: ", "Room: ") + it, style = MaterialTheme.typography.bodyMedium, color = c.text) }
                Text(lang.t("${cl.members} мүше", "${cl.members} участников", "${cl.members} members"), style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            cl.telegramUrl?.takeIf { it.isNotBlank() }?.let { u -> SButton("Telegram", { platform.openUrl(u) }, kind = BtnKind.Ghost, icon = SivaIcons.Send) }
            for (p in d.posts.take(10)) SCard { Text(lang.l(LText(p.bodyKk, p.bodyRu ?: "")), style = MaterialTheme.typography.bodyMedium, color = c.text) }
            ui.info?.let { Notice(it) }
            ui.error?.let { Notice(it.message, danger = true) }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                cl.my?.status == "member" -> SButton(tr("Клубтан шығу", "Выйти из клуба", "Leave the club"), { vm.leave(id) }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
                cl.my?.status == "pending" -> Notice(tr("Өтінім жіберілді, жетекші қарап жатыр.", "Заявка отправлена, руководитель рассматривает.", "Request sent, waiting for the leader."))
                cl.joinMode == "link" && !cl.joinLink.isNullOrBlank() -> SButton(tr("Қосылу", "Вступить", "Join"), { platform.openUrl(cl.joinLink) }, Modifier.fillMaxWidth(), icon = SivaIcons.Ext)
                !signedIn -> SButton(tr("Қосылу үшін кіріңіз", "Войдите, чтобы вступить", "Sign in to join"), { nav.navigate(Routes.SIGNIN) }, Modifier.fillMaxWidth())
                cl.recruiting -> {
                    SField(msg, { msg = it.take(300) }, tr("Өзіңіз туралы бір сөйлем", "Пара слов о себе", "A line about you"))
                    SButton(tr("Қосылуға өтінім", "Подать заявку", "Request to join"), {
                        vm.join(id, msg.ifBlank { lang.t("Қосылғым келеді", "Хочу вступить", "I'd like to join") }, lang.t("Өтінім жіберілді.", "Заявка отправлена.", "Request sent."))
                    }, Modifier.fillMaxWidth().testTag("club-join"), loading = ui.busy)
                }
                else -> Notice(tr("Қазір мүше қабылдамайды.", "Сейчас набора нет.", "Not recruiting now."))
            }
        }
    }
}

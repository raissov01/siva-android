package kz.siva.app.ui.screens

import kz.siva.app.res.Res
import androidx.compose.runtime.LaunchedEffect
import kz.siva.app.platform.LocalAppEnv
import kz.siva.app.platform.LocalPlatform
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.lt
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.logic.StaticData
import kz.siva.app.logic.Universities
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import kz.siva.app.net.ApiException
import kz.siva.app.ui.Routes
import kz.siva.app.ui.components.BtnKind
import kz.siva.app.ui.components.Chip
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.Notice
import kz.siva.app.ui.components.RowItem
import kz.siva.app.ui.components.SButton
import kz.siva.app.ui.components.SCard
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SectionHead
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Siva

class AccountViewModel(
    val account: AccountRepository,
    val settings: Prefs,
    private val local: LocalRepository,
    private val janitor: kz.siva.app.data.SessionJanitor,
) : ViewModel() {
    val me = account.me
    val signedIn = account.signedIn
    val saved = local.saved
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    fun consent(adult: Boolean?, done: () -> Unit) = act { account.consent(adult); done() }
    /**
     * signed out: what the server gave this account and gives again goes ([kz.siva.app.di.SessionCaches.account]: the
     * group / official timetable, the Platonus gradebook copy, the quiz live-room identities, «Студент ағыны»'s kept
     * pages and topics). What exists only on this phone stays, as on the site: the hand-entered grades, the GPA plan,
     * notes, cards, review and focus logs, the AI chat history, the «Саған сай» seen marks.
     */
    fun logout(all: Boolean = false) = act { try { account.logout(all) } finally { janitor.accountData() } }
    /** the account and everything of it on the device, the study tools and the AI chat included ([SessionJanitor.deviceData]) */
    fun delete(done: () -> Unit) = act { account.deleteAccount(); janitor.deviceData(); local.wipe(); settings.clearAll(); done() }
    fun refresh() = viewModelScope.launch { if (account.signedIn.value) runCatching { account.refreshMe() } }

    /**
     * spec + course live on the device (like the web profile); faculty/course also go to the account when signed in.
     * [university]: the account's university (users.university, PATCH /api/me, the site's «Аккаунтпен синхрондау»);
     * null = not changed. It exists only in the account, so it is sent only when signed in with consent.
     */
    fun saveProfile(name: String, spec: String, course: Int, city: String = settings.value.city, university: String? = null) {
        val before = settings.value.let { ProfileForm(it.name, it.spec, it.course, it.city) }
        settings.update { it.copy(name = name.trim().take(80), spec = spec, course = course, city = city) }
        val body = profilePatch(before, ProfileForm(name, spec, course, city), university)
        if (body.isNotEmpty() && account.signedIn.value && me.value?.needsConsent == false) act { account.patch(body) }
    }

    /** GET /api/me/export (the site's «Деректерімді жүктеу»): the JSON goes to the phone's share sheet */
    fun export(share: (String) -> Unit) = act { share(account.exportData()) }

    fun unsave(ref: String) = viewModelScope.launch { local.unsave(ref) }

    private fun act(block: suspend () -> Unit) {
        busy.value = true; error.value = null
        viewModelScope.launch {
            try { block() } catch (e: ApiException) { error.value = e.message } finally { busy.value = false }
        }
    }
}

/** the profile fields of the app's own form (Prefs: name, the SPECS key, course, the CITIES key) */
data class ProfileForm(val name: String = "", val spec: String = "", val course: Int = 0, val city: String = "")

private fun ProfileForm.nameValue() = name.trim().take(80).ifEmpty { null }
private fun ProfileForm.courseValue() = course.takeIf { it in 1..6 }
private fun ProfileForm.facultyValue() = StaticData.SPECS.firstOrNull { it.first == spec }?.second?.kk
private fun ProfileForm.cityValue() = StaticData.city(city)?.takeIf { city != "other" && city != "remote" }?.kk

/**
 * The PATCH /api/me body of a profile save: ONLY the fields this edit changed ([before] = the form as it opened,
 * [after] = as saved). The handler (backend me.patch) updates exactly the keys in the body: an absent key keeps the
 * account's value, null or "" clears it. So a field the student did not touch here never reaches the server, and a
 * faculty or city set on the site survives a save of the university alone (the campus lock's profile?f=university).
 * A field changed to nothing is sent as null: the student cleared it. [university]: the new one, null = not changed;
 * a university outside the site's list is still accepted when it is the one the account already has (older free text).
 */
internal fun profilePatch(before: ProfileForm, after: ProfileForm, university: String?): Map<String, Any?> = buildMap {
    if (after.nameValue() != before.nameValue()) put("name", after.nameValue())
    if (after.courseValue() != before.courseValue()) put("course", after.courseValue())
    if (after.facultyValue() != before.facultyValue()) put("faculty", after.facultyValue())
    if (after.cityValue() != before.cityValue()) put("city", after.cityValue())
    university?.trim()?.takeIf { it.isNotEmpty() }?.let { put("university", it.take(120)) }
}

@Composable
fun ConsentScreen(nav: NavController, vm: AccountViewModel = koinViewModel()) {
    val c = Siva.c
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    var agree by remember { mutableStateOf(false) }
    var adult by remember { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Аккаунт және деректеріңіз", "Аккаунт и ваши данные", "Your account and data"), onBack = { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SCard {
                H(tr("Не сақталады", "Что хранится", "What is stored"))
                P(tr("Email адресіңіз және құпиясөздің хэші (құпиясөздің өзі сақталмайды); тіл; өзіңіз жіберсеңіз — университет, факультет, курс, қала; рөліңіз, келісім уақыты, соңғы кіру уақыты. Сессия студентке 90 күн (қолданған сайын ұзарады); «Шығу» сессияны серверде де жабады.",
                    "Ваш email и хэш пароля (сам пароль не хранится); язык; если вы сами отправите — вуз, факультет, курс, город; роль, время согласия и последнего входа. Сессия студенту 90 дней (продлевается при использовании); «Выйти» закрывает сессию и на сервере.",
                    "Your email and a password hash (never the password); language; if you send them — university, faculty, year, city; your role, consent and last sign-in time. A student session lasts 90 days (extended with use); Sign out closes it on the server too."))
                P(tr("GPA мен телефон аккаунтта ешқашан сақталмайды — олар тек осы құрылғыда.", "GPA и телефон никогда не хранятся в аккаунте — только на этом устройстве.", "GPA and phone are never stored in the account — only on this device."))
                H(tr("Кім көреді", "Кто видит", "Who sees it"))
                P(tr("Сіз және SIVA әкімшілері ғана. Деректер сатылмайды және жарнамаға берілмейді.", "Только вы и администраторы SIVA. Данные не продаются и не передаются для рекламы.", "Only you and SIVA admins. Data is never sold or used for ads."))
                H(tr("Қай сервистерге кетеді", "Какие сервисы получают данные", "Which services receive it"))
                P(tr("Аккаунт деректері SIVA серверіндегі дерекқорда сақталады, күн сайын резервтік көшірмесі алынады (7 күн). Email кодтары Resend (АҚШ) арқылы жіберіледі.",
                    "Данные аккаунта хранятся в базе на сервере SIVA, ежедневная резервная копия (7 дней). Письма с кодами отправляются через Resend (США).",
                    "Account data is stored in the SIVA server database with daily backups (7 days). Code emails are sent via Resend (USA)."))
                H(tr("Қалай өшіріледі", "Как удалить", "How to delete"))
                P(tr("Баптаулар → Аккаунт → «Аккаунтты өшіру». Деректеріңіз бірден, толық өшеді.", "Настройки → Аккаунт → «Удалить аккаунт». Данные удаляются сразу и полностью.", "Settings → Account → Delete account. Everything is deleted at once."))
            }
            Text(tr("Жасыңыз", "Ваш возраст", "Your age"), style = MaterialTheme.typography.titleSmall, color = c.muted)
            Radio(tr("18 жасқа толдым", "Мне есть 18 лет", "I am 18 or older"), adult == true) { adult = true }
            Radio(tr("18-ге толмадым", "Мне нет 18 лет", "I am under 18"), adult == false) { adult = false }
            Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { agree = !agree }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(agree, { agree = it }, Modifier.testTag("agree"), colors = CheckboxDefaults.colors(checkedColor = c.primary, uncheckedColor = c.lineStrong))
                Text(tr("Келісемін", "Согласен(на)", "I agree"), style = MaterialTheme.typography.bodyLarge, color = c.text)
            }
            err?.let { Notice(it, danger = true) }
        }
        Row(Modifier.navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SButton(tr("Кейінірек", "Позже", "Later"), { nav.popBackStack() }, Modifier.weight(1f), kind = BtnKind.Ghost)
            SButton(tr("Растау", "Подтвердить", "Confirm"), { vm.consent(adult) { nav.popBackStack() } }, Modifier.weight(1f).testTag("consent-ok"), enabled = agree, loading = busy)
        }
    }
}

@Composable private fun H(t: String) = Text(t, style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = Modifier.padding(top = 6.dp))
@Composable private fun P(t: String) = Text(t, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)

@Composable
private fun Radio(label: String, on: Boolean, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = pick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(on, pick, colors = RadioButtonDefaults.colors(selectedColor = Siva.c.primary))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Siva.c.text)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(nav: NavController, field: String = "", vm: AccountViewModel = koinViewModel(), cat: kz.siva.app.ui.CatalogViewModel = koinViewModel()) {
    val navCtx by cat.ctx.collectAsStateWithLifecycle()
    val c = Siva.c
    val me by vm.me.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val s by vm.settings.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle(emptyList())
    val err by vm.error.collectAsStateWithLifecycle()
    // the account as the server has it now (a field may have been changed on the site): the university shown and
    // compared on save is the current one; the save itself sends only what this edit changed (profilePatch)
    LaunchedEffect(Unit) { vm.refresh() }
    // f=university (the campus and market locks): straight into editing, with the university list open
    var editing by remember { mutableStateOf(field == "university") }
    var picking by remember { mutableStateOf(field == "university") }
    var name by remember(s.name) { mutableStateOf(s.name) }
    var spec by remember(s.spec) { mutableStateOf(s.spec) }
    var course by remember(s.course) { mutableStateOf(s.course) }
    var city by remember(s.city) { mutableStateOf(s.city) }
    val user = me?.user
    val accountReady = signedIn && me?.needsConsent == false
    var university by remember(user?.university) { mutableStateOf(user?.university.orEmpty()) }
    // the university row sits at the bottom of a long form: after a pick the save button is brought on screen
    val saveInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var picked by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(picked) { if (picked > 0) saveInView.bringIntoView() }
    Column(Modifier.fillMaxSize()) {
    TopBar(tr("Профиль", "Профиль", "Profile"), onBack = { nav.popBackStack() })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            SCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    kz.siva.app.ui.components.IconTile(SivaIcons.User, 0, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(user?.name?.takeIf { it.isNotBlank() } ?: s.name.ifBlank { tr("Студент", "Студент", "Student") }, style = MaterialTheme.typography.titleLarge, color = c.text)
                        val line = listOfNotNull(StaticData.SPECS.firstOrNull { it.first == s.spec }?.let { lt(it.second) }, s.course.takeIf { it > 0 }?.let { tr("$it-курс", "$it курс", "year $it") }, StaticData.city(s.city)?.let { lt(it) }).joinToString(", ")
                        if (line.isNotBlank()) Text(line, style = MaterialTheme.typography.bodySmall, color = c.muted)
                        user?.university?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.testTag("profile-university")) }
                        Text(if (signedIn) user?.email ?: user?.username?.let { "@$it" } ?: tr("Аккаунтқа кірдіңіз", "Вы вошли", "Signed in") else tr("Аккаунтсыз: деректер осы құрылғыда", "Без аккаунта: данные на этом устройстве", "No account: data stays on this device"),
                            style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (!editing) SButton(tr("Өзгерту", "Изменить", "Edit"), { editing = true }, kind = BtnKind.Secondary, icon = SivaIcons.Edit, modifier = Modifier.testTag("profile-edit"))
                else {
                    SField(name, { name = it }, tr("Аты", "Имя", "Name"))
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((id, n) in StaticData.SPECS) Chip(lt(n), spec == id, { spec = if (spec == id) "" else id })
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (n in 1..6) Chip("$n", course == n, { course = if (course == n) 0 else n }) }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Қала", "Город", "City"), style = MaterialTheme.typography.titleSmall, color = c.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for ((id, n) in StaticData.CITIES) if (id != "remote") Chip(lt(n), city == id, { city = if (city == id) "" else id }, modifier = Modifier.testTag("city-$id"))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Университет", "Университет", "University"), style = MaterialTheme.typography.titleSmall, color = c.muted)
                    if (accountReady) {
                        PickerField(university.ifBlank { tr("Университетті таңдаңыз", "Выберите университет", "Choose your university") }, university.isBlank(),
                            { picking = true }, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("profile-university-field"))
                        Text(tr("Аккаунтқа жазылады: «Тегін заттар», университет жаңалықтары мен басқа қызметтер осыған қарайды.",
                            "Сохраняется в аккаунте: по нему работают «Отдам даром», новости университета и другие сервисы.",
                            "Saved to your account: free stuff, university news and other services go by it."),
                            style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp))
                    } else Text(if (signedIn) tr("Университет аккаунтта сақталады: алдымен деректер туралы келісім беріңіз.", "Университет хранится в аккаунте: сначала дайте согласие на обработку данных.", "The university is kept in your account: give consent first.")
                        else tr("Университет аккаунтта сақталады: көрсету үшін кіріңіз.", "Университет хранится в аккаунте: чтобы указать его, войдите.", "The university is kept in your account: sign in to set it."),
                        style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp).testTag("profile-university-note"))
                    Spacer(Modifier.height(10.dp))
                    SButton(tr("Сақтау", "Сохранить", "Save"), {
                        vm.saveProfile(name, spec, course, city, university.takeIf { accountReady && it != user?.university.orEmpty() })
                        editing = false
                    }, Modifier.fillMaxWidth().bringIntoViewRequester(saveInView).testTag("profile-save"))
                }
            }
        }
        err?.let { item { Notice(it, danger = true) } }
        if (!signedIn) item {
            RowItem(tr("Аккаунтқа кіру", "Войти в аккаунт", "Sign in"), sub = tr("Хабарлар, тіркелу мен тапсырыстар үшін", "Для уведомлений, регистраций и заказов", "For inbox, registrations and orders"),
                icon = SivaIcons.Key, tone = 0, onClick = { nav.navigate(Routes.SIGNIN) }, modifier = Modifier.testTag("profile-signin"))
        } else if (me?.needsConsent == true) item {
            RowItem(tr("Келісім беру", "Дать согласие", "Give consent"), sub = tr("Аккаунтты қолдану үшін деректер туралы келісім керек", "Чтобы пользоваться аккаунтом, нужно согласие на обработку данных", "Consent is needed to use the account"),
                icon = SivaIcons.Shield, tone = 1, onClick = { nav.navigate(Routes.CONSENT) })
        }
        // the «Профиль» category of the catalog (the site's «Мен» page): saved, inbox, settings open natively, the rest on the site
        item { kz.siva.app.ui.ProfileHubRows(nav, navCtx) }
    }    }
    if (picking && editing && accountReady) UniversityPicker(university, onPick = { university = it; picking = false; picked++ }, onDismiss = { picking = false })
}

/** a read-only field that opens a picker (the site's <select>) */
@Composable
private fun PickerField(text: String, empty: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Siva.c
    Row(modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(kz.siva.app.ui.theme.Radii.sm))
        .border(1.dp, c.lineStrong, androidx.compose.foundation.shape.RoundedCornerShape(kz.siva.app.ui.theme.Radii.sm))
        .background(c.surface).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (empty) c.muted else c.text, modifier = Modifier.weight(1f))
        kz.siva.app.ui.components.SIcon(SivaIcons.Chev, tint = c.muted, size = 18.dp)
    }
}

/** the site's UniversitySelect: lib/universities (Seifullin first), searchable; a saved name not in the list stays pickable */
@Composable
private fun UniversityPicker(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val c = Siva.c
    var q by remember { mutableStateOf("") }
    val list = Universities.search(q)
    val extra = current.trim().takeIf { it.isNotEmpty() && !Universities.isUniversity(it) && q.isBlank() }
    // a lazy list keeps its first visible row by key: after a search the cleared list would open past Seifullin
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(q) { listState.scrollToItem(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Университет", "Университет", "University")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SField(q, { q = it }, tr("Іздеу", "Поиск", "Search"), modifier = Modifier.testTag("uni-search"))
                LazyColumn(Modifier.fillMaxWidth().height(360.dp).testTag("uni-list"), state = listState) {
                    if (extra != null) item { UniRow(extra, "", extra == current) { onPick(extra) } }
                    items(list, key = { it.name }) { u -> UniRow(u.name, u.city, u.name == current) { onPick(u.name) } }
                    if (list.isEmpty()) item { Text(tr("Табылмады", "Не найдено", "Nothing found"), style = MaterialTheme.typography.bodyMedium, color = c.muted, modifier = Modifier.padding(8.dp)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Болдырмау", "Отмена", "Cancel")) } },
        containerColor = c.surface,
    )
}

@Composable
private fun UniRow(name: String, city: String, selected: Boolean, onClick: () -> Unit) {
    val c = Siva.c
    Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, color = c.text)
            if (city.isNotEmpty()) Text(city, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        if (selected) kz.siva.app.ui.components.SIcon(SivaIcons.Check, tint = c.primary, size = 18.dp)
    }
}

@Composable
fun SavedScreen(nav: NavController, vm: AccountViewModel = koinViewModel()) {
    val saved by vm.saved.collectAsStateWithLifecycle(emptyList())
    val lang = LocalLang.current
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Сақталғандар", "Сохранённое", "Saved"), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (saved.isEmpty()) item {
                Empty(SivaIcons.Bookmark, tr("Әзірге ештеңе сақталмаған. Жазбадағы жүрекшені басыңыз.", "Пока ничего не сохранено. Нажмите на сердечко в записи.", "Nothing saved yet. Tap the heart on an item."),
                    action = { SButton(tr("Бөлімдерге өту", "Перейти в разделы", "Go to sections"), { nav.navigate(Routes.sections()) }, kind = BtnKind.Secondary) })
            }
            items(saved, key = { it.ref }) { s ->
                val kind = s.ref.substringBefore(':')
                RowItem(if (lang == Lang.KK) s.titleKk else s.titleRu, sub = listOf(lang.l(kindName(kind)), s.sub).filter { it.isNotBlank() }.joinToString(" · "),
                    icon = kz.siva.app.ui.components.iconOf(when (kind) { "job" -> "briefcase"; "event" -> "ticket"; "deal" -> "tag"; "course" -> "course"; else -> "globe" }),
                    tone = when (kind) { "job" -> 2; "event" -> 1; "deal" -> 3; else -> 0 }, onClick = { nav.navigate(Routes.detail(s.ref)) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(nav: NavController, vm: AccountViewModel = koinViewModel()) {
    val c = Siva.c
    val s by vm.settings.state.collectAsStateWithLifecycle()
    val signedIn by vm.signedIn.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val err by vm.error.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteText by remember { mutableStateOf("") }
    var api by remember { mutableStateOf(s.apiOverride) }
    val platform = LocalPlatform.current
    val env = LocalAppEnv.current
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Баптаулар", "Настройки", "Settings"), onBack = { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHead(tr("Тіл", "Язык", "Language"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Қазақша", s.lang == Lang.KK, { vm.settings.update { it.copy(lang = Lang.KK) } }, modifier = Modifier.testTag("lang-kk"))
                Chip("Русский", s.lang == Lang.RU, { vm.settings.update { it.copy(lang = Lang.RU) } }, modifier = Modifier.testTag("lang-ru"))
                Chip("English", s.lang == Lang.EN, { vm.settings.update { it.copy(lang = Lang.EN) } }, modifier = Modifier.testTag("lang-en"))
            }
            if (s.lang == Lang.EN) Text(tr("", "", "Posts from the feed are in Kazakh and Russian; English shows the Russian text."), style = MaterialTheme.typography.bodySmall, color = c.muted)
            SectionHead(tr("Тақырып", "Тема", "Theme"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(tr("Жүйелік", "Системная", "System"), s.theme == "system", { vm.settings.update { it.copy(theme = "system") } })
                Chip(tr("Ашық", "Светлая", "Light"), s.theme == "light", { vm.settings.update { it.copy(theme = "light") } }, icon = SivaIcons.Sun)
                Chip(tr("Қараңғы", "Тёмная", "Dark"), s.theme == "dark", { vm.settings.update { it.copy(theme = "dark") } }, icon = SivaIcons.Moon, modifier = Modifier.testTag("theme-dark"))
            }
            SectionHead(tr("Аккаунт", "Аккаунт", "Account"))
            if (!signedIn) RowItem(tr("Кіру", "Войти", "Sign in"), icon = SivaIcons.Key, tone = 0, onClick = { nav.navigate(Routes.SIGNIN) })
            else {
                Text(me?.user?.email ?: "", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                RowItem(tr("Хабарламалар", "Уведомления", "Notifications"), sub = tr("Telegram бот хабарламалары, тыныш уақыт, күндік шек", "Сообщения Telegram-бота, тихие часы, дневной лимит", "Telegram bot messages, quiet hours, daily cap"),
                    icon = SivaIcons.Bell, tone = 0, onClick = { nav.navigate(Routes.NOTIFY) }, modifier = Modifier.testTag("settings-notify"))
                RowItem(tr("Деректерімді жүктеу", "Скачать мои данные", "Download my data"), sub = tr("Сервердегі бар деректеріңіз, JSON", "Все ваши данные с сервера, JSON", "All your data on the server, as JSON"),
                    icon = SivaIcons.File, tone = 3, onClick = { vm.export { platform.share(it) } }, modifier = Modifier.testTag("settings-export"))
                RowItem(tr("Шығу", "Выйти", "Sign out"), icon = SivaIcons.Logout, tone = 4, onClick = { vm.logout() }, modifier = Modifier.testTag("logout"))
                RowItem(tr("Барлық құрылғыдан шығу", "Выйти на всех устройствах", "Sign out everywhere"), icon = SivaIcons.Logout, tone = 3,
                    onClick = { vm.logout(all = true) })
                RowItem(tr("Аккаунтты өшіру", "Удалить аккаунт", "Delete account"), sub = tr("Деректер бірден, толық өшеді", "Данные удаляются сразу и полностью", "Deleted at once and completely"),
                    icon = SivaIcons.Trash, tone = 1, onClick = { confirmDelete = true })
            }
            err?.let { Notice(it, danger = true) }
            SectionHead(tr("Қолданба туралы", "О приложении", "About"))
            RowItem("SIVA ${env.version} · ${env.platform}", sub = tr("ҚазАТУ студенттерінің платформасы (бұрынғы Student Hub)", "Платформа студентов КазАТУ (ранее Student Hub)", "The KazATU student platform (formerly Student Hub)"), icon = SivaIcons.Cap, tone = 0)
            RowItem(tr("Сайтты ашу", "Открыть сайт", "Open the website"), icon = SivaIcons.Globe, tone = 4, onClick = { platform.openUrl(env.prodApi) })
            RowItem(tr("Құпиялылық саясаты", "Политика конфиденциальности", "Privacy policy"), icon = SivaIcons.Shield, tone = 2, onClick = { platform.openUrl(env.prodApi + "/privacy") })
            RowItem(tr("Лицензиялар", "Лицензии", "Licences"), sub = "Golos Text, Geologica (OFL), Lucide (ISC)", icon = SivaIcons.File, tone = 3, onClick = { nav.navigate(Routes.LICENCES) })
            if (env.debug) {
                SectionHead(tr("Әзірлеуші", "Разработчик", "Developer"))
                Text("API: " + vm.settings.baseUrl, style = MaterialTheme.typography.bodySmall, color = c.muted)
                SField(api, { api = it }, "API override", placeholder = env.defaultApi)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SButton("Local", { api = ""; vm.settings.update { it.copy(apiOverride = "") } }, kind = BtnKind.Ghost)
                    SButton("Prod (read)", { api = env.prodApi; vm.settings.update { it.copy(apiOverride = env.prodApi) } }, kind = BtnKind.Ghost)
                    SButton(tr("Сақтау", "Сохранить", "Save"), { vm.settings.update { it.copy(apiOverride = api.trim()) } })
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Аккаунтты өшіру", "Удалить аккаунт", "Delete account")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Аккаунт пен оған байланысты деректердің бәрі қайтарылмайтындай өшеді. Растау үшін DELETE деп жазыңыз.",
                    "Аккаунт и все связанные данные будут удалены безвозвратно. Для подтверждения введите DELETE.",
                    "The account and all its data will be deleted for good. Type DELETE to confirm."))
                SField(deleteText, { deleteText = it }, "DELETE")
            }
        },
        confirmButton = { TextButton(onClick = { vm.delete { confirmDelete = false; nav.navigate(Routes.ONBOARDING) { popUpTo(0) } } }, enabled = deleteText.trim() == "DELETE" && !busy) { Text(tr("Өшіру", "Удалить", "Delete"), color = c.danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Болдырмау", "Отмена", "Cancel")) } },
        containerColor = c.surface,
    )
}

@Composable
fun LicencesScreen(nav: NavController) {
    val files = listOf("LUCIDE-LICENSE.txt", "OFL-GolosText.txt", "OFL-Geologica.txt")
    Column(Modifier.fillMaxSize()) {
        TopBar(tr("Лицензиялар", "Лицензии", "Licences"), onBack = { nav.popBackStack() })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Белгішелер — Lucide (ISC), қаріптер — Golos Text және Geologica (SIL Open Font License 1.1).",
                "Иконки — Lucide (ISC), шрифты — Golos Text и Geologica (SIL Open Font License 1.1).",
                "Icons: Lucide (ISC). Fonts: Golos Text and Geologica (SIL Open Font License 1.1)."), style = MaterialTheme.typography.bodyMedium, color = Siva.c.text)
            for (f in files) {
                Text(f, style = MaterialTheme.typography.titleSmall, color = Siva.c.text)
                var body by remember(f) { mutableStateOf("") }
                LaunchedEffect(f) { body = runCatching { Res.readBytes("files/licences/$f").decodeToString() }.getOrDefault("") }
                Text(body,
                    style = MaterialTheme.typography.bodySmall, color = Siva.c.muted)
            }
        }
    }
}

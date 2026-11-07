package kz.siva.app.ui

import kz.siva.app.platform.urlEncode
import kz.siva.app.platform.urlDecode
import kz.siva.app.platform.LocalPlatform
import kz.siva.app.platform.LocalAppEnv
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kz.siva.app.core.LocalLang
import kz.siva.app.core.Prefs
import kz.siva.app.core.tr
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.screens.CalendarScreen
import kz.siva.app.ui.screens.ConsentScreen
import kz.siva.app.ui.screens.DetailScreen
import kz.siva.app.ui.screens.HomeScreen
import kz.siva.app.ui.screens.InboxScreen
import kz.siva.app.ui.screens.LicencesScreen
import kz.siva.app.ui.screens.OnboardingScreen
import kz.siva.app.ui.screens.ProfileScreen
import kz.siva.app.ui.screens.SavedScreen
import kz.siva.app.ui.screens.SectionsScreen
import kz.siva.app.ui.screens.SettingsScreen
import kz.siva.app.ui.screens.SignInScreen
import kz.siva.app.ui.screens.TimetableScreen
import kz.siva.app.ui.theme.SivaTheme
import kz.siva.app.ui.theme.Siva

class RootViewModel(
    val settings: Prefs,
    private val account: AccountRepository,
    private val content: ContentRepository,
) : ViewModel() {
    val unread = account.me.map { it?.inboxUnread ?: 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val needsConsent = account.me.map { it?.needsConsent == true }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun start() {
        content.refreshQuietly()
        viewModelScope.launch { if (account.signedIn.value) runCatching { account.refreshMe() } }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SECTIONS = "sections?s={s}&t={t}"
    const val CALENDAR = "calendar"
    const val INBOX = "inbox"
    const val PROFILE = "profile"
    const val DETAIL = "detail/{ref}"
    const val TIMETABLE = "timetable"
    const val SIGNIN = "signin"
    const val CONSENT = "consent"
    const val SETTINGS = "settings"
    const val SAVED = "saved"
    const val LICENCES = "licences"
    const val SERVICES = "services"
    const val GRADES = "grades"
    const val CLUBS = "clubs"
    const val MAP = "map"
    const val LOSTFOUND = "lostfound"
    const val PRINT = "print"
    const val PRINT_NEW = "print/new/{id}"
    const val PRINT_JOB = "print/job/{id}"
    fun printNew(id: Long) = "print/new/$id"
    fun printJob(id: Long) = "print/job/$id"
    const val CLUB = "clubs/{id}"
    fun club(id: Long) = "clubs/$id"
    const val APPS = "applications"
    const val CAFE = "cafe"
    const val CAFE_MENU = "cafe/menu/{id}"
    const val CAFE_ORDER = "cafe/order/{id}"

    fun cafeMenu(id: Long) = "cafe/menu/$id"
    fun cafeOrder(id: Long) = "cafe/order/$id"

    fun sections(s: String = "", t: String = "") = "sections?s=$s&t=$t"
    fun detail(ref: String) = "detail/" + urlEncode(ref)
}

private data class TabDef(val route: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val kk: String, val ru: String, val en: String)

private val TABS = listOf(
    TabDef(Routes.HOME, SivaIcons.Home, "Басты", "Главная", "Home"),
    TabDef(Routes.SECTIONS, SivaIcons.Dashboard, "Бөлімдер", "Разделы", "Sections"),
    TabDef(Routes.CALENDAR, SivaIcons.Calendar, "Күнтізбе", "Календарь", "Calendar"),
    TabDef(Routes.INBOX, SivaIcons.Bell, "Хабарлар", "Уведомления", "Inbox"),
    TabDef(Routes.PROFILE, SivaIcons.User, "Профиль", "Профиль", "Profile"),
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppRoot(vm: RootViewModel = koinViewModel()) {
    val s by vm.settings.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.start() }
    CompositionLocalProvider(LocalLang provides s.lang, LocalPlatform provides koinInject(), LocalAppEnv provides koinInject()) {
        SivaTheme(s.theme) {
            val nav = rememberNavController()
            val entry by nav.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            val unread by vm.unread.collectAsStateWithLifecycle()
            Column(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.background(Siva.c.bg).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                Box(Modifier.weight(1f).statusBarsPadding()) {
                    val start = remember { if (s.onboarded) Routes.HOME else Routes.ONBOARDING }
                    NavHost(nav, startDestination = start) {
                        composable(Routes.ONBOARDING) { OnboardingScreen(onDone = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }) }
                        composable(Routes.HOME) { HomeScreen(nav) }
                        composable(Routes.SECTIONS, arguments = listOf(navArgument("s") { type = NavType.StringType; defaultValue = "" }, navArgument("t") { type = NavType.StringType; defaultValue = "" })) { e -> SectionsScreen(nav, e.arguments?.getString("s").orEmpty(), e.arguments?.getString("t").orEmpty()) }
                        composable(Routes.CALENDAR) { CalendarScreen(nav) }
                        composable(Routes.INBOX) { InboxScreen(nav) }
                        composable(Routes.PROFILE) { ProfileScreen(nav) }
                        composable(Routes.DETAIL) { e -> DetailScreen(nav, urlDecode(e.arguments?.getString("ref").orEmpty())) }
                        composable(Routes.TIMETABLE) { TimetableScreen(nav) }
                        composable(Routes.SIGNIN) { SignInScreen(nav) }
                        composable(Routes.CONSENT) { ConsentScreen(nav) }
                        composable(Routes.SETTINGS) { SettingsScreen(nav) }
                        composable(Routes.SAVED) { SavedScreen(nav) }
                        composable(Routes.LICENCES) { LicencesScreen(nav) }
                        composable(Routes.SERVICES) { kz.siva.app.services.ServicesScreen(nav) }
                        composable(Routes.PRINT) { kz.siva.app.services.PrintShopsScreen(nav) }
                        composable(Routes.PRINT_NEW) { e -> kz.siva.app.services.PrintNewScreen(nav, e.arguments?.getString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.PRINT_JOB) { e -> kz.siva.app.services.PrintJobScreen(nav, e.arguments?.getString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.LOSTFOUND) { kz.siva.app.services.LostFoundScreen(nav) }
                        composable(Routes.MAP) { kz.siva.app.services.MapScreen(nav) }
                        composable(Routes.CLUBS) { kz.siva.app.services.ClubsScreen(nav) }
                        composable(Routes.CLUB) { e -> kz.siva.app.services.ClubScreen(nav, e.arguments?.getString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.GRADES) { kz.siva.app.services.GradesScreen(nav) }
                        composable(Routes.APPS) { kz.siva.app.services.ApplicationsScreen(nav) }
                        composable(Routes.CAFE) { kz.siva.app.services.CafeListScreen(nav) }
                        composable(Routes.CAFE_MENU) { e -> kz.siva.app.services.CafeMenuScreen(nav, e.arguments?.getString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.CAFE_ORDER) { e -> kz.siva.app.services.CafeOrderScreen(nav, e.arguments?.getString("id")?.toLongOrNull() ?: 0) }
                    }
                }
                if (TABS.any { it.route == route }) BottomBar(nav, route, unread)
            }
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, route: String?, unread: Int) {
    val c = Siva.c
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), horizontalArrangement = Arrangement.SpaceAround) {
            for (t in TABS) {
                val sel = route == t.route
                val label = tr(t.kk, t.ru, t.en)
                Column(
                    Modifier.weight(1f).fillMaxSize().clickable(role = Role.Tab) {
                        if (!sel) nav.navigate(if (t.route == Routes.SECTIONS) Routes.sections() else t.route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }.semantics { contentDescription = label },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        Box(Modifier.clip(RoundedCornerShape(999.dp)).background(if (sel) c.primarySoft else c.surface).padding(horizontal = 16.dp, vertical = 4.dp)) {
                            SIcon(t.icon, tint = if (sel) c.primary else c.muted, size = 22.dp)
                        }
                        if (t.route == Routes.INBOX && unread > 0) {
                            Box(Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = (-2).dp).clip(RoundedCornerShape(999.dp)).background(c.danger).padding(horizontal = 5.dp)) {
                                Text(if (unread > 9) "9+" else unread.toString(), color = c.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) c.primary else c.muted, maxLines = 1)
                }
            }
        }
    }
}

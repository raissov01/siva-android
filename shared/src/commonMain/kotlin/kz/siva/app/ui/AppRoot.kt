package kz.siva.app.ui

import kz.siva.app.platform.urlEncode
import kz.siva.app.platform.argString
import kz.siva.app.platform.testTagsAsResourceIdCompat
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavBackStackEntry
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
import kz.siva.app.core.lt
import kz.siva.app.logic.Nav
import kz.siva.app.ui.components.iconOf
import kz.siva.app.ui.web.WebScreen
import kz.siva.app.feature.ai.AiScreen
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.feature.campus.mentors.MentorsScreen
import kz.siva.app.feature.campus.market.MarketScreen
import kz.siva.app.feature.campus.news.CampusNewsScreen
import kz.siva.app.feature.campus.qa.QaScreen
import kz.siva.app.feature.campus.roommates.RoommatesScreen
import kz.siva.app.feature.campus.surveys.SurveysScreen
import kz.siva.app.feature.study.CardsScreen
import kz.siva.app.feature.study.FocusScreen
import kz.siva.app.feature.study.NoteScreen
import kz.siva.app.feature.study.NotesScreen
import kz.siva.app.feature.study.ReviewScreen
import kz.siva.app.feature.study.StudyToolsScreen
import kz.siva.app.feature.social.ForYouScreen
import kz.siva.app.feature.social.SocialFeedScreen
import kz.siva.app.feature.social.SocialPostScreen
import kz.siva.app.feature.grades.GpaSimScreen
import kz.siva.app.feature.grades.GradesScreen
import kz.siva.app.feature.grades.ROUTE_GPA_SIM
import kz.siva.app.feature.grades.ROUTE_SESSION_CALC
import kz.siva.app.feature.grades.SessionCalcScreen
import kz.siva.app.feature.timetable.MyGroupScreen
import kz.siva.app.feature.timetable.OfficialTimetableScreen
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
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
import kz.siva.app.ui.screens.NotifyScreen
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
    private val janitor: kz.siva.app.data.SessionJanitor,
) : ViewModel() {
    val unread = account.me.map { it?.inboxUnread ?: 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val needsConsent = account.me.map { it?.needsConsent == true }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** the avatar's letter: the account name, else the onboarding name */
    /** the server's FEATURE_* switches (empty until /api/config or its cached copy is read) */
    val features = content.config.map { it.features }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    /** the server offers Platonus (AppConfig.platonus); off = no Platonus UI anywhere */
    val platonus = content.config.map { it.platonus }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val signedIn = account.signedIn
    val initial = combine(account.me, settings.state) { me, s -> (me?.user?.name?.takeIf { it.isNotBlank() } ?: s.name).trim().take(1).uppercase() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private var started = false

    fun start() {
        if (started) return
        started = true
        content.refreshQuietly()
        // whatever ends the session (or switches the account), the previous account's data leaves the device
        janitor.watch(viewModelScope)
        // signed in or out (also inside a web page, whose session is written back to the token store): reload /api/me
        viewModelScope.launch {
            account.signedIn.drop(1).distinctUntilChanged().collect { runCatching { account.refreshMe() } }
        }
        viewModelScope.launch { if (account.signedIn.value) runCatching { account.refreshMe() } }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val SECTIONS = "sections?s={s}&t={t}"
    const val HUB = "hub/{id}"
    const val CALENDAR = "calendar"
    const val INBOX = "inbox"
    const val PROFILE = "profile"
    /** the profile screen; f = a field to open for editing at once ("university": the campus and market locks lead here) */
    const val PROFILE_FIELD = "profile?f={f}"
    fun profileField(f: String) = "profile?f=" + urlEncode(f)
    const val DETAIL = "detail/{ref}"
    const val TIMETABLE = "timetable"
    /** the university's official timetable (flag katu_timetable); the site shows it as a card on /timetable */
    const val OFFICIAL_TT = "timetable/official"
    /** «Менің тобым» (flag groups) */
    const val GROUP = "group"
    const val SIGNIN = "signin"
    const val CONSENT = "consent"
    const val SETTINGS = "settings"
    const val NOTIFY = "notify"
    const val SAVED = "saved"
    const val LICENCES = "licences"
    const val SERVICES = "services"
    const val GRADES = "grades"
    const val GPA = "gpa"
    /** the session calculator: no view of its own on the site, reached from the grades screen only */
    const val SESSION_CALC = "grades/session"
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
    const val LEARN = "learn"
    const val AI = "ai"
    const val ALL = "all"
    const val SEARCH = "search?q={q}"
    /* study tools (feature.study): device-only, no account needed */
    const val STUDY_TOOLS = "study/tools"
    const val NOTES = "study/notes"
    const val NOTE = "study/note?id={id}"
    const val CARDS = "study/cards"
    /** today's review, of all decks or of one subject (s) */
    const val REVIEW = "study/review?s={s}"
    /** the focus timer, optionally for one subject (s); flag focus */
    const val FOCUS = "study/focus?s={s}"
    /** every native quiz page (feature.quiz): p = the site path, mapped to its screen by QuizLinks.match; flag quiz */
    const val QUIZ = "quiz?p={p}"
    /* «Студент ағыны» (feature.social; view 'feed', site /feed): reachable when the catalog shows it, flag social_feed */
    const val SOCIAL = "social"
    /** one post with its comments (the site's /feed?id=<id>) */
    const val SOCIAL_POST = "social/post?id={id}"
    /** «Саған сай» (view 'foryou'); flag feed */
    const val FORYOU = "foryou"
    const val WEB = "web?p={p}&t={t}"

    fun search(q: String = "") = "search?q=" + urlEncode(q)
    fun note(id: String) = "study/note?id=" + urlEncode(id)
    fun review(subject: String = "") = "study/review?s=" + urlEncode(subject)
    fun focus(subject: String = "") = "study/focus?s=" + urlEncode(subject)
    fun quiz(path: String) = "quiz?p=" + urlEncode(path)
    fun socialPost(id: String) = "social/post?id=" + urlEncode(id)
    fun web(path: String, title: String = "") = webRoute(path, title)

    fun cafeMenu(id: Long) = "cafe/menu/$id"
    fun cafeOrder(id: Long) = "cafe/order/$id"

    fun sections(s: String = "", t: String = "") = "sections?s=" + urlEncode(s) + "&t=" + urlEncode(t)
    fun hub(id: String) = "hub/$id"
    fun detail(ref: String) = "detail/" + urlEncode(ref)
}

/*
 * Nav args: the route builders above percent-encode every value once (urlEncode); Navigation decodes path and query
 * args itself, so the screens read argString as is. Decoding again would turn a literal %2B into a space.
 */
internal fun searchArg(e: NavBackStackEntry): String = e.argString("q").orEmpty()
/** the grades feature's own links ([ROUTE_GPA_SIM] / [ROUTE_SESSION_CALC]) as app routes */
internal fun gradesLink(r: String): String? = when (r) {
    ROUTE_GPA_SIM -> Routes.GPA
    ROUTE_SESSION_CALC -> Routes.SESSION_CALC
    else -> null
}

/** the campus routes' one argument: the web view's parameter (the part after the colon of 'qa:12') */
private val prmArg = navArgument("p") { type = NavType.StringType; defaultValue = "" }
private fun prmOf(e: NavBackStackEntry): String = e.argString("p").orEmpty()

internal fun webArgs(e: NavBackStackEntry): Pair<String, String> = (e.argString("p") ?: "/").ifEmpty { "/" } to e.argString("t").orEmpty()

/** the four tabs (lib/nav.ts TABS) and their root routes; «ЖИ» is the emphasised one */
private val TAB_ROUTES = mapOf("home" to Routes.HOME, "learn" to Routes.LEARN, "ai" to Routes.AI, "all" to Routes.ALL)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppRoot(startRoute: String? = null, vm: RootViewModel = koinViewModel()) {
    val s by vm.settings.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.start() }
    CompositionLocalProvider(LocalLang provides s.lang, LocalPlatform provides koinInject(), LocalAppEnv provides koinInject()) {
        SivaTheme(s.theme) {
            val nav = rememberNavController()
            val entry by nav.currentBackStackEntryAsState()
            val route = entry?.destination?.route
            val unread by vm.unread.collectAsStateWithLifecycle()
            val initial by vm.initial.collectAsStateWithLifecycle()
            val features by vm.features.collectAsStateWithLifecycle()
            val signedIn by vm.signedIn.collectAsStateWithLifecycle()
            val platonus by vm.platonus.collectAsStateWithLifecycle()
            val back: () -> Unit = { nav.popBackStack() }
            val signIn: () -> Unit = { nav.navigate(Routes.SIGNIN) { launchSingleTop = true } }
            val openWeb: (String) -> Unit = { p -> nav.navigate(Routes.web(p)) }
            /** a site path a feature screen on [from] hands over: another native screen, else the site page ([Opener.handoff]) */
            val webFrom: (String) -> (String) -> Unit = { from -> { p -> nav.open(Opener.handoff(p, from)) } }
            /** a route behind its FEATURE_* switch ([flagOfRoute]) */
            val gated: @Composable (String, String, @Composable () -> Unit) -> Unit = { r, title, content ->
                val flag = flagOfRoute(r)
                if (flag == null) content() else FeatureGate(features, flag, title, back, content)
            }
            val tabId = TAB_ROUTES.entries.firstOrNull { it.value == route }?.key
            Column(Modifier.fillMaxSize().testTagsAsResourceIdCompat().background(Siva.c.bg).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                // edge-to-edge: a tab root has the tab bar under it (it pads for the navigation bar itself); every other
                // screen ends above the navigation bar here, so no screen draws its last row under the gesture handle
                Box(Modifier.weight(1f).statusBarsPadding().then(if (tabId == null) Modifier.navigationBarsPadding() else Modifier)) {
                    val start = remember { if (s.onboarded) Routes.HOME else Routes.ONBOARDING }
                    val header: @Composable (String) -> Unit = { id ->
                        val t = Nav.TABS.first { it.id == id }
                        RootHeader(lt(t.label), nav, unread, initial)
                    }
                    NavHost(nav, startDestination = start) {
                        composable(Routes.ONBOARDING) { OnboardingScreen(onDone = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }) }
                        composable(Routes.HOME) { Column { header("home"); HomeScreen(nav) } }
                        composable(Routes.LEARN) { Column { header("learn"); LearnScreen(nav) } }
                        composable(Routes.AI) {
                            val t = Nav.TABS.first { it.id == "ai" }
                            AiScreen(isTabRoot = true, onBack = back, onOpenWeb = openWeb, onSignIn = signIn,
                                header = { actions -> RootHeader(lt(t.label), nav, unread, initial, actions) })
                        }
                        composable(Routes.ALL) { Column { header("all"); AllScreen(nav) } }
                        composable(Routes.SEARCH, arguments = listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { e -> SearchScreen(nav, searchArg(e)) }
                        composable(Routes.WEB, arguments = listOf(navArgument("p") { type = NavType.StringType; defaultValue = "/" }, navArgument("t") { type = NavType.StringType; defaultValue = "" })) { e ->
                            val (p, t) = webArgs(e)
                            WebScreen(p, t, onBack = { nav.popBackStack() }, onSignIn = { nav.navigate(Routes.SIGNIN) { launchSingleTop = true } },
                                onNativePath = { path -> nav.leaveWebForQuiz(path, features) })
                        }
                        composable(Routes.SECTIONS, arguments = listOf(navArgument("s") { type = NavType.StringType; defaultValue = "" }, navArgument("t") { type = NavType.StringType; defaultValue = "" })) { e -> SectionsScreen(nav, e.argString("s").orEmpty(), e.argString("t").orEmpty()) }
                        composable(Routes.HUB) { e -> kz.siva.app.ui.screens.HubScreen(nav, e.argString("id").orEmpty()) }
                        composable(Routes.CALENDAR) { CalendarScreen(nav) }
                        composable(Routes.INBOX) { InboxScreen(nav) }
                        composable(Routes.PROFILE_FIELD, arguments = listOf(navArgument("f") { type = NavType.StringType; defaultValue = "" })) { e -> ProfileScreen(nav, field = e.argString("f").orEmpty()) }
                        composable(Routes.DETAIL) { e -> DetailScreen(nav, e.argString("ref").orEmpty()) }
                        composable(Routes.TIMETABLE) {
                            TimetableScreen(nav, officialOn = features["katu_timetable"] == true, groupOn = features["groups"] == true && signedIn)
                        }
                        composable(Routes.OFFICIAL_TT) {
                            FeatureGate(features, "katu_timetable", tr("Ресми сабақ кестесі", "Официальное расписание", "Official timetable"), back) {
                                OfficialTimetableScreen(onBack = back, onOpenWeb = openWeb, onSignIn = signIn)
                            }
                        }
                        composable(Routes.GROUP) {
                            FeatureGate(features, "groups", tr("Менің тобым", "Моя группа", "My group"), back) {
                                MyGroupScreen(onBack = back, onOpenWeb = openWeb, onSignIn = signIn)
                            }
                        }
                        composable(Routes.SIGNIN) { SignInScreen(nav) }
                        composable(Routes.CONSENT) { ConsentScreen(nav) }
                        composable(Routes.SETTINGS) { SettingsScreen(nav) }
                        composable(Routes.NOTIFY) { NotifyScreen(nav) }
                        composable(Routes.SAVED) { SavedScreen(nav) }
                        composable(Routes.LICENCES) { LicencesScreen(nav) }
                        composable(Routes.SERVICES) { kz.siva.app.services.ServicesScreen(nav) }
                        composable(Routes.PRINT) { kz.siva.app.services.PrintShopsScreen(nav) }
                        composable(Routes.PRINT_NEW) { e -> kz.siva.app.services.PrintNewScreen(nav, e.argString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.PRINT_JOB) { e -> kz.siva.app.services.PrintJobScreen(nav, e.argString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.LOSTFOUND) { kz.siva.app.services.LostFoundScreen(nav) }
                        composable(Routes.MAP) { kz.siva.app.services.MapScreen(nav) }
                        composable(Routes.CLUBS) { kz.siva.app.services.ClubsScreen(nav) }
                        composable(Routes.CLUB) { e -> kz.siva.app.services.ClubScreen(nav, e.argString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.GRADES) { GradesScreen(onBack = back, onOpen = { r -> gradesLink(r)?.let { nav.navigate(it) } }, platonus = platonus) }
                        composable(Routes.GPA) { GpaSimScreen(onBack = back, platonus = platonus) }
                        composable(Routes.SESSION_CALC) { SessionCalcScreen(onBack = back) }
                        composable(Routes.APPS) { kz.siva.app.services.ApplicationsScreen(nav) }
                        /* ---- study tools ---- */
                        composable(Routes.STUDY_TOOLS) { StudyToolsScreen(onBack = back, onOpen = { v -> nav.openView(v) }, onOpenWeb = webFrom(Routes.STUDY_TOOLS)) }
                        composable(Routes.NOTES) { NotesScreen(onBack = back, onOpenWeb = webFrom(Routes.NOTES)) }
                        composable(Routes.NOTE, arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })) { e ->
                            NoteScreen(e.argString("id").orEmpty(), onBack = back)
                        }
                        composable(Routes.CARDS) { CardsScreen(onBack = back, onOpenWeb = webFrom(Routes.CARDS)) }
                        composable(Routes.REVIEW, arguments = listOf(navArgument("s") { type = NavType.StringType; defaultValue = "" })) { e ->
                            ReviewScreen(onBack = back, subjectId = e.argString("s")?.takeIf { it.isNotEmpty() })
                        }
                        composable(Routes.FOCUS, arguments = listOf(navArgument("s") { type = NavType.StringType; defaultValue = "" })) { e ->
                            gated(Routes.FOCUS, tr("Фокус", "Фокус", "Focus")) { FocusScreen(onBack = back, subjectId = e.argString("s")?.takeIf { it.isNotEmpty() }) }
                        }
                        /* ---- quizzes: one route, the site path decides the screen ---- */
                        composable(Routes.QUIZ, arguments = listOf(navArgument("p") { type = NavType.StringType; defaultValue = "/quiz" })) { e ->
                            gated(Routes.QUIZ, tr("Квиздер", "Квизы", "Quizzes")) { QuizHost(e.argString("p").orEmpty().ifEmpty { "/quiz" }, nav, signIn) }
                        }
                        /* ---- «Студент ағыны» and «Саған сай» ---- */
                        val consent: () -> Unit = { nav.navigate(Routes.CONSENT) { launchSingleTop = true } }
                        composable(Routes.SOCIAL) {
                            gated(Routes.SOCIAL, tr("Студент ағыны", "Студенческая лента", "Student feed")) {
                                SocialFeedScreen(onBack = back, onOpenPost = { id -> nav.navigate(Routes.socialPost(id)) }, onOpenWeb = webFrom(Routes.SOCIAL),
                                    onSignIn = signIn, onConsent = consent)
                            }
                        }
                        composable(Routes.SOCIAL_POST, arguments = listOf(navArgument("id") { type = NavType.StringType; defaultValue = "" })) { e ->
                            gated(Routes.SOCIAL_POST, tr("Студент ағыны", "Студенческая лента", "Student feed")) {
                                SocialPostScreen(e.argString("id").orEmpty(), onBack = back, onOpenWeb = webFrom(Routes.SOCIAL_POST), onSignIn = signIn, onConsent = consent)
                            }
                        }
                        composable(Routes.FORYOU) {
                            gated(Routes.FORYOU, tr("Саған сай", "Подобрано для тебя", "Picked for you")) {
                                ForYouScreen(onBack = back, onOpenItem = { kind, id -> nav.openView("$kind:$id") }, onEditProfile = { nav.navigate(Routes.PROFILE) })
                            }
                        }
                        /* ---- campus-life services ---- */
                        val campusOpen: (String) -> Unit = { r -> nav.navigate(r) }
                        composable(CampusRoutes.QA, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.QA, tr("Сұрақ-жауап", "Вопросы и ответы", "Q&A")) { QaScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.QA), signIn) }
                        }
                        composable(CampusRoutes.MARKET, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.MARKET, tr("Тегін заттар", "Отдам даром", "Free stuff")) { MarketScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.MARKET), signIn) }
                        }
                        composable(CampusRoutes.ROOMMATES, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.ROOMMATES, tr("Пәтерлес", "Соседи по жилью", "Roommates")) { RoommatesScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.ROOMMATES), signIn) }
                        }
                        composable(CampusRoutes.MENTORS, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.MENTORS, tr("Менторлар", "Менторы", "Mentors")) { MentorsScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.MENTORS), signIn) }
                        }
                        composable(CampusRoutes.SURVEYS, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.SURVEYS, tr("Сауалнамалар", "Опросы", "Surveys")) { SurveysScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.SURVEYS), signIn) }
                        }
                        composable(CampusRoutes.CAMPUS, arguments = listOf(prmArg)) { e ->
                            gated(CampusRoutes.CAMPUS, tr("Университет жаңалықтары", "Новости университета", "University news")) { CampusNewsScreen(prmOf(e), back, campusOpen, webFrom(CampusRoutes.CAMPUS), signIn) }
                        }
                        composable(Routes.CAFE) { kz.siva.app.services.CafeListScreen(nav) }
                        composable(Routes.CAFE_MENU) { e -> kz.siva.app.services.CafeMenuScreen(nav, e.argString("id")?.toLongOrNull() ?: 0) }
                        composable(Routes.CAFE_ORDER) { e -> kz.siva.app.services.CafeOrderScreen(nav, e.argString("id")?.toLongOrNull() ?: 0) }
                    }
                    if (startRoute != null) LaunchedEffect(Unit) { nav.openLaunchRoute(startRoute) }
                }
                if (tabId != null) BottomBar(nav, tabId)
            }
        }
    }
}

/**
 * The iOS debug launch hook's route (-sivaRoute, DEBUG builds only, docs/IOS.md): a tab id, a site path ('/grants',
 * opened the way a link to it opens), or an app route as is ('calendar', 'study/tools', 'web?p=/grants').
 */
private fun NavHostController.openLaunchRoute(r: String) {
    when {
        r in Nav.TAB_IDS -> openTab(r)
        r.startsWith("/") -> open(Opener.targetOfPath(r) ?: OpenTarget.Web(r))
        // an unknown route is ignored, not a crash
        else -> runCatching { navigate(r) }
    }
}

/** the phone tab bar: Бүгін · Оқу · ЖИ · Барлығы, «ЖИ» as a filled round button (globals.css .tab-ai .pill) */
@Composable
private fun BottomBar(nav: NavHostController, current: String) {
    val c = Siva.c
    Column(Modifier.fillMaxWidth().background(c.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), horizontalArrangement = Arrangement.SpaceAround) {
            for (t in Nav.TABS) {
                val sel = current == t.id
                val label = lt(t.label)
                val ai = t.id == "ai"
                Column(
                    Modifier.weight(1f).fillMaxSize().clickable(role = Role.Tab) { if (!sel) nav.openTab(t.id) }
                        .semantics { contentDescription = label; selected = sel }.testTag("tab-" + t.id),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    if (ai) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(if (sel) c.primaryPress else c.primary), contentAlignment = Alignment.Center) {
                            SIcon(iconOf(t.icon), tint = c.onPrimary, size = 22.dp)
                        }
                    } else {
                        Box(Modifier.clip(RoundedCornerShape(999.dp)).background(if (sel) c.primarySoft else c.surface).padding(horizontal = 16.dp, vertical = 4.dp)) {
                            SIcon(iconOf(t.icon), tint = if (sel) c.primary else c.muted, size = 22.dp)
                        }
                    }
                    Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) c.primary else c.muted, maxLines = 1,
                        fontWeight = if (ai) FontWeight.Bold else null)
                }
            }
        }
    }
}

package kz.siva.app.di

import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kz.siva.app.core.Prefs
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.InboxRepository
import kz.siva.app.data.LocalRepository
import kz.siva.app.data.SivaDb
import kz.siva.app.feature.ai.aiFeatureModule
import kz.siva.app.feature.campus.campusFeatureModule
import kz.siva.app.feature.quiz.quizFeatureModule
import kz.siva.app.feature.social.socialFeatureModule
import kz.siva.app.feature.study.studyFeatureModule
import kz.siva.app.feature.grades.gradesFeatureModule
import kz.siva.app.feature.timetable.timetableFeatureModule
import kz.siva.app.net.Api
import kz.siva.app.net.ApiEnv
import kz.siva.app.platform.WebCookies
import kz.siva.app.ui.RootViewModel
import kz.siva.app.ui.CatalogViewModel
import kz.siva.app.ui.screens.AccountViewModel
import kz.siva.app.ui.screens.NotifyViewModel
import kz.siva.app.ui.screens.CalendarViewModel
import kz.siva.app.ui.screens.DetailViewModel
import kz.siva.app.ui.screens.HomeViewModel
import kz.siva.app.ui.screens.InboxViewModel
import kz.siva.app.ui.screens.OnboardingViewModel
import kz.siva.app.ui.screens.SectionsViewModel
import kz.siva.app.ui.screens.SignInViewModel
import kz.siva.app.ui.screens.TimetableViewModel
import kz.siva.app.services.CafeViewModel
import kz.siva.app.services.StudyViewModel
import kz.siva.app.services.ClubsViewModel
import kz.siva.app.services.PrintViewModel
import kz.siva.app.services.LostFoundViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

/**
 * Shared graph. The platform module supplies: com.russhwolf.settings.Settings, TokenStore (Keystore / Keychain),
 * HttpClientEngine (OkHttp / Darwin), RoomDatabase.Builder<SivaDb>, PlatformActions and AppEnv.
 * Koin, not Hilt: Hilt is Android-only; Koin runs in commonMain and has Compose-ViewModel support on both platforms.
 */
val appModule = module {
    single { Prefs(get(), get()) }
    single<ApiEnv> {
        val p: Prefs = get()
        object : ApiEnv {
            override val baseUrl: String get() = p.baseUrl
            override val serverLang: String get() = p.value.lang.serverLang
        }
    }
    single { Api(get(), get(), get()) }
    single { get<RoomDatabase.Builder<SivaDb>>().setQueryCoroutineContext(Dispatchers.IO).build() }
    single { get<SivaDb>().cache() }
    single { ContentRepository(get(), get()) }
    single { AccountRepository(get(), get(), getOrNull<WebCookies>() ?: WebCookies.None) }
    single {
        val prefs: Prefs = get()
        kz.siva.app.data.SessionJanitor(get(), get<AccountRepository>().me, get(), { prefs.baseUrl }, getOrNull<WebCookies>() ?: WebCookies.None,
            accountCaches = listOf(
                { get<kz.siva.app.feature.timetable.TimetableRepository>().clear() },
                { get<kz.siva.app.feature.grades.GradesStore>().clearAll() },
                { get<kz.siva.app.feature.quiz.LiveIdentityStore>().clear() },
                { get<kz.siva.app.feature.social.SocialRepository>().clear() },
            ),
            deviceCaches = listOf(
                { get<kz.siva.app.feature.study.StudyStore>().clearAll() },
                { get<kz.siva.app.feature.ai.ChatStore>().save(emptyList()) },
            ))
    }
    single { InboxRepository(get()) }
    single { LocalRepository(get()) }
    single { kz.siva.app.services.CafeRepository(get()) }
    single { kz.siva.app.services.ClubsRepository(get()) }
    single { kz.siva.app.services.PrintRepository(get()) }

    viewModelOf(::RootViewModel)
    viewModelOf(::CatalogViewModel)
    viewModelOf(::OnboardingViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::SectionsViewModel)
    viewModelOf(::NotifyViewModel)
    viewModelOf(::DetailViewModel)
    viewModelOf(::TimetableViewModel)
    viewModelOf(::CalendarViewModel)
    viewModelOf(::InboxViewModel)
    viewModelOf(::SignInViewModel)
    viewModelOf(::AccountViewModel)
    viewModelOf(::CafeViewModel)
    viewModelOf(::StudyViewModel)
    viewModelOf(::ClubsViewModel)
    viewModelOf(::PrintViewModel)
    viewModelOf(::LostFoundViewModel)
}

fun initKoin(platform: Module, extra: KoinAppDeclaration = {}) = startKoin {
    extra()
    modules(platform, appModule, timetableFeatureModule, aiFeatureModule, gradesFeatureModule, studyFeatureModule, quizFeatureModule, campusFeatureModule, socialFeatureModule)
}

package kz.siva.app.feature.social

import kz.siva.app.core.Prefs
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import kz.siva.app.data.ContentSource
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** «Студент ағыны» and «Саған сай». Needs what appModule and the platform module already provide (Api, CacheDao,
    AccountRepository, ContentRepository, Prefs, ApiEnv, TokenStore, HttpClientEngine); add it next to them in initKoin. */
val socialFeatureModule = module {
    single<SocialSource> { SocialApi(get()) }
    single<SocialCache> { RoomSocialCache(get()) }
    single { SocialRepository(get(), get(), get<AccountRepository>().signedIn) }
    single { SocialImageLoader(get(), get(), get()) }
    viewModel { val prefs = get<Prefs>(); SocialFeedViewModel(get()) { prefs.value.lang } }
    viewModel { val prefs = get<Prefs>(); SocialPostViewModel(get()) { prefs.value.lang } }
    viewModel { ForYouViewModel(get<ContentRepository>() as ContentSource, get()) }
}

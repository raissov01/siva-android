package kz.siva.app.feature.quiz

import kotlinx.coroutines.flow.StateFlow
import kz.siva.app.data.AccountRepository
import kz.siva.app.data.ContentRepository
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin for the native quizzes. Needs from the app graph (appModule + platform module): Api, ApiEnv, TokenStore,
 * HttpClientEngine, ContentRepository (the cached /api/config) and AccountRepository. Load it next to appModule:
 * `modules(platform, appModule, quizFeatureModule)`.
 */
val quizFeatureModule = module {
    single { QuizApi(get()) }
    single { QuizNet(get(), get(), get()) }
    single<QuizMediaLoader> { get<QuizNet>() }
    single<LiveTransport> { get<QuizNet>() }
    single { LiveIdentityStore() }
    single<QuizSession> {
        val content: ContentRepository = get()
        val account: AccountRepository = get()
        object : QuizSession {
            override val signedIn: StateFlow<Boolean> get() = account.signedIn
            override val needsConsent: Boolean get() = account.me.value?.needsConsent == true
            override fun feature(name: String): Boolean {
                val f = content.config.value.features
                return f.isEmpty() || f[name] == true
            }
        }
    }
    viewModel { QuizListViewModel(get(), get()) }
    viewModel { QuizDetailViewModel(get(), get()) }
    viewModel { QuizPlayViewModel(get(), get()) }
    viewModel { HomeworkViewModel(get(), get()) }
    viewModel { HomeworkReportViewModel(get(), get()) }
    viewModel { LiveJoinViewModel(get(), get()) }
    viewModel { LiveViewModel(get(), get(), get(), get()) }
}

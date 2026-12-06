package kz.siva.app.feature.ai

import kz.siva.app.data.AccountRepository
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Add to the app's modules next to `appModule`: needs Api, Settings, Prefs and AccountRepository from it. */
val aiFeatureModule = module {
    single<ChatApi> { HttpChatApi(get()) }
    single<ChatStore> { SettingsChatStore(get()) }
    viewModel { AiViewModel(get(), get(), get(), get<AccountRepository>().signedIn) }
}

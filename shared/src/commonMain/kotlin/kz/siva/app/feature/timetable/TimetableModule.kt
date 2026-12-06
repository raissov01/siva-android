package kz.siva.app.feature.timetable

import kz.siva.app.data.AccountRepository
import kz.siva.app.platform.nowMs
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Koin graph of the official timetable / group screens. Needs from the app module: Api, AccountRepository and the
    platform's multiplatform-settings `Settings`. Add it next to `appModule` in `initKoin`. */
val timetableFeatureModule = module {
    single { TimetableApi(get()) }
    single {
        val account: AccountRepository = get()
        TimetableRepository(
            api = get(),
            user = object : UserIdSource {
                // the known account only when it was answered for the token held now (a web page may have switched it)
                override suspend fun userId(): Long? = account.userId()
            },
            settings = get(),
            now = ::nowMs,
            signedIn = { account.signedIn.value },
            epoch = { get<kz.siva.app.data.SessionJanitor>().epoch },
        )
    }
    viewModel { OfficialTimetableViewModel(get(), get()) }
    viewModel { MyGroupViewModel(get(), get()) }
}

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
                override suspend fun userId(): Long? {
                    if (!account.signedIn.value) return null
                    val known = account.me.value?.user
                    return (known ?: account.refreshMe().user)?.id
                }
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

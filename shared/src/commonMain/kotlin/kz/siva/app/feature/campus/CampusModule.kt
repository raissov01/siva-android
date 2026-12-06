package kz.siva.app.feature.campus

import kotlinx.coroutines.flow.StateFlow
import kz.siva.app.data.AccountRepository
import kz.siva.app.feature.campus.qa.QaApi
import kz.siva.app.feature.campus.qa.QaAskViewModel
import kz.siva.app.feature.campus.qa.QaListViewModel
import kz.siva.app.feature.campus.qa.QaThreadViewModel
import kz.siva.app.net.MeResp
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** the app's own session, read through its AccountRepository */
class AccountSession(private val accounts: AccountRepository) : CampusSession {
    override val me: StateFlow<MeResp?> get() = accounts.me
}

/** Koin graph of the campus-life services; add it next to appModule: `modules(platform, appModule, campusFeatureModule)`. */
val campusFeatureModule = module {
    single<CampusSession> { AccountSession(get()) }
    single { ReportApi(get()) }

    single { QaApi(get()) }
    viewModelOf(::QaListViewModel)
    viewModelOf(::QaAskViewModel)
    viewModelOf(::QaThreadViewModel)
}

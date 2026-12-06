package kz.siva.app.feature.campus

import kotlinx.coroutines.flow.StateFlow
import kz.siva.app.data.AccountRepository
import kz.siva.app.feature.campus.qa.QaApi
import kz.siva.app.feature.campus.qa.QaAskViewModel
import kz.siva.app.feature.campus.qa.QaListViewModel
import kz.siva.app.feature.campus.qa.QaThreadViewModel
import kz.siva.app.feature.campus.market.MarketApi
import kz.siva.app.feature.campus.market.MarketGridViewModel
import kz.siva.app.feature.campus.market.MarketItemViewModel
import kz.siva.app.feature.campus.market.MarketMineViewModel
import kz.siva.app.feature.campus.market.MarketPublishViewModel
import kz.siva.app.feature.campus.roommates.RmListingViewModel
import kz.siva.app.feature.campus.roommates.RmNewViewModel
import kz.siva.app.feature.campus.roommates.RmRequestsViewModel
import kz.siva.app.feature.campus.roommates.RoommatesApi
import kz.siva.app.feature.campus.roommates.RoommatesHomeViewModel
import kz.siva.app.feature.campus.mentors.MentorsApi
import kz.siva.app.feature.campus.mentors.MentorsHomeViewModel
import kz.siva.app.feature.campus.mentors.MentorsMeViewModel
import kz.siva.app.feature.campus.surveys.SurveyFlowViewModel
import kz.siva.app.feature.campus.surveys.SurveyListViewModel
import kz.siva.app.feature.campus.surveys.SurveysApi
import kz.siva.app.feature.campus.news.CampusApi
import kz.siva.app.feature.campus.news.CampusFeedViewModel
import kz.siva.app.feature.campus.news.CampusPostViewModel
import kz.siva.app.net.MeResp
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** the app's own session, read through its AccountRepository */
class AccountSession(private val accounts: AccountRepository) : CampusSession {
    override val me: StateFlow<MeResp?> get() = accounts.me
    override val signedIn: StateFlow<Boolean> get() = accounts.signedIn
}

/** Koin graph of the campus-life services; add it next to appModule: `modules(platform, appModule, campusFeatureModule)`. */
val campusFeatureModule = module {
    single<CampusSession> { AccountSession(get()) }
    single { ReportApi(get()) }

    single { QaApi(get()) }
    viewModelOf(::QaListViewModel)
    viewModelOf(::QaAskViewModel)
    viewModelOf(::QaThreadViewModel)

    single { MarketApi(get()) }
    viewModelOf(::MarketGridViewModel)
    viewModelOf(::MarketItemViewModel)
    viewModelOf(::MarketPublishViewModel)
    viewModelOf(::MarketMineViewModel)

    single { RoommatesApi(get()) }
    viewModelOf(::RoommatesHomeViewModel)
    viewModelOf(::RmListingViewModel)
    viewModelOf(::RmNewViewModel)
    viewModelOf(::RmRequestsViewModel)

    single { MentorsApi(get()) }
    viewModelOf(::MentorsHomeViewModel)
    viewModelOf(::MentorsMeViewModel)

    single { SurveysApi(get()) }
    viewModelOf(::SurveyListViewModel)
    viewModelOf(::SurveyFlowViewModel)

    single { CampusApi(get()) }
    viewModelOf(::CampusFeedViewModel)
    viewModelOf(::CampusPostViewModel)
}

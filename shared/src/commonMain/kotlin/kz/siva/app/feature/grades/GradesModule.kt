package kz.siva.app.feature.grades

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Koin wiring of the grades feature: add `gradesFeatureModule` to the app's module list. Needs Settings, Api, AccountRepository, LocalRepository. */
val gradesFeatureModule = module {
    single { GradesStore(get()) }
    single { PlatonusReader(get(), get(), get()) }
    viewModelOf(::GradesViewModel)
    viewModelOf(::GpaSimViewModel)
    viewModelOf(::SessionCalcViewModel)
}

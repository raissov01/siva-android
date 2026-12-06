package kz.siva.app.feature.grades

import kotlinx.coroutines.flow.first
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Koin wiring of the grades feature: add `gradesFeatureModule` to the app's module list. Needs Settings, Api, AccountRepository, LocalRepository. */
val gradesFeatureModule = module {
    single { GradesStore(get()) }
    single {
        val content: kz.siva.app.data.ContentRepository = get()
        PlatonusReader(get(), get(), get(), platonusOn = {
            // the config read from the device cache or the server decides; a short wait on a cold start
            kotlinx.coroutines.withTimeoutOrNull(3_000) { content.configKnown.first { it } }
            if (content.configKnown.value) content.config.value.platonus else null
        }, owner = { get<kz.siva.app.data.SessionJanitor>().owner }, epoch = { get<kz.siva.app.data.SessionJanitor>().epoch })
    }
    viewModelOf(::GradesViewModel)
    viewModelOf(::GpaSimViewModel)
    viewModelOf(::SessionCalcViewModel)
}

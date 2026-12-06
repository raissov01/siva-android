package kz.siva.app.feature.study

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/**
 * Koin bindings of the study tools. Needs from the app graph: com.russhwolf.settings.Settings and
 * kz.siva.app.data.LocalRepository (the timetable, read only). Add it next to appModule:
 * `modules(platform, appModule, studyFeatureModule)`.
 */
val studyFeatureModule = module {
    single { StudyStore(get()) }
    single<SubjectSource> { LocalSubjectSource(get()) }

    viewModelOf(::NotesViewModel)
    viewModelOf(::NoteEditorViewModel)
    viewModelOf(::CardsViewModel)
    viewModelOf(::ReviewViewModel)
    viewModelOf(::FocusViewModel)
}

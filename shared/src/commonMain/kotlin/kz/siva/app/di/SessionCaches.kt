package kz.siva.app.di

import kz.siva.app.feature.ai.ChatStore
import kz.siva.app.feature.grades.GradesStore
import kz.siva.app.feature.quiz.LiveIdentityStore
import kz.siva.app.feature.social.SocialRepository
import kz.siva.app.feature.study.StudyStore
import kz.siva.app.feature.timetable.TimetableRepository

/**
 * Which store [kz.siva.app.data.SessionJanitor] empties when. The rule: [account] holds only copies of what the server
 * has and gives again after the next sign-in (the official timetable, the Platonus gradebook copy, the live-room rejoin
 * keys the server issued, the student feed pages and topics); a plain sign-out or a 401 empties them. Whatever was made
 * on this phone and exists nowhere else (hand-entered scores, own subjects, the GPA plan and simulator, session what-if
 * marks, study notes and cards, the AI chat history, the «Саған сай» seen marks and their switch) is [device]: it goes
 * only with the account's deletion, as the site keeps its device state on sign-out. The stores are got lazily: building
 * the janitor builds none of them.
 */
class SessionCaches(
    timetable: () -> TimetableRepository,
    grades: () -> GradesStore,
    live: () -> LiveIdentityStore,
    social: () -> SocialRepository,
    study: () -> StudyStore,
    chat: () -> ChatStore,
) {
    val account: List<() -> Unit> = listOf(
        { timetable().clear() },
        { grades().dropPlCache() },
        { live().clear() },
        { social().clearAccount() },
    )

    val device: List<() -> Unit> = listOf(
        { grades().clearAll() },
        { social().clearDevice() },
        { study().clearAll() },
        { chat().save(emptyList()) },
    )
}

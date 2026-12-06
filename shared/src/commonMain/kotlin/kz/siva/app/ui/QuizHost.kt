package kz.siva.app.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import kz.siva.app.feature.quiz.QuizDest
import kz.siva.app.feature.quiz.QuizGuestScreen
import kz.siva.app.feature.quiz.QuizHomeworkReportScreen
import kz.siva.app.feature.quiz.QuizHomeworkScreen
import kz.siva.app.feature.quiz.QuizJoinScreen
import kz.siva.app.feature.quiz.QuizLinks
import kz.siva.app.feature.quiz.QuizListScreen
import kz.siva.app.feature.quiz.QuizLiveScreen
import kz.siva.app.feature.quiz.QuizPlayScreen
import kz.siva.app.feature.quiz.QuizScreen
import kz.siva.app.feature.quiz.QuizSharedScreen
import kz.siva.app.platform.argString
import kz.siva.app.platform.urlEncode
import kz.siva.app.ui.web.WebScreen

/**
 * The one [Routes.QUIZ] destination: the site path [path] picks its screen through [QuizLinks.match]. Quiz-to-quiz
 * links (onOpenPath) stay inside this route family; what a quiz screen hands to onOpenWeb goes through [Opener.handoff].
 */
@Composable
internal fun QuizHost(path: String, nav: NavController, onSignIn: () -> Unit) {
    val back: () -> Unit = { nav.popBackStack() }
    val web: (String) -> Unit = { p -> nav.open(Opener.handoff(p, Routes.QUIZ)) }
    val go: (String) -> Unit = { p -> nav.openQuizPath(p) }
    when (val d = QuizLinks.match(path)) {
        is QuizDest.Library -> QuizListScreen(
            onBack = back, onOpenQuiz = { id -> go("/quiz/" + urlEncode(id)) }, onJoin = { go("/quiz/join") },
            onOpenWeb = web, onSignIn = onSignIn, onOpenPath = go, initialTab = d.tab,
        )
        is QuizDest.Quiz -> QuizScreen(d.id, onBack = back, onOpenPath = go, onOpenWeb = web, onSignIn = onSignIn)
        is QuizDest.Shared -> QuizSharedScreen(d.code, onBack = back, onOpenPath = go, onOpenWeb = web, onSignIn = onSignIn)
        is QuizDest.Play -> QuizPlayScreen(
            d.id, onBack = back, onOpenPath = go, onOpenWeb = web, onSignIn = onSignIn,
            share = d.share, attempt = d.attempt, retry = d.retry, from = d.from, limit = d.limit,
        )
        is QuizDest.Guest -> QuizGuestScreen(d.code, onBack = back, onOpenPath = go, onOpenWeb = web, onSignIn = onSignIn)
        // joining replaces the join screen with the room (and the room asking for a nickname with the join screen)
        is QuizDest.Join -> QuizJoinScreen(onBack = back, onJoined = { c -> nav.replaceQuizPath("/quiz/live/" + urlEncode(c)) }, initialCode = d.code)
        is QuizDest.Live -> QuizLiveScreen(d.code, onBack = back, onJoin = { c -> nav.replaceQuizPath("/quiz/join?code=" + urlEncode(c)) }, onOpenPath = go)
        is QuizDest.HomeworkTask -> QuizHomeworkScreen(d.code, onBack = back, onOpenPath = go, onOpenWeb = web, onSignIn = onSignIn)
        is QuizDest.HomeworkReport -> QuizHomeworkReportScreen(d.id, onBack = back, onOpenPath = go, onSignIn = onSignIn)
        // never reached through Opener (it sends these to the web route), kept total
        is QuizDest.Web -> WebScreen(d.path, onBack = back, onSignIn = onSignIn)
        null -> WebScreen(path, onBack = back, onSignIn = onSignIn)
    }
}

/**
 * A path a quiz screen opens: a native quiz page stays in the quiz family; going back to the page right below
 * (the play screen's «back to the quiz») pops instead of stacking a second copy; anything else via [Opener.handoff].
 */
internal fun NavController.openQuizPath(path: String) {
    when (val t = Opener.quizTarget(path) ?: Opener.handoff(path, Routes.QUIZ)) {
        is OpenTarget.Native -> {
            val prev = previousBackStackEntry
            if (prev?.destination?.route == Routes.QUIZ && prev.argString("p") == path) popBackStack() else navigate(t.route)
        }
        else -> open(t)
    }
}

private fun NavController.replaceQuizPath(path: String) {
    popBackStack()
    navigate(Routes.quiz(path))
}

/**
 * A same-site page the web view is about to load: a native quiz page leaves the web view for its screen (the web
 * entry is replaced). False = the web view loads it. Only quiz pages, and only while the quiz switch is on.
 */
internal fun NavController.leaveWebForQuiz(path: String, features: Map<String, Boolean>): Boolean {
    val t = Opener.quizTarget(path) as? OpenTarget.Native ?: return false
    if (gateOf(features, "quiz") != Gate.OPEN) return false
    navigate(t.route) { popUpTo(Routes.WEB) { inclusive = true } }
    return true
}

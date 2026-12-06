package kz.siva.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kz.siva.app.core.tr
import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.ui.components.Empty
import kz.siva.app.ui.components.TopBar
import kz.siva.app.ui.icons.SivaIcons

/** what a screen behind a FEATURE_* switch shows: the screen, or «switched off» once the config says so */
enum class Gate { OPEN, OFF }

/**
 * Pure. Like the site's <Feature>: on -> the screen; a config that came from the server (or its cached copy) with the
 * switch off or missing -> «not available». No config yet (no features at all, e.g. the first start offline) -> the
 * screen, which handles a failing server itself.
 */
fun gateOf(features: Map<String, Boolean>, flag: String): Gate = when {
    features.isEmpty() -> Gate.OPEN
    flag in DEFAULT_ON -> if (features[flag] == false) Gate.OFF else Gate.OPEN
    else -> if (features[flag] == true) Gate.OPEN else Gate.OFF
}

/** switches the site reads as on unless the config says false: `social_feed` (lib/social-api.ts; the catalog's probe in
    CatalogViewModel and SocialConfig.parse read it the same way). A 404 of /api/social/topics is the feature's own
    «not available» state, shown by its screens. */
val DEFAULT_ON = setOf("social_feed")

/**
 * The FEATURE_* switch (from /api/config) a native route sits behind, null when it has none. Pure; the NavHost wraps
 * these routes in [FeatureGate]. Notes, cards, review and the tools page have no switch on the site either.
 */
fun flagOfRoute(route: String): String? = when (route.substringBefore('?')) {
    Routes.OFFICIAL_TT -> "katu_timetable"
    Routes.GROUP -> "groups"
    Routes.FOCUS.substringBefore('?') -> "focus"
    Routes.QUIZ.substringBefore('?') -> "quiz"
    CampusRoutes.QA.substringBefore('?') -> "courseqa"
    CampusRoutes.MARKET.substringBefore('?') -> "market"
    CampusRoutes.ROOMMATES.substringBefore('?') -> "roommates"
    CampusRoutes.MENTORS.substringBefore('?') -> "mentors"
    CampusRoutes.SURVEYS.substringBefore('?') -> "surveys"
    CampusRoutes.CAMPUS.substringBefore('?') -> "campus"
    Routes.SOCIAL, Routes.SOCIAL_POST.substringBefore('?') -> "social_feed"
    Routes.FORYOU -> "feed"
    else -> null
}

/** a native screen behind [flag]: shown when [gateOf] opens it, else a plain «not available» page with a way back */
@Composable
fun FeatureGate(features: Map<String, Boolean>, flag: String, title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    when (gateOf(features, flag)) {
        Gate.OPEN -> content()
        Gate.OFF -> Column(Modifier.fillMaxSize().testTag("feature-off")) {
            TopBar(title, onBack = onBack)
            Column(Modifier.padding(16.dp)) {
                Empty(SivaIcons.Info, tr("Бұл бөлім қазір қолжетімсіз.", "Этот раздел сейчас недоступен.", "This section is not available right now."))
            }
        }
    }
}

package kz.siva.app.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kz.siva.app.ui.OpenTarget
import kz.siva.app.ui.Routes

/** a notification's link opens inside the app: a native screen when there is one, else the in-app site page */
class InboxLinkTest {
    @Test fun nativeScreensFirst() {
        assertEquals(OpenTarget.Native(Routes.detail("event:5")), inboxTarget("/event/5"))
        assertEquals(OpenTarget.Native(Routes.CALENDAR), inboxTarget("/calendar"))
        assertEquals(OpenTarget.Native(Routes.sections("grants", "")), inboxTarget("/grants"))
    }

    @Test fun unknownPathsStayInTheApp() {
        assertEquals(OpenTarget.Web("/some/unknown/page"), inboxTarget("/some/unknown/page"))
    }
}

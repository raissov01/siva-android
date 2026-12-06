package kz.siva.app.ui.web

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebPrefsJsTest {
    @Test
    fun carriesLanguageAndTheme() {
        val js = WebLinks.prefsJs("kk", dark = true)
        assertTrue("s.lang='kk'" in js && "s.theme='dark'" in js)
        assertTrue("'studenthub.v1'" in js)
        assertTrue("s.theme='light'" in WebLinks.prefsJs("ru", dark = false))
    }

    @Test
    fun unknownLanguageFallsBackToKazakh() {
        val js = WebLinks.prefsJs("de'x", dark = false)
        assertTrue("s.lang='kk'" in js)
        assertFalse("de'x" in js)
    }
}

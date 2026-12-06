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

    @Test
    fun bootPageWritesPrefsThenReplacesItself() {
        val h = WebLinks.bootHtml("https://studenthub.studywithraissov.com/journey?t=a&x=1", "ru", dark = true)
        assertTrue(WebLinks.prefsJs("ru", dark = true) in h)
        assertTrue("location.replace('https://studenthub.studywithraissov.com/journey?t=a&x=1')" in h)
        assertTrue(h.indexOf("localStorage") < h.indexOf("location.replace"))
    }

    @Test
    fun bootPageUrlCannotBreakOut() {
        val h = WebLinks.bootHtml("https://s.kz/a'b</script><x>\\", "kk", dark = false)
        assertFalse("a'b" in h)
        assertFalse("</script><x>" in h)
        assertTrue("a\\u0027b" in h)
    }
}

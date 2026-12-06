package kz.siva.app.ui.web

import kotlin.test.Test
import kotlin.test.assertEquals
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

    @Test
    fun profileFieldsTheAppHasGoInAsJson() {
        val js = WebLinks.prefsJs("kk", dark = false, WebLinks.WebProfile(name = "Айгерім", spec = "it", course = 2, city = "astana"))
        assertTrue("""p={"name":"Айгерім","spec":"it","course":2,"city":"astana"}""" in js)
        // copied field by field into the site's own profile object, which keeps its other fields, and only where the
        // site holds nothing: a course changed on a site page is not reverted by the next load
        assertTrue("for(var f in p){var v=q[f];if(v===undefined||v===null||v===''||v===0){q[f]=p[f];ch=true;}}" in js)
        assertTrue("s.profile=q" in js)
    }

    @Test
    fun emptyProfileFieldsAreNotWritten() {
        val js = WebLinks.prefsJs("ru", dark = false, WebLinks.WebProfile(name = "  ", spec = "", course = 0, city = ""))
        assertTrue("p={}" in js)
        val onlyCourse = WebLinks.prefsJs("ru", dark = false, WebLinks.WebProfile(course = 3))
        assertTrue("p={\"course\":3}" in onlyCourse)
        // a course outside 1..6 is not a course
        assertTrue("p={}" in WebLinks.prefsJs("ru", dark = false, WebLinks.WebProfile(course = 9)))
    }

    @Test
    fun onboardedIsOnlyEverSetToTrue() {
        assertTrue("s.onboarded=true" in WebLinks.prefsJs("kk", dark = false, onboarded = true))
        assertFalse("onboarded" in WebLinks.prefsJs("kk", dark = false, onboarded = false))
    }

    @Test
    fun profileTextCannotBreakOutOfTheScript() {
        val evil = "x'</script><script>alert(1)</script>\"\u2028&"
        val js = WebLinks.prefsJs("kk", dark = false, WebLinks.WebProfile(name = evil))
        assertFalse("</script>" in js)
        assertFalse("<" in js.substringAfter("p=").substringBefore(",q="))
        assertFalse('\u2028' in js)
        assertTrue("\\u003c/script\\u003e" in js)
        assertTrue("\\\"" in js)
        val h = WebLinks.bootHtml("https://s.kz/x", "kk", dark = false, WebLinks.WebProfile(name = evil))
        assertTrue(h.indexOf("</script>") == h.lastIndexOf("</script>"))
        assertTrue(h.endsWith("</script>"))
    }

    @Test
    fun jsValueKeepsJsonMeaning() {
        val e = kotlinx.serialization.json.JsonPrimitive("a<b>&c")
        assertTrue(WebLinks.jsValue(e) == "\"a\\u003cb\\u003e\\u0026c\"")
    }

    /** a page that failed to load (iOS gives no title then) still has a title bar text */
    @Test fun fallbackTitleIsNeverEmpty() {
        assertEquals("Менторлар", WebLinks.fallbackTitle("/mentors").kk)
        assertEquals("Менторы", WebLinks.fallbackTitle("/mentors?x=1").ru)
        assertEquals("Страница сайта", WebLinks.fallbackTitle("/no/such/page").ru)
        for (p in listOf("/", "/mentors", "/x/y/z", "/market/12")) kotlin.test.assertTrue(WebLinks.fallbackTitle(p).kk.isNotBlank(), p)
    }
}

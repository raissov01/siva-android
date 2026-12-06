package kz.siva.app.logic

import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.ui.Routes
import kz.siva.app.ui.screens.profilePatch
import kz.siva.app.ui.screens.ProfileForm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UniversitiesTest {
    @Test
    fun theSiteListWithSeifullinFirst() {
        assertEquals(142, Universities.ALL.size)
        assertEquals(Universities.SEIFULLIN, Universities.ALL.first().name)
        assertEquals(Universities.ALL.size, Universities.ALL.map { it.name }.toSet().size)
        assertTrue(Universities.isUniversity(" Назарбаев Университет "))
        assertTrue(Universities.isUniversity("Университет \"Алматы\""))
        assertFalse(Universities.isUniversity("Hogwarts"))
    }

    @Test
    fun searchByNameOrCity() {
        assertEquals(Universities.ALL, Universities.search("  "))
        assertTrue(Universities.search("сейфуллин").any { it.name == Universities.SEIFULLIN })
        assertTrue(Universities.search("Семей").all { "Семей" in it.city || "Семей" in it.name })
        assertTrue(Universities.search("университет алматы").any { it.name == "Университет \"Алматы\"" })
        assertTrue(Universities.search("ГУМИЛЁВА").any { "Гумилёва" in it.name })
        assertTrue(Universities.search("zzzz").isEmpty())
    }

    @Test
    fun profileSaveSendsOnlyWhatTheEditChanged() {
        val was = ProfileForm(" Айгерім ", "it", 2, "astana")
        // the campus lock: only the university picked, the rest untouched -> faculty, city, name, course not sent
        assertEquals(mapOf<String, Any?>("university" to Universities.SEIFULLIN), profilePatch(was, was, Universities.SEIFULLIN))
        // a blank form saved with nothing changed sends nothing (the account keeps what the site set)
        assertTrue(profilePatch(ProfileForm(), ProfileForm(), null).isEmpty())
        // changed fields go, in the site's values
        val p = profilePatch(ProfileForm(), was, null)
        assertEquals("Айгерім", p["name"])
        assertEquals(2, p["course"])
        assertEquals("Ақпараттық жүйелер", p["faculty"])
        assertEquals("Астана", p["city"])
        assertFalse("university" in p)
        // a field the student cleared goes as null (the handler clears it); the others stay out
        val cleared = profilePatch(was, was.copy(city = ""), null)
        assertEquals(mapOf<String, Any?>("city" to null), cleared)
        // the university: not changed (null or blank) is not sent
        assertFalse("university" in profilePatch(was, was, null))
        assertFalse("university" in profilePatch(was, was, "  "))
    }

    @Test
    fun campusLocksLeadToTheProfileUniversityField() {
        assertEquals(Routes.profileField("university"), CampusRoutes.PROFILE_UNIVERSITY)
    }
}

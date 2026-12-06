package kz.siva.app.logic

import kz.siva.app.feature.campus.CampusRoutes
import kz.siva.app.ui.Routes
import kz.siva.app.ui.screens.profilePatch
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
    fun profileSaveSendsTheUniversityLikeTheSiteSync() {
        val p = profilePatch(" Айгерім ", "it", 2, "astana", Universities.SEIFULLIN)
        assertEquals("Айгерім", p["name"])
        assertEquals(2, p["course"])
        assertEquals("Ақпараттық жүйелер", p["faculty"])
        assertEquals("Астана", p["city"])
        assertEquals(Universities.SEIFULLIN, p["university"])
        // not changed: not sent, so the account keeps it
        assertFalse("university" in profilePatch("", "", 0, "", null))
        assertFalse("university" in profilePatch("", "", 0, "", "  "))
        assertEquals(null, profilePatch("", "", 0, "", null)["course"])
    }

    @Test
    fun campusLocksLeadToTheProfileUniversityField() {
        assertEquals(Routes.profileField("university"), CampusRoutes.PROFILE_UNIVERSITY)
    }
}

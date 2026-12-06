package kz.siva.app.feature.timetable

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text
import kz.siva.app.ui.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** plain JVM: the ViewModels against a scripted server and a fake account */
@OptIn(ExperimentalCoroutinesApi::class)
class TimetableViewModelTest {
    private val base = "http://127.0.0.1:8080"
    private val script = Script()
    private lateinit var api: TimetableApi
    private lateinit var repo: TimetableRepository

    @Before fun up() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        api = TimetableApi(Api(FakeTokens("tok"), FakeEnv(base), script.engine))
        repo = TimetableRepository(api, FakeUser(), MapSettings(), { 42L })
    }

    @After fun down() { Dispatchers.resetMain() }

    private fun official(): OfficialTimetableViewModel {
        script.answer(body = TtFixtures.MINE)
        val vm = OfficialTimetableViewModel(repo, api)
        await { vm.mine.value.loaded }
        return vm
    }

    @Test fun loadsTheOfficialGroupOnOpen() {
        val vm = official()
        assertEquals("06-057-26-01", vm.mine.value.mine?.official?.code)
        assertFalse(vm.ui.value.picking)
    }

    @Test fun pickingAGroupFollowsItAndReloads() {
        val vm = official()
        script.answer(body = TtFixtures.CATALOG)
        vm.openPicker()
        assertTrue(vm.ui.value.picking)
        await { vm.ui.value.catalog is CatalogState.Ready }
        val g = (vm.ui.value.catalog as CatalogState.Ready).groups.first { it.groupId == 903L }
        script.answer(body = """{"ok":true}""")
        script.answer(body = TtFixtures.MINE)
        vm.pick(g)
        await { vm.ui.value.done == "followed" }
        val put = script.requests.first { it.method.value == "PUT" }
        assertEquals("""{"mode":"group","group_id":903}""", put.text())
        assertFalse(vm.ui.value.picking)
        assertNull(vm.ui.value.error)
    }

    @Test fun aFailedFollowKeepsTheServersMessage() {
        val vm = official()
        script.answer(404, """{"error":{"code":"no_group","message":"Мұндай топтың ресми кестесі жоқ."}}""")
        vm.pick(CatalogGroup(groupId = 5, code = "x"))
        await { vm.ui.value.error != null }
        assertEquals("Мұндай топтың ресми кестесі жоқ.", vm.ui.value.error)
        assertFalse(vm.ui.value.busy)
        assertNull(vm.ui.value.done)
    }

    @Test fun notifyKeepsTheAutoFollowAndRollsBackOnFailure() {
        val vm = official() // official.auto = true in the fixture
        script.answer(body = """{"ok":true}""")
        script.answer(body = TtFixtures.MINE)
        vm.setNotify(true)
        await { vm.ui.value.done == "notify_on" }
        assertEquals("""{"mode":"auto","notify":true}""", script.requests.first { it.method.value == "PUT" }.text())
        assertNull(vm.ui.value.notifyOverride)

        script.answer(500, """{"error":{"code":"internal","message":"x"}}""")
        vm.consumeDone()
        vm.setNotify(true)
        await { vm.ui.value.error != null }
        assertNull(vm.ui.value.notifyOverride)     // the switch goes back
    }

    @Test fun subgroupChoiceIsSentForTheWholeGroupOrOneSubject() {
        val vm = official()
        script.answer(body = """{"ok":true}""")
        script.answer(body = TtFixtures.MINE)
        vm.setSubgroup("", "A")
        await { vm.ui.value.done == "subgroup" }
        script.answer(body = """{"ok":true}""")
        script.answer(body = TtFixtures.MINE)
        vm.consumeDone()
        vm.setSubgroup("python тілінде программалау", "")
        await { vm.ui.value.done == "subgroup" }
        val puts = script.requests.filter { it.method.value == "PUT" }.map { it.text() }
        assertEquals("""{"group_id":900,"subject":"","subgroup":"A"}""", puts[0])
        assertEquals("""{"group_id":900,"subject":"python тілінде программалау","subgroup":""}""", puts[1])
    }

    @Test fun hidingTheOfficialTimetableIsOneWrite() {
        val vm = official()
        script.answer(body = """{"ok":true}""")
        script.answer(body = """{"groups":[],"entries":[],"overrides":[],"broadcasts":[],"today":"2026-12-06"}""")
        vm.hide()
        await { vm.ui.value.done == "hidden" }
        assertNull(vm.mine.value.mine?.official)
    }

    @Test fun joiningByCodeOpensTheGroup() {
        script.answer(body = TtFixtures.MINE)
        val vm = MyGroupViewModel(repo, api)
        await { vm.mine.value.loaded }
        script.answer(body = """{"group":{"id":41,"name":"ВТ-21-1","role":"member"}}""")
        script.answer(body = TtFixtures.MINE)
        vm.join("ABCD-EFGH")
        await { vm.ui.value.done == "joined" }
        assertEquals(41L, vm.ui.value.joinedId)
        vm.consumeDone()
        assertNull(vm.ui.value.joinedId)
    }

    @Test fun aBadCodeShowsTheServersText() {
        script.answer(body = TtFixtures.MINE)
        val vm = MyGroupViewModel(repo, api)
        await { vm.mine.value.loaded }
        script.answer(404, """{"error":{"code":"not_found","message":"Топ табылмады"}}""")
        vm.join("nope")
        await { vm.ui.value.error != null }
        assertEquals("Топ табылмады", vm.ui.value.error)
        val before = script.requests.size
        vm.join("   ")
        assertEquals(before, script.requests.size)   // an empty code is not sent
    }

    @Test fun votingSendsTheOptionAndReloads() {
        script.answer(body = TtFixtures.MINE)
        val vm = MyGroupViewModel(repo, api)
        await { vm.mine.value.loaded }
        script.answer(body = """{"ok":true}""")
        script.answer(body = TtFixtures.MINE)
        vm.vote(41, 5, 1)
        await { vm.ui.value.done == "voted" }
        val post = script.requests.last { it.method.value == "POST" }
        assertEquals("$base/api/groups/41/broadcasts/5/vote", post.url.toString())
        assertEquals("""{"option":1}""", post.text())
        assertNotNull(vm.mine.value.mine)
        assertTrue(vm.mine.value.mine!!.ownGroups.isNotEmpty())
    }
}

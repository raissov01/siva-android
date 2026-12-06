package kz.siva.app.feature.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kz.siva.app.net.ApiException

/** the picker's list of official groups */
sealed interface CatalogState {
    data object Idle : CatalogState
    data object Loading : CatalogState
    data class Ready(val groups: List<CatalogGroup>) : CatalogState
    data class Failed(val message: String, val offline: Boolean) : CatalogState
}

/** what a write left behind: a short result code for the screen to word (kk/ru/en), or the server's own message */
data class Outcome(val code: String, val message: String = "")

data class OfficialUi(
    /** the picker is open (also shown when no group is followed yet) */
    val picking: Boolean = false,
    val busy: Boolean = false,
    /** the server's message of the last failed write */
    val error: String? = null,
    /** the last successful write, once: "followed", "hidden", "notify_on", "notify_off", "subgroup", "subgroup_none" */
    val done: String? = null,
    /** the switch moves at once; null = follow the server's value again */
    val notifyOverride: Boolean? = null,
    val catalog: CatalogState = CatalogState.Idle,
)

/** «Ресми сабақ кестесі»: the followed official group's week, the follow switch, change alerts, subgroup choice, picker */
class OfficialTimetableViewModel(
    private val repo: TimetableRepository,
    private val api: TimetableApi,
) : ViewModel() {
    val mine: StateFlow<MineState> = repo.state
    private val _ui = MutableStateFlow(OfficialUi())
    val ui: StateFlow<OfficialUi> = _ui.asStateFlow()

    init { reload() }

    fun reload() { viewModelScope.launch { repo.refresh() } }

    fun openPicker() { _ui.update { it.copy(picking = true, error = null) }; loadCatalog() }
    fun closePicker() { _ui.update { it.copy(picking = false, error = null) } }
    fun consumeDone() { _ui.update { it.copy(done = null) } }

    fun loadCatalog(force: Boolean = false) {
        val cur = _ui.value.catalog
        if (cur is CatalogState.Loading || (cur is CatalogState.Ready && !force)) return
        _ui.update { it.copy(catalog = CatalogState.Loading) }
        viewModelScope.launch {
            val next = try {
                CatalogState.Ready(api.catalog().groups)
            } catch (e: ApiException) {
                CatalogState.Failed(e.message, e.offline)
            }
            _ui.update { it.copy(catalog = next) }
        }
    }

    /** run a write: one at a time, the groups reloaded after it, the server's message kept when it fails */
    private fun write(done: String, onFail: () -> Unit = {}, call: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                call()
                repo.refresh()
                _ui.update { it.copy(busy = false, done = done, picking = false, notifyOverride = null) }
            } catch (e: ApiException) {
                onFail()
                _ui.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun pick(group: CatalogGroup) = write("followed") { api.follow(FollowMode.Group, group.groupId) }

    fun hide() = write("hidden") { api.follow(FollowMode.Hidden) }

    /** «Кесте өзгерсе, хабарла»: keeps the followed group (or «my Platonus group») and flips only the alert switch */
    fun setNotify(on: Boolean) {
        val o = repo.state.value.mine?.official ?: return
        _ui.update { it.copy(notifyOverride = on) }
        write(if (on) "notify_on" else "notify_off", onFail = { _ui.update { s -> s.copy(notifyOverride = null) } }) {
            if (o.auto) api.follow(FollowMode.Auto, notify = on) else api.follow(FollowMode.Group, o.groupId, on)
        }
    }

    /** «Сіз қай кіші топтасыз?»: [subject] "" = every subject, else a subject key; [subgroup] "" = «білмеймін» */
    fun setSubgroup(subject: String, subgroup: String) {
        val o = repo.state.value.mine?.official ?: return
        write(if (subgroup.isEmpty() && subject.isEmpty()) "subgroup_none" else "subgroup") { api.setSubgroup(o.groupId, subject, subgroup) }
    }
}

data class GroupUi(
    val busy: Boolean = false,
    val error: String? = null,
    /** "joined" once after a successful join */
    val done: String? = null,
    /** the group just joined, to open it */
    val joinedId: Long? = null,
)

/** «Менің тобым»: my groups, a group's timetable and the starosta's announcements (read), join by code, poll votes */
class MyGroupViewModel(
    private val repo: TimetableRepository,
    private val api: TimetableApi,
) : ViewModel() {
    val mine: StateFlow<MineState> = repo.state
    private val _ui = MutableStateFlow(GroupUi())
    val ui: StateFlow<GroupUi> = _ui.asStateFlow()

    init { reload() }

    fun reload() { viewModelScope.launch { repo.refresh() } }
    fun consumeDone() { _ui.update { it.copy(done = null, joinedId = null) } }
    fun clearError() { _ui.update { it.copy(error = null) } }

    fun join(code: String) {
        if (_ui.value.busy || code.isBlank()) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val g = api.join(code)
                repo.refresh()
                _ui.update { it.copy(busy = false, done = "joined", joinedId = g.id) }
            } catch (e: ApiException) {
                _ui.update { it.copy(busy = false, error = e.message) }
            }
        }
    }

    fun vote(groupId: Long, broadcastId: Long, option: Int) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                api.vote(groupId, broadcastId, option)
                repo.refresh()
                _ui.update { it.copy(busy = false, done = "voted") }
            } catch (e: ApiException) {
                _ui.update { it.copy(busy = false, error = e.message) }
            }
        }
    }
}

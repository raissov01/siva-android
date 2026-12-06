package kz.siva.app.feature.timetable

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* JSON shapes of GET /api/groups/mine, GET /api/katu-timetable/catalog and the writes next to them
   (backend/internal/groups, backend/internal/katutt; docs/groups.md, docs/KATU_TIMETABLE.md). The Go code wins. */

@Serializable
data class StudyGroup(
    val id: Long = 0,
    val university: String = "",
    val name: String = "",
    @SerialName("join_code") val joinCode: String = "",
    @SerialName("semester_start") val semesterStart: String? = null,
    /** member | starosta | official (the followed official KATU timetable: read-only, not a membership) */
    val role: String = "member",
    val members: Int = 0,
) {
    val isOfficial get() = role == ROLE_OFFICIAL
    val isStarosta get() = role == "starosta"

    companion object { const val ROLE_OFFICIAL = "official" }
}

@Serializable
data class GroupEntry(
    val id: Long = 0,
    @SerialName("group_id") val groupId: Long = 0,
    /** 0 = Monday … 6 = Sunday */
    val wd: Int = 0,
    val t: String = "",
    val end: String = "",
    val subject: String = "",
    val room: String = "",
    val teacher: String = "",
    /** lecture | practice | lab */
    val kind: String = "lecture",
    /** every | num | den */
    val parity: String = "every",
    /** an official class of one subgroup that still shows because the student has not chosen: «A» / «B» … */
    val subgroup: String = "",
)

@Serializable
data class GroupOverride(
    @SerialName("entry_id") val entryId: Long = 0,
    @SerialName("group_id") val groupId: Long = 0,
    val date: String = "",
    val cancelled: Boolean = false,
    val room: String? = null,
    val t: String? = null,
    val end: String? = null,
    val note: String? = null,
)

@Serializable
data class PollOption(val idx: Int = 0, val label: String = "", val votes: Int? = null)

@Serializable
data class Poll(
    val question: String = "",
    val options: List<PollOption> = emptyList(),
    @SerialName("closes_at") val closesAt: String = "",
    val closed: Boolean = false,
    @SerialName("my_vote") val myVote: Int? = null,
    /** null until the viewer may see the results (voted, starosta, closed) */
    val total: Int? = null,
)

@Serializable
data class Broadcast(
    val id: Long = 0,
    @SerialName("group_id") val groupId: Long = 0,
    val body: String = "",
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("link_url") val linkUrl: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    val poll: Poll? = null,
)

@Serializable
data class SubgroupSubject(val key: String = "", val name: String = "", val subs: List<String> = emptyList())

@Serializable
data class SubgroupChoice(val all: String = "", val subjects: Map<String, String> = emptyMap())

/** the group has subgroup classes (А / Б …): the chooser's data and the student's pick (backend/internal/groups/subgroup.go) */
@Serializable
data class SubgroupInfo(
    val options: List<String> = emptyList(),
    val subjects: List<SubgroupSubject> = emptyList(),
    val choice: SubgroupChoice = SubgroupChoice(),
)

/** the followed official KATU group (backend/internal/groups/official.go) */
@Serializable
data class Official(
    @SerialName("group_id") val groupId: Long = 0,
    val code: String = "",
    @SerialName("base_code") val baseCode: String = "",
    val institute: String = "",
    val course: Int? = null,
    val programme: String = "",
    val lang: String = "",
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_to") val validTo: String? = null,
    /** the classes last changed, YYYY-MM-DD (Almaty) */
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("checked_at") val checkedAt: String = "",
    @SerialName("source_url") val sourceUrl: String = "",
    val stale: Boolean = false,
    val active: Boolean = true,
    /** from the Platonus group, not picked */
    val auto: Boolean = false,
    val notify: Boolean = false,
    val subgroup: SubgroupInfo? = null,
)

/** GET /api/groups/mine */
@Serializable
data class Mine(
    val groups: List<StudyGroup> = emptyList(),
    val entries: List<GroupEntry> = emptyList(),
    val overrides: List<GroupOverride> = emptyList(),
    val broadcasts: List<Broadcast> = emptyList(),
    val today: String = "",
    val official: Official? = null,
    /** the Platonus code that names several official groups (subgroups / languages): the picker offers them first */
    @SerialName("official_match") val officialMatch: String = "",
) {
    /** the student's own groups (starosta's / joined by code), without the official timetable */
    val ownGroups get() = groups.filter { !it.isOfficial }
    fun entriesOf(groupId: Long) = entries.filter { it.groupId == groupId }
    fun overridesOf(groupId: Long) = overrides.filter { it.groupId == groupId }
    fun broadcastsOf(groupId: Long) = broadcasts.filter { it.groupId == groupId }
}

/** one official group of the picker */
@Serializable
data class CatalogGroup(
    @SerialName("group_id") val groupId: Long = 0,
    val code: String = "",
    val institute: String = "",
    val course: Int? = null,
    val programme: String = "",
    val lang: String = "",
    val stale: Boolean = false,
)

@Serializable
data class Catalog(
    val groups: List<CatalogGroup> = emptyList(),
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** what the app keeps on the device (settings key `tt.mine.v1`): the answer, whose it is and when it was fetched */
@Serializable
data class MineSnapshot(val v: Int = 1, val uid: Long = 0, val savedAt: Long = 0, val mine: Mine = Mine())

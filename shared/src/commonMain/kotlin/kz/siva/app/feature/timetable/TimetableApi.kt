package kz.siva.app.feature.timetable

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson

/** the follow switch of the official timetable: PUT /api/katu-timetable/follow `mode` */
enum class FollowMode(val wire: String) { Auto("auto"), Group("group"), Hidden("hidden") }

/** The endpoints of the group / official timetable screens. All of them need a signed-in student (a 401 clears the
    session in [Api]); the writes go through [Api]'s Origin header like every other write. */
class TimetableApi(private val api: Api) {
    /** GET /api/groups/mine: the student's groups, the official group (role `official`) and all their classes */
    suspend fun mine(): Mine = decode(Mine.serializer(), api.get("/api/groups/mine"))

    /** GET /api/katu-timetable/catalog: every official group (about 800 rows) for the picker */
    suspend fun catalog(): Catalog = decode(Catalog.serializer(), api.get("/api/katu-timetable/catalog"))

    /** PUT /api/katu-timetable/follow; [notify] null keeps the stored value */
    suspend fun follow(mode: FollowMode, groupId: Long? = null, notify: Boolean? = null) {
        api.put("/api/katu-timetable/follow", buildJsonObject {
            put("mode", mode.wire)
            if (groupId != null) put("group_id", groupId)
            if (notify != null) put("notify", notify)
        })
    }

    /** PUT /api/katu-timetable/subgroup: [subject] "" = every subject, else a subject key; [subgroup] "" = «білмеймін» */
    suspend fun setSubgroup(groupId: Long, subject: String, subgroup: String) {
        api.put("/api/katu-timetable/subgroup", buildJsonObject {
            put("group_id", groupId)
            put("subject", subject)
            put("subgroup", subgroup)
        })
    }

    /** POST /api/groups/join {code}: join a group by the starosta's code */
    suspend fun join(code: String): StudyGroup {
        val body = api.post("/api/groups/join", buildJsonObject { put("code", code.trim()) })
        return runCatching { ApiJson.decodeFromString(JoinResp.serializer(), body).group }.getOrElse { throw bad(it) }
    }

    /** POST /api/groups/{id}/broadcasts/{bid}/vote {option}: one final vote */
    suspend fun vote(groupId: Long, broadcastId: Long, option: Int) {
        api.post("/api/groups/$groupId/broadcasts/$broadcastId/vote", buildJsonObject { put("option", JsonPrimitive(option)) })
    }

    @kotlinx.serialization.Serializable
    private data class JoinResp(val group: StudyGroup = StudyGroup())

    private fun <T> decode(s: kotlinx.serialization.KSerializer<T>, body: String): T =
        runCatching { ApiJson.decodeFromString(s, body) }.getOrElse { throw bad(it) }

    private fun bad(e: Throwable) = ApiException(200, "bad_shape", e.message ?: "bad response")
}

package kz.siva.app.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.core.Prefs
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.LText
import kz.siva.app.platform.urlEncode

/**
 * «Мерзімді еске сал» (lib/oppremind.ts): the one switch that makes an opportunity's deadline matter. It is off until
 * the student turns it on, on this device ([Prefs.reminded]); for a signed-in student the server keeps a copy
 * (PUT / DELETE /api/me/opp-reminders/{id}) that its daily job reads, so the device and the server agree. A failed
 * call is not an error for the student: the switch stays as chosen on the device. Nothing here runs by itself.
 */
class OppReminders(private val api: Api, private val prefs: Prefs) {
    val ids get() = prefs.reminded

    /** can the switch do anything: the opportunity has a real deadline that has not passed */
    fun remindable(deadline: String?, today: String): Boolean {
        val d = (deadline ?: "").take(10)
        return Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(d) && d >= today
    }

    /** turns the switch [on] or off; [deadline] and [title] are what the server stores; [signedIn]: tell the server too */
    suspend fun set(id: String, on: Boolean, title: LText, deadline: String?, signedIn: Boolean) {
        prefs.setReminded(id, on)
        if (!signedIn) return
        try {
            if (on) api.put("/api/me/opp-reminders/" + urlEncode(id), buildJsonObject {
                put("title", buildJsonObject { put("kk", title.kk); put("ru", title.ru.ifBlank { title.kk }) })
                put("deadline", (deadline ?: "").take(10))
            }) else api.delete("/api/me/opp-reminders/" + urlEncode(id))
        } catch (_: ApiException) {
            // offline, refused (past deadline, too many) or signed out: the device keeps the choice
        }
    }
}

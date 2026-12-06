package kz.siva.app.feature.campus

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.MeResp
import kz.siva.app.net.Script
import kz.siva.app.net.User

class FakeSession(me: MeResp?, signedIn: Boolean = me?.user != null) : CampusSession {
    override val me: StateFlow<MeResp?> = MutableStateFlow(me)
    override val signedIn: StateFlow<Boolean> = MutableStateFlow(signedIn)
}

val signedOut = FakeSession(MeResp(user = null))
fun signedIn(faculty: String? = "IT", id: Long = 7, adult: Boolean? = true) = FakeSession(MeResp(user = User(id = id, faculty = faculty, isAdult = adult)))
val needsConsent = FakeSession(MeResp(user = User(id = 7), needsConsent = true))

/** a real Api over a scripted server (the cookie/Origin interceptors of the app apply) */
class Server(token: String? = "t") {
    val script = Script()
    val api = Api(FakeTokens(token), FakeEnv("http://127.0.0.1:8080", "kk"), script.engine)
    val last get() = script.requests.last()
    fun path(i: Int = script.requests.lastIndex) = script.requests[i].url.let { it.encodedPath + (it.encodedQuery.takeIf { q -> q.isNotEmpty() }?.let { q -> "?$q" } ?: "") }
}

fun errorJson(code: String, msg: String) = """{"error":{"code":"$code","message":"$msg"}}"""

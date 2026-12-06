package kz.siva.app.net

import kotlinx.coroutines.flow.MutableStateFlow

class FakeTokens(initial: String? = null) : TokenStore {
    private var t: String? = initial
    override val signedIn = MutableStateFlow(initial != null)
    override val token = MutableStateFlow(initial)
    override fun get() = t
    override fun set(token: String?) { t = token; signedIn.value = token != null; this.token.value = token }
}

class FakeEnv(override val baseUrl: String, override val serverLang: String = "kk") : ApiEnv

fun testPrefs(): kz.siva.app.core.Prefs = kz.siva.app.core.Prefs(com.russhwolf.settings.MapSettings(),
    kz.siva.app.platform.AppEnv(true, "http://127.0.0.1:8080", "https://studenthub.studywithraissov.com", "test", "test"))

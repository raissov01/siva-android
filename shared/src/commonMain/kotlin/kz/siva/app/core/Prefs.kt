package kz.siva.app.core

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kz.siva.app.platform.AppEnv

/** Device settings (the web's AppState lang/theme/onboarded/profile.spec/course). */
data class AppSettings(
    val lang: Lang = Lang.KK,
    val theme: String = "system",
    val onboarded: Boolean = false,
    val spec: String = "",
    val course: Int = 0,
    val name: String = "",
    /** StaticData.CITIES id; "" = not chosen */
    val city: String = "",
    val apiOverride: String = "",
)

/** Synchronous key-value store (Android SharedPreferences / iOS NSUserDefaults via multiplatform-settings) behind a
    StateFlow, so the HTTP layer can read the language and base URL without suspending. */
class Prefs(private val p: Settings, private val env: AppEnv) {
    private val _s = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _s.asStateFlow()
    val value: AppSettings get() = _s.value

    private fun read() = AppSettings(
        lang = Lang.of(p.getStringOrNull("lang")),
        theme = p.getString("theme", "system"),
        onboarded = p.getBoolean("onboarded", false),
        spec = p.getString("spec", ""),
        course = p.getInt("course", 0),
        name = p.getString("name", ""),
        city = p.getString("city", ""),
        apiOverride = p.getString("api", ""),
    )

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_s.value)
        p.putString("lang", n.lang.code); p.putString("theme", n.theme); p.putBoolean("onboarded", n.onboarded)
        p.putString("spec", n.spec); p.putInt("course", n.course); p.putString("name", n.name); p.putString("city", n.city); p.putString("api", n.apiOverride)
        _s.value = n
    }

    private fun readReminded(): Set<String> = p.getString("remind", "").split('\n').filter { it.isNotBlank() }.toSet()
    private val _reminded = MutableStateFlow(readReminded())

    /** «Мерзімді еске сал»: the opportunities whose deadline the student asked to be reminded of (AppState.remind).
        Only what the student switched on is here: nothing is ever added by itself. */
    val reminded: StateFlow<Set<String>> = _reminded.asStateFlow()

    fun setReminded(id: String, on: Boolean) {
        val n = if (on) _reminded.value + id else _reminded.value - id
        p.putString("remind", n.joinToString("\n"))
        _reminded.value = n
    }

    val debug: Boolean get() = env.debug

    /** API origin: the debug override (Settings → Developer), else the build's default (debug → local, release → prod) */
    val baseUrl: String get() = (value.apiOverride.takeIf { env.debug && it.isNotBlank() } ?: env.defaultApi).trimEnd('/')

    fun clearAll() { for (k in listOf("lang", "theme", "onboarded", "spec", "course", "name", "city", "api", "remind")) p.remove(k); _s.value = read(); _reminded.value = readReminded() }
}

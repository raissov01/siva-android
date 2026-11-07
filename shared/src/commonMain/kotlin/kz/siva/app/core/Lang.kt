package kz.siva.app.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import kz.siva.app.net.LText

/** UI language. Like the web: Kazakh by default; content from the API has kk/ru only, so English shows Russian. */
enum class Lang(val code: String) {
    KK("kk"), RU("ru"), EN("en");

    fun t(kk: String, ru: String, en: String): String = when (this) { KK -> kk; RU -> ru; EN -> en }

    /** API text: kk, else ru (en reads ru, and falls back to kk when ru is empty) */
    fun l(x: LText?): String {
        if (x == null) return ""
        return when (this) {
            KK -> x.kk.ifBlank { x.ru }
            RU -> x.ru.ifBlank { x.kk }
            EN -> x.en?.takeIf { it.isNotBlank() } ?: x.ru.ifBlank { x.kk }
        }
    }

    /** the server reads errors in kk or ru (Accept-Language) */
    val serverLang: String get() = if (this == KK) "kk" else "ru"

    companion object {
        fun of(code: String?): Lang = entries.firstOrNull { it.code == code } ?: KK
    }
}

val LocalLang = staticCompositionLocalOf { Lang.KK }

/** inline three-language text, the native twin of the web's tt(kk, ru) + English dictionary */
@Composable
@ReadOnlyComposable
fun tr(kk: String, ru: String, en: String): String = LocalLang.current.t(kk, ru, en)

@Composable
@ReadOnlyComposable
fun lt(x: LText?): String = LocalLang.current.l(x)

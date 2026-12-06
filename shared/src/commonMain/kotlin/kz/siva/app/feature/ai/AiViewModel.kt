package kz.siva.app.feature.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kz.siva.app.core.Lang
import kz.siva.app.core.Prefs
import kz.siva.app.net.ApiException

data class AiUi(
    val messages: List<ChatMsg> = emptyList(),
    val draft: String = "",
    val busy: Boolean = false,
    val error: AiError? = null,
) {
    /** the last turn is the student's and nothing answered it: the reply was lost or failed */
    val canRetry get() = !busy && messages.lastOrNull()?.isUser == true
}

/**
 * The «ЖИ көмекші» chat. The conversation is kept here (the ViewModel outlives tab switches) and in [ChatStore]
 * (survives restarts). One request at a time, like the web's chatBusy.
 */
class AiViewModel(
    private val api: ChatApi,
    private val store: ChatStore,
    private val prefs: Prefs,
    /** guests may chat (smaller cap), so this only changes what the screen offers */
    val signedIn: StateFlow<Boolean>,
) : ViewModel() {
    private val _ui = MutableStateFlow(AiUi(messages = store.load()))
    val ui = _ui.asStateFlow()

    val studentName: String get() = prefs.value.name.trim()

    fun setDraft(text: String) { _ui.value = _ui.value.copy(draft = text.take(ChatLimits.MAX_LEN)) }

    /** sends [text] (default: the draft); quick-question chips pass their own text */
    fun send(text: String = _ui.value.draft) {
        val t = text.trim()
        val cur = _ui.value
        if (t.isEmpty() || cur.busy) return
        val msgs = cur.messages + ChatMsg(ChatMsg.ROLE_USER, t.take(ChatLimits.MAX_LEN))
        _ui.value = cur.copy(messages = msgs, draft = "", error = null, busy = true)
        store.save(msgs)
        request(msgs)
    }

    /** asks again for the last student turn after a failure */
    fun retry() {
        val cur = _ui.value
        if (!cur.canRetry) return
        _ui.value = cur.copy(error = null, busy = true)
        request(cur.messages)
    }

    fun clear() {
        if (_ui.value.busy) return
        _ui.value = _ui.value.copy(messages = emptyList(), error = null)
        store.save(emptyList())
    }

    private fun request(msgs: List<ChatMsg>) {
        val lang = prefs.value.lang
        val s = prefs.value
        viewModelScope.launch {
            try {
                val reply = api.send(lang.serverLang, requestHistory(msgs), ChatProfile(s.spec, s.course))
                val next = _ui.value.messages + ChatMsg(ChatMsg.ROLE_ASSISTANT, reply.text)
                _ui.value = _ui.value.copy(messages = next, busy = false, error = null)
                store.save(next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                _ui.value = _ui.value.copy(busy = false, error = e.toAiError(lang))
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, error = AiError(offlineText(lang), "offline", 0))
            }
        }
    }
}

private fun offlineText(l: Lang) = l.t("Байланыс жоқ. Интернетті тексеріңіз.", "Нет соединения. Проверьте интернет.", "No connection. Check your internet.")

/** the server's own text when it sent one; otherwise the site's fallbacks (chat.go answers carry code + message) */
internal fun ApiException.toAiError(l: Lang): AiError {
    val noBody = code.startsWith("http_")
    val text = when {
        offline -> offlineText(l)
        noBody && status == 503 -> l.t("ЖИ чат уақытша қолжетімсіз.", "AI-чат временно недоступен.", "The AI chat is temporarily unavailable.")
        noBody -> l.t("Қате: ", "Ошибка: ", "Error: ") + "HTTP " + status
        else -> message
    }
    return AiError(text, code, status)
}

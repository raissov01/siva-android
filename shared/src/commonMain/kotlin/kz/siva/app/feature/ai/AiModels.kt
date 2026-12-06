package kz.siva.app.feature.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kz.siva.app.net.ApiJson

/** One chat turn. Same shape the server takes ({role, content}); role is "user" or "assistant". */
@Serializable data class ChatMsg(val role: String, val content: String) {
    val isUser get() = role == ROLE_USER

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
    }
}

/** The profile fields the app knows; the server whitelists them (spec, course) and treats the rest as unknown. */
data class ChatProfile(val spec: String = "", val course: Int = 0)

/** What the server answered: `{text}`; an optional account action (a Platonus certificate draft) is not rendered natively. */
data class ChatReply(val text: String, val hasAction: Boolean = false)

/** Limits the web client and the server agree on (chat.go: CHAT_MAX_HISTORY 16, CHAT_MAX_MSG_LEN 2000). */
object ChatLimits {
    const val HISTORY = 16
    const val MAX_LEN = 2000
    /** device-side cap on what is kept between launches */
    const val STORED = 60
}

/** The last [ChatLimits.HISTORY] turns, never starting with an assistant turn (the server drops those anyway). */
fun requestHistory(all: List<ChatMsg>): List<ChatMsg> =
    all.takeLast(ChatLimits.HISTORY).dropWhile { !it.isUser }

/** error codes of POST /api/chat that are about how much the student has asked, shown verbatim */
val QUOTA_CODES = setOf("minute", "day", "global")

/** A failed request: [message] is the server's own text (or the site's fallback), [status] 0 = no network. */
data class AiError(val message: String, val code: String, val status: Int) {
    val quota get() = code in QUOTA_CODES
    /** "day" and "global" will not pass until later, "long"/"bad"/"origin" will not change on retry; the rest may */
    val retryable get() = code !in setOf("day", "global", "long", "bad", "origin")
}

private val msgListSerializer = ListSerializer(ChatMsg.serializer())

internal fun encodeMsgs(list: List<ChatMsg>): String = ApiJson.encodeToString(msgListSerializer, list)

internal fun decodeMsgs(raw: String?): List<ChatMsg> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { ApiJson.decodeFromString(msgListSerializer, raw) }.getOrDefault(emptyList())
        .filter { (it.role == ChatMsg.ROLE_USER || it.role == ChatMsg.ROLE_ASSISTANT) && it.content.isNotBlank() }
}

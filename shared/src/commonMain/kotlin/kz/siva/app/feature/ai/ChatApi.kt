package kz.siva.app.feature.ai

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kz.siva.app.net.Api
import kz.siva.app.net.ApiJson

/**
 * POST /api/chat (backend/internal/chat/chat.go): body `{lang: "kk"|"ru", messages: [{role, content}], profile}`,
 * answer `{text, action?}` as one JSON document: the endpoint does not stream. Anonymous callers are allowed (smaller
 * daily cap and history, per IP). Errors are `{error:{code,message}}` with 400 bad, 403 origin, 413 long,
 * 429 minute/day/global, 502 upstream, 503 off. [Api] throws those as ApiException carrying the server's text, and
 * sends the session cookie and the Origin header the endpoint's origin check needs.
 */
interface ChatApi {
    suspend fun send(lang: String, messages: List<ChatMsg>, profile: ChatProfile): ChatReply
}

class HttpChatApi(private val api: Api) : ChatApi {
    override suspend fun send(lang: String, messages: List<ChatMsg>, profile: ChatProfile): ChatReply =
        parseChatReply(api.post("/api/chat", chatBody(lang, messages, profile)))
}

internal fun chatBody(lang: String, messages: List<ChatMsg>, profile: ChatProfile): JsonObject = buildJsonObject {
    put("lang", if (lang == "kk") "kk" else "ru")
    put("messages", buildJsonArray {
        for (m in messages) add(buildJsonObject { put("role", m.role); put("content", m.content) })
    })
    put("profile", buildJsonObject {
        if (profile.spec.isNotBlank()) put("spec", profile.spec)
        if (profile.course > 0) put("course", profile.course)
    })
}

/** `{text}`; an empty or unreadable answer becomes "…" like the web's. */
internal fun parseChatReply(raw: String): ChatReply {
    val obj = runCatching { ApiJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return ChatReply("…")
    val text = (obj["text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    val action = obj["action"]
    return ChatReply(text.ifEmpty { "…" }, hasAction = action != null && action !is JsonNull)
}

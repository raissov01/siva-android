package kz.siva.app.feature.ai

import com.russhwolf.settings.Settings

/** Where the conversation lives between launches (the web keeps S.chat in its local state). */
interface ChatStore {
    fun load(): List<ChatMsg>
    fun save(messages: List<ChatMsg>)
}

/** The app's key-value [Settings] (SharedPreferences / NSUserDefaults), one JSON string. */
class SettingsChatStore(private val settings: Settings) : ChatStore {
    override fun load(): List<ChatMsg> = decodeMsgs(settings.getStringOrNull(KEY))
    override fun save(messages: List<ChatMsg>) {
        if (messages.isEmpty()) settings.remove(KEY)
        else settings.putString(KEY, encodeMsgs(messages.takeLast(ChatLimits.STORED)))
    }

    private companion object { const val KEY = "ai.chat.v1" }
}

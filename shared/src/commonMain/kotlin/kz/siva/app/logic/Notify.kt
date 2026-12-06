package kz.siva.app.logic

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kz.siva.app.net.LText
import kz.siva.app.net.NotifyPrefs

/** Settings → «Хабарламалар» (components/views/notify.tsx): the categories, and the PUT bodies that change one field at a time. Pure. */
object Notify {
    class Cat(val id: String, val name: LText, val sub: LText)

    /** same order and wording as the site; left out: «social» (shown on the site only while the feed is open to the student) and «grades» (needs the Platonus link, off in the app) */
    val CATS: List<Cat> = listOf(
        Cat("deadlines", LText("Мерзім еске салулары", "Напоминания о дедлайнах", "Deadline reminders"),
            LText("Тек өзіңіз «Мерзімді еске сал» басқан мүмкіндіктер: мерзімге 7, 3 және 1 күн қалғанда", "Только для возможностей, где вы нажали «Напомнить о дедлайне»: за 7, 3 и 1 день",
                "Only for opportunities where you tapped «Remind me of the deadline»: 7, 3 and 1 days before")),
        Cat("digest", LText("Апталық топтама", "Подборка недели", "Weekly digest"),
            LText("Аптасына бір рет жаңа мүмкіндіктер. Өзіңіз қосқанға дейін өшірулі", "Новые возможности раз в неделю. Выключено, пока вы сами не включите", "New opportunities once a week. Off until you turn it on")),
        Cat("events", LText("Іс-шаралар", "Мероприятия", "Events"),
            LText("Күту тізімінен орын, еске салу, пікір сұрау", "Место из листа ожидания, напоминание, отзыв", "A spot from the waiting list, reminders, a request for feedback")),
        Cat("mentors", LText("Менторлар", "Менторы", "Mentors"),
            LText("Жұп туралы хабар және кейінгі сұрақтар", "О паре с ментором и вопросы после встреч", "About your match and follow-up questions")),
        Cat("market", LText("Маркет", "Маркет", "Market"),
            LText("Хабарландыру мерзімі бітуде, маусымдық ұсыныс", "Срок объявления истекает, сезонные подсказки", "A listing is about to expire, seasonal tips")),
        Cat("community", LText("Қауымдастық және бот жауаптары", "Сообщество и ответы бота", "Community and bot replies"),
            LText("Қауымдастық жаңалықтары, боттан жауаптар", "Новости сообщества, ответы бота", "Community news, replies from the bot")),
        Cat("moderation", LText("Модерация шешімдері", "Решения модерации", "Moderation decisions"),
            LText("Өз өтінімдерің туралы шешімдер", "Решения по вашим заявкам", "Decisions on your requests")),
        Cat("jobs", LText("Жұмыс ұсыныстары", "Вакансии", "Job offers"),
            LText("Жұмыс берушілердің ұсыныстары", "Предложения от работодателей", "Offers from employers")),
        Cat("groups", LText("Топ: кесте өзгерісі", "Группа: изменения расписания", "Group: timetable changes"),
            LText("Сабақ ауысса не болмаса, старостаның хабарламалары", "Перенос или отмена пары, объявления старосты", "A moved or cancelled class, notices from the group leader")),
    )

    val DAILY_CAPS = listOf(1, 2, 3)
    private val HHMM = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    fun validTime(s: String) = HHMM.matches(s)

    fun category(id: String, on: Boolean): JsonObject = buildJsonObject { put("categories", buildJsonObject { put(id, on) }) }
    fun quietEnabled(on: Boolean): JsonObject = buildJsonObject { put("quietHours", buildJsonObject { put("enabled", on) }) }
    fun quietTime(key: String, hhmm: String): JsonObject = buildJsonObject { put("quietHours", buildJsonObject { put(key, hhmm) }) }
    fun dailyCap(n: Int): JsonObject = buildJsonObject { put("dailyCap", n) }

    /** the screen's optimistic copy, until the server's reply replaces it */
    fun withCategory(p: NotifyPrefs, id: String, on: Boolean) = p.copy(categories = p.categories + (id to on))
    fun withQuiet(p: NotifyPrefs, enabled: Boolean? = null, start: String? = null, end: String? = null) =
        p.copy(quietHours = p.quietHours.copy(enabled = enabled ?: p.quietHours.enabled, start = start ?: p.quietHours.start, end = end ?: p.quietHours.end))
}

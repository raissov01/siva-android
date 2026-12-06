package kz.siva.app.logic

import kz.siva.app.net.LText

/** Reference data the web keeps in frontend/src/lib/data/static.ts (no API serves it). */
object StaticData {
    data class Course(val id: String, val title: LText, val platform: String, val url: String, val weeks: Int, val cert: String,
                      val spec: List<String>, val skills: List<String>)

    val SPECS: List<Pair<String, LText>> = listOf(
        "econ" to LText("Экономика", "Экономика", "Economics"),
        "acc" to LText("Есеп және аудит", "Учёт и аудит", "Accounting and Audit"),
        "it" to LText("Ақпараттық жүйелер", "Информационные системы", "Information Systems"),
        "agro" to LText("Агрономия", "Агрономия", "Agronomy"),
        "vet" to LText("Ветеринария", "Ветеринария", "Veterinary Medicine"),
        "eng" to LText("Құрылыс және инженерия", "Строительство и инженерия", "Civil Engineering"),
        "energy" to LText("Энергетика", "Энергетика", "Power Engineering"),
        "other" to LText("Басқа мамандық", "Другая специальность", "Other"),
    )

    val CITIES: List<Pair<String, LText>> = listOf(
        "astana" to LText("Астана", "Астана", "Astana"), "almaty" to LText("Алматы", "Алматы", "Almaty"),
        "shymkent" to LText("Шымкент", "Шымкент", "Shymkent"), "karaganda" to LText("Қарағанды", "Караганда", "Karaganda"),
        "aktobe" to LText("Ақтөбе", "Актобе", "Aktobe"), "taraz" to LText("Тараз", "Тараз", "Taraz"),
        "turkistan" to LText("Түркістан", "Туркестан", "Turkistan"), "pavlodar" to LText("Павлодар", "Павлодар", "Pavlodar"),
        "oskemen" to LText("Өскемен", "Усть-Каменогорск", "Oskemen"), "semey" to LText("Семей", "Семей", "Semey"),
        "kostanay" to LText("Қостанай", "Костанай", "Kostanay"), "atyrau" to LText("Атырау", "Атырау", "Atyrau"),
        "aktau" to LText("Ақтау", "Актау", "Aktau"), "oral" to LText("Орал", "Уральск", "Oral"),
        "kyzylorda" to LText("Қызылорда", "Кызылорда", "Kyzylorda"), "petropavl" to LText("Петропавл", "Петропавловск", "Petropavl"),
        "taldykorgan" to LText("Талдықорған", "Талдыкорган", "Taldykorgan"), "kokshetau" to LText("Көкшетау", "Кокшетау", "Kokshetau"),
        "other" to LText("Басқа", "Другой", "Other"), "remote" to LText("Қашықтан", "Удалённо", "Remote"),
    )
    fun city(id: String): LText? = CITIES.firstOrNull { it.first == id }?.second

    val EVENT_CATS: Map<String, LText> = mapOf(
        "career" to LText("Мансап", "Карьера", "Career"), "youth" to LText("Жастар ұйымы", "Молодёжь", "Youth"),
        "volunteer" to LText("Еріктілік", "Волонтёрство", "Volunteering"), "sport" to LText("Спорт", "Спорт", "Sport"),
        "training" to LText("Тренинг", "Тренинги", "Training"), "conf" to LText("Конференция", "Конференции", "Conference"),
        "holiday" to LText("Мереке", "Праздники", "Holiday"), "mentoring" to LText("Топтық менторлық", "Групповое менторство", "Group mentoring"),
        "contest" to LText("Байқау", "Конкурс", "Contest"), "hackathon" to LText("Хакатон", "Хакатон", "Hackathon"),
        "other" to LText("Басқа", "Другое", "Other"),
    )

    val DEAL_CATS: Map<String, LText> = mapOf(
        "food" to LText("Тамақ", "Еда", "Food"), "cinema" to LText("Кино", "Кино", "Cinema"), "books" to LText("Кітап", "Книги", "Books"),
        "sport" to LText("Спорт", "Спорт", "Sport"), "clothes" to LText("Киім", "Одежда", "Clothes"), "lang" to LText("Тіл", "Языки", "Languages"),
        "edu" to LText("Білім", "Обучение", "Education"), "cowork" to LText("Коворкинг", "Коворкинг", "Coworking"),
        "print" to LText("Басып шығару", "Печать", "Printing"),
        // student perks (online services)
        "dev" to LText("Әзірлеу", "Разработка", "Development"), "ai" to LText("ЖИ құралдары", "ИИ-инструменты", "AI tools"),
        "cloud" to LText("Бұлт", "Облако", "Cloud"), "design" to LText("Дизайн", "Дизайн", "Design"),
        "digital" to LText("Цифрлық сервистер", "Цифровые сервисы", "Digital services"), "learn" to LText("Онлайн оқу", "Онлайн-обучение", "Online learning"),
        "music" to LText("Музыка", "Музыка", "Music"), "transport" to LText("Көлік", "Транспорт", "Transport"), "other" to LText("Басқа", "Другое", "Other"),
    )

    val JOB_TAGS: Map<String, LText> = mapOf(
        "noexp" to LText("Тәжірибесіз", "Без опыта", "No experience"), "daily" to LText("Күнделікті төлем", "Оплата в тот же день", "Paid daily"),
        "remote" to LText("Қашықтан", "Удалённо", "Remote"), "near" to LText("Университетке жақын", "Рядом с вузом", "Near campus"),
        "evening" to LText("Кешке, сабақтан кейін", "Вечером, после пар", "Evenings, after classes"),
    )

    val OPP_TYPES: Map<String, LText> = mapOf(
        "mobility" to LText("Академиялық ұтқырлық", "Академическая мобильность", "Academic mobility"),
        "intl" to LText("Халықаралық бағдарлама", "Международная программа", "International programme"),
        "company" to LText("Компаниядағы тағылымдама", "Стажировка в компании", "Company internship"),
        "grant" to LText("Грант / байқау", "Грант / конкурс", "Grant / contest"),
    )

    /** the finer category an AI-structured feed item carries (Opportunity.feed.category) */
    val FEED_CATS: Map<String, LText> = linkedMapOf(
        "job" to LText("Жұмыс", "Работа", "Job"), "internship" to LText("Тағылымдама", "Стажировка", "Internship"),
        "research" to LText("Зерттеу", "Исследования", "Research"), "mobility" to LText("Академиялық ұтқырлық", "Академическая мобильность", "Academic mobility"),
        "scholarship" to LText("Стипендия", "Стипендия", "Scholarship"), "grant" to LText("Грант", "Грант", "Grant"),
        "exchange" to LText("Алмасу бағдарламасы", "Программа обмена", "Exchange programme"), "summer" to LText("Жазғы мектеп / бағдарлама", "Летняя школа / программа", "Summer school / programme"),
        "camp" to LText("Лагерь", "Лагерь", "Camp"), "summit" to LText("Саммит / форум", "Саммит / форум", "Summit / forum"),
        "hackathon" to LText("Хакатон", "Хакатон", "Hackathon"), "competition" to LText("Байқау", "Конкурс", "Competition"), "olympiad" to LText("Олимпиада", "Олимпиада", "Olympiad"),
        "startup" to LText("Стартап", "Стартап", "Startup"), "conference" to LText("Конференция", "Конференция", "Conference"), "volunteer" to LText("Еріктілік", "Волонтёрство", "Volunteering"),
        "course" to LText("Курс", "Курс", "Course"), "other" to LText("Басқа", "Другое", "Other"),
    )

    val COURSES: List<Course> = listOf(
        Course("c8", LText("CS50: программалауға кіріспе", "CS50: введение в программирование", "CS50: Introduction to Computer Science"),
            "Harvard (CS50)", "https://cs50.harvard.edu/x/", 10, "free", listOf("it", "all"), listOf("python")),
        Course("c9", LText("Жасанды интеллект негіздері", "Основы искусственного интеллекта", "Elements of AI"),
            "Elements of AI", "https://www.elementsofai.com", 6, "free", listOf("all"), listOf("data")),
    )
}

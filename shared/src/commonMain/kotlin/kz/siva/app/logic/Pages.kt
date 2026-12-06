package kz.siva.app.logic

import kz.siva.app.net.LText

/** Port of the web's lib/pages.ts: pages that hold several screens as tabs (/tools?t=cards). Pure. */
object Pages {
    data class PageTab(
        val id: String,
        val label: LText,
        val view: String? = null,
        val flags: List<String> = emptyList(),
        val account: Boolean = false,
        val platonus: Boolean = false,
    )

    data class TabPage(val id: String, val view: String, val label: LText, val tabs: List<PageTab>, val aliases: Map<String, String> = emptyMap())

    data class TabEnv(val features: Map<String, Boolean>, val signedIn: Boolean, val platonus: Boolean = false)

    private fun l(kk: String, ru: String, en: String) = LText(kk, ru, en)

    val PAGES: List<TabPage> = listOf(
        TabPage("tools", "tools", l("Оқу құралдары", "Учебные инструменты", "Study tools"), aliases = mapOf("materials" to "notes"), tabs = listOf(
            PageTab("notes", l("Конспектілер", "Конспекты", "Notes"), "notes"),
            PageTab("cards", l("Карточкалар", "Карточки", "Flashcards"), "cards"),
            PageTab("review", l("Қайталау", "Повторение", "Review"), "review"),
            PageTab("files", l("Файлдан оқу", "Учёба по файлам", "Study from files"), flags = listOf("studyai", "quiz")),
            PageTab("exam", l("Емтиханға дайындық", "Подготовка к экзамену", "Exam prep"), "exam"),
            PageTab("books", l("Менің кітаптарым", "Мои книги", "My books"), flags = listOf("reader")),
        )),
        TabPage("journey", "journey", l("Менің жолым", "Мой путь", "My path"), listOf(
            PageTab("journey", l("Студенттік жол", "Студенческий путь", "Student path"), "journey"),
            PageTab("roadmap", l("Даму жоспары", "План развития", "Growth plan"), "roadmap"),
        )),
        TabPage("certificates", "certificates", l("Анықтама мен құжаттар", "Справки и документы", "Certificates and documents"), listOf(
            PageTab("certificates", l("Анықтама", "Справка", "Certificate"), "certificates"),
            PageTab("docs", l("Құжаттар", "Документы", "Documents"), "docs"),
        )),
        TabPage("grades", "grades", l("Бағалар", "Оценки", "Grades"), listOf(
            PageTab("grades", l("Бағалар", "Оценки", "Grades"), "grades"),
            PageTab("gpa", l("GPA калькулятор", "Калькулятор GPA", "GPA calculator"), "gpa"),
            PageTab("platonus", l("Platonus", "Platonus", "Platonus"), account = true, platonus = true),
        )),
        TabPage("applications", "applications", l("Менің өтінімдерім", "Мои отклики", "My applications"), listOf(
            PageTab("applications", l("Менің өтінімдерім", "Мои отклики", "My applications"), "applications"),
            PageTab("alerts", l("Сақталған іздеулер", "Сохранённые поиски", "Saved searches"), "alerts", flags = listOf("alerts")),
        )),
        TabPage("feedback", "feedback", l("Ұсыныс және шағым", "Предложения и жалобы", "Suggestions and complaints"), listOf(
            PageTab("feedback", l("Ұсыныс және шағым", "Предложения и жалобы", "Suggestions and complaints"), "feedback", flags = listOf("feedback")),
            PageTab("surveys", l("Сауалнамалар", "Опросы", "Surveys"), "surveys", flags = listOf("surveys")),
        )),
        TabPage("portfolio", "portfolio", l("Жетістіктер", "Достижения", "Achievements"), listOf(
            PageTab("portfolio", l("Жетістіктер", "Достижения", "Achievements"), "portfolio"),
            PageTab("points", l("Ұпай", "Баллы", "Points"), "points", flags = listOf("points")),
        )),
        TabPage("settings", "settings", l("Параметрлер", "Параметры", "Settings"), listOf(
            PageTab("settings", l("Параметрлер", "Параметры", "Settings"), "settings"),
            PageTab("privacy", l("Құпиялылық", "Конфиденциальность", "Privacy"), "privacy"),
            PageTab("mine", l("Іс-әрекет тарихы", "История действий", "Activity history"), "mine"),
        )),
        TabPage("edit", "edit", l("Жеке ақпарат", "Личные данные", "Personal details"), listOf(
            PageTab("edit", l("Жеке ақпарат", "Личные данные", "Personal details"), "edit"),
            PageTab("verify", l("Студент мәртебесі", "Статус студента", "Student status"), flags = listOf("verify"), account = true),
        )),
    )

    fun pageOfModule(id: String): TabPage? = PAGES.firstOrNull { it.id == id }

    /** its own address or the old address of one of its tabs ('gpa' -> grades) */
    fun pageOfView(name: String): TabPage? = PAGES.firstOrNull { it.view == name }
        ?: PAGES.firstOrNull { p -> p.tabs.any { it.view == name } || p.aliases.containsKey(name) }

    fun tabOn(t: PageTab, e: TabEnv): Boolean =
        t.flags.all { e.features[it] == true } && (!t.account || e.signedIn) && (!t.platonus || e.platonus)

    fun visiblePageTabs(p: TabPage, e: TabEnv): List<PageTab> = p.tabs.filter { tabOn(it, e) }

    fun pickPageTab(p: TabPage, name: String, t: String?, e: TabEnv): String {
        val vis = visiblePageTabs(p, e)
        if (t != null && vis.any { it.id == t }) return t
        val own = p.tabs.firstOrNull { it.view == name } ?: p.tabs.firstOrNull { p.aliases[name] == it.id }
        if (own != null && own in vis) return own.id
        return (vis.firstOrNull() ?: p.tabs[0]).id
    }

    fun pageTabView(p: TabPage, tab: String): String = if (tab == p.tabs[0].id) p.view else "${p.view}?t=${WebRoutes.enc(tab)}"
}

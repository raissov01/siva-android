package kz.siva.app.logic

import kz.siva.app.net.LText

/**
 * Port of the web's lib/nav.ts (the information architecture): four tabs — Бүгін · Оқу · ЖИ · Барлығы — and every
 * module filed under one category of «Барлық қызметтер». A module switched off by its FEATURE_* flag is hidden
 * everywhere; a module with no content right now is hidden from the grids but still found by search. Pure.
 * English labels are the app's own (the web has kk/ru only).
 */
object Nav {
    data class TabDef(val id: String, val label: LText, val icon: String)
    data class Hub(val id: String, val label: LText, val icon: String)

    data class NavModule(
        val id: String,
        val view: String,
        val icon: String,
        val label: LText,
        val desc: LText,
        val hub: String,
        val short: LText? = null,
        /** null = primary list; "more" = «Тағы»; "sub" = inside another page (search only); "console" = apart */
        val slot: String? = null,
        val inPage: String? = null,
        val flags: List<String> = emptyList(),
        val keys: String = "",
        val section: String? = null,
        val tab: String? = null,
        val unless: String? = null,
        val console: Boolean = false,
        val searchOnly: Boolean = false,
        val platonus: Boolean = false,
        val social: Boolean = false,
        /**
         * the page is only for a signed-in student: hidden when signed out. The app's own rule: the site lists
         * «Амбассадор» to everyone, but its /ambassador answers the «no such page» screen to a signed-out visitor
         * (ambassador.tsx CabinetGate), so a tile there would lead nowhere.
         */
        val account: Boolean = false,
        /** the description when the server offers no Platonus ([NavCtx.platonus] false), for one that names it */
        val descNoPlatonus: LText? = null,
    )

    /** what decides whether a module shows */
    data class NavCtx(
        val features: Map<String, Boolean> = emptyMap(),
        val sections: NavSections.SectionData? = null,
        val signedIn: Boolean = false,
        val console: Boolean = false,
        val platonus: Boolean = false,
        val social: Boolean = false,
    )

    private fun l(kk: String, ru: String, en: String) = LText(kk, ru, en)

    val TABS = listOf(
        TabDef("home", l("Бүгін", "Сегодня", "Today"), "home"),
        TabDef("learn", l("Оқу", "Учёба", "Study"), "cap"),
        TabDef("ai", l("ЖИ", "ИИ", "AI"), "spark"),
        TabDef("all", l("Барлығы", "Все", "All"), "grid"),
    )
    val TAB_IDS = TABS.map { it.id }

    val MORE_LABEL = l("Тағы", "Ещё", "More")

    val HUBS = listOf(
        Hub("learn", l("Оқу", "Учёба", "Study"), "cap"),
        Hub("opportunities", l("Мүмкіндіктер", "Возможности", "Opportunities"), "briefcase"),
        Hub("campus-life", l("Кампус", "Кампус", "Campus"), "building"),
        Hub("profile", l("Профиль", "Профиль", "Profile"), "user"),
    )
    val HUB_IDS = HUBS.map { it.id }
    fun hubById(id: String) = HUBS.firstOrNull { it.id == id }

    private const val OPP = "opportunities"
    private const val LEARN = "learn"
    private const val CAMPUS = "campus-life"
    private const val PROFILE = "profile"

    val MODULES: List<NavModule> = listOf(
        /* ---------- Мүмкіндіктер ---------- */
        NavModule("foryou", "foryou", "target", l("Саған сай", "Подобрано для тебя", "Picked for you"), l("Академиялық бірінші, мерзімі жақындар жоғары", "Сначала учёба, ближайшие сроки выше", "Study first, nearest deadlines on top"), OPP,
            short = l("Саған сай", "Для тебя", "For you"), flags = listOf("feed"), keys = "feed лента для тебя сен үшін foryou саған сай подобрано для тебя picked for you"),
        NavModule("grants", "opps:grants", "award", l("Гранттар мен стипендиялар", "Гранты и стипендии", "Grants and scholarships"), l("Оқу мен зерттеуге қаржы, ұтқырлық, алмасу", "Деньги на учёбу, мобильность, обмены", "Money for study, mobility, exchanges"), OPP,
            short = l("Гранттар", "Гранты", "Grants"), section = "grants", keys = "grant стипендия scholarship грант mobility мобильность обмен exchange ұтқырлық алмасу"),
        NavModule("internships", "opps:intern", "globe", l("Тағылымдама", "Стажировки", "Internships"), l("Компаниялар, практика, Work & Travel", "Компании, практика, Work & Travel", "Companies, practice, Work & Travel"), OPP,
            short = l("Тағылымдама", "Стажировки", "Internships"), section = "intern", keys = "internship стажер практика лагерь camp"),
        NavModule("events", "opps:events", "ticket", l("Іс-шаралар", "Мероприятия", "Events"), l("Байқаулар, конференциялар", "Конкурсы, конференции", "Contests, conferences"), OPP,
            section = "events", keys = "event ивент конкурс конференция форум"),
        NavModule("jobs", "opps:jobs", "briefcase", l("Жұмыс", "Работа", "Jobs"), l("Қосымша жұмыс, жастар практикасы", "Подработка, молодёжная практика", "Part-time, youth practice"), OPP,
            section = "jobs", keys = "вакансия vacancy job подработка сұхбат собеседование interview сұхбатқа дайындық подготовка к собеседованию"),
        NavModule("courses", "opps:courses", "course", l("Курстар", "Курсы", "Courses"), l("Тегін онлайн курстар", "Бесплатные онлайн-курсы", "Free online courses"), OPP,
            keys = "course курс сертификат"),
        NavModule("applications", "applications", "file", l("Менің өтінімдерім", "Мои отклики", "My applications"), l("Қай кезеңде екенін бақылау", "Этапы и напоминания", "Stages and reminders"), OPP,
            short = l("Өтінімдерім", "Отклики", "Applications"), keys = "өтінім отклик заявка application"),
        NavModule("mentors", "mentors", "mentor", l("Менторлар", "Менторы", "Mentors"), l("Тәжірибелі студенттен кеңес", "Совет от старшекурсника", "Advice from a senior student"), OPP,
            slot = "more", flags = listOf("mentors"), keys = "mentor наставник"),
        NavModule("discounts", "bonus", "tag", l("Жеңілдіктер", "Скидки", "Discounts"), l("Студенттерге арналған", "Для студентов", "For students"), OPP,
            slot = "more", section = "deals", keys = "discount скидка жеңілдік промокод"),
        NavModule("ambassador", "ambassador", "flag", l("Амбассадор", "Амбассадор", "Ambassador"), l("SIVA өкілі болу", "Стать представителем SIVA", "Become a SIVA ambassador"), OPP,
            slot = "more", flags = listOf("ambassador"), account = true, keys = "ambassador"),
        NavModule("masters", "masters", "cap", l("Шетелде магистратура", "Магистратура за рубежом", "Master's abroad"), l("Стипендиялар, университеттер, мерзімдер", "Стипендии, университеты, сроки", "Scholarships, universities, deadlines"), OPP,
            short = l("Магистратура", "Магистратура", "Master's"), slot = "sub", inPage = "grants", keys = "masters магистратура стипендия scholarship chevening daad bolashak болашақ университет university ielts"),
        NavModule("gradintern", "grad-internships", "globe", l("Шетелде тағылымдама", "Стажировки за рубежом", "Internships abroad"), l("Бітіргеннен кейін", "После выпуска", "After graduation"), OPP,
            short = l("Шетелде тағылымдама", "Стажировки за рубежом", "Abroad"), slot = "sub", inPage = "internships", keys = "internship abroad стажировка за рубежом тағылымдама түлек выпускник graduate"),
        NavModule("suggest", "suggest", "plus", l("Мүмкіндік ұсыну", "Предложить возможность", "Suggest an opportunity"), l("Байқау не грант таптыңыз ба?", "Нашли конкурс или грант?", "Found a contest or a grant?"), OPP,
            short = l("Ұсыну", "Предложить", "Suggest"), slot = "more", keys = "ұсыну предложить suggest"),
        NavModule("alerts", "alerts", "bell", l("Сақталған іздеулер", "Сохранённые поиски", "Saved searches"), l("Жаңа сәйкестік туралы хабар", "Уведомления о новых совпадениях", "Alerts on new matches"), OPP,
            slot = "sub", inPage = "applications", flags = listOf("alerts"), keys = "alert подписка saved search іздеу поиск"),
        NavModule("hackathons", "opps:events?t=hackathons", "bolt", l("Хакатондар", "Хакатоны", "Hackathons"), l("Командалық жарыстар", "Командные соревнования", "Team competitions"), OPP,
            slot = "sub", inPage = "events", section = "events", tab = "hackathons", keys = "hackathon хакатон"),
        NavModule("fairs", "opps:events?t=conf", "building", l("Мансап жәрмеңкелері", "Ярмарки вакансий", "Career fairs"), l("Стендтер мен жұмыс берушілер", "Стенды и работодатели", "Booths and employers"), OPP,
            slot = "sub", inPage = "events", section = "events", tab = "conf", flags = listOf("events", "fairs"), keys = "fair ярмарка жәрмеңке"),

        /* ---------- Оқу ---------- */
        NavModule("timetable", "timetable", "timetable", l("Сабақ кестесі", "Расписание занятий", "Timetable"), l("Апталық сабақтар", "Пары на неделю", "Classes of the week"), LEARN,
            short = l("Кесте", "Расписание", "Timetable"), keys = "schedule расписание кесте пара"),
        NavModule("grades", "grades", "grades", l("Бағалар", "Оценки", "Grades"), l("РК, емтихан, қатыспау", "РК, экзамены, пропуски", "Midterms, exams, absences"), LEARN,
            keys = "grade оценка баға рк рейтинг"),
        NavModule("tools", "tools", "book", l("Оқу құралдары", "Учебные инструменты", "Study tools"), l("Конспектілер, карточкалар, қайталау, файлдан оқу", "Конспекты, карточки, повторение, учёба по файлам", "Notes, flashcards, review, study from files"), LEARN,
            short = l("Оқу құралы", "Инструменты", "Tools"), keys = "tools инструменты құрал конспект карточка повтор материал файл notes cards review flashcard оқу материалдары учебные материалы емтиханға дайындық подготовка к экзамену exam"),
        NavModule("ai", "ai", "spark", l("ЖИ көмекші", "AI-помощник", "AI assistant"), l("Түйіндеме, сұхбат, емтихан", "Резюме, собеседование, экзамен", "CV, interview, exam"), LEARN,
            short = l("ЖИ көмекші", "AI-помощник", "AI assistant"), keys = "ai жи ии чат chat gpt"),
        NavModule("group", "group", "users", l("Менің тобым", "Моя группа", "My group"), l("Топ кестесі мен хабарландырулар", "Расписание группы и объявления", "Group timetable and announcements"), LEARN,
            short = l("Тобым", "Группа", "Group"), flags = listOf("groups"), keys = "group группа топ староста"),
        NavModule("journey", "journey", "map", l("Менің жолым", "Мой путь", "My path"), l("Студенттік жол мен даму жоспары", "Путь студента и план развития", "Student path and growth plan"), LEARN,
            short = l("Менің жолым", "Мой путь", "My path"), keys = "journey путь жол roadmap work and travel мобильность магистратура курс студенттік жол студенческий путь даму жоспары план развития мақсат my path"),
        NavModule("subjects", "subjects", "layers", l("Пәндер", "Предметы", "Subjects"), l("Пән бойынша бәрі бір жерде", "Всё по предмету в одном месте", "Everything per subject in one place"), LEARN,
            keys = "subject предмет дисциплина"),
        NavModule("calendar", "calendar", "calendar", l("Күнтізбе мен тапсырмалар", "Календарь и задания", "Calendar and tasks"), l("Мерзімдер, үй жұмысы, іс-шаралар", "Сроки, домашка и события", "Deadlines, homework and events"), LEARN,
            short = l("Күнтізбе", "Календарь", "Calendar"), keys = "calendar календарь дедлайн deadline assignment task задание задача тапсырма тапсырмалар күнтізбе"),
        NavModule("sim", "sim", "grades", l("Емтихан симуляторлары", "Симуляторы экзаменов", "Exam simulators"), l("SAT және IELTS сынақ тесттері", "Пробные тесты SAT и IELTS", "SAT and IELTS mock tests"), LEARN,
            slot = "more", flags = listOf("examsim"), keys = "sat ielts mock exam simulator сынақ пробный тест симулятор емтихан экзамен"),
        NavModule("quiz", "quiz", "cards", l("Квиздер", "Квизы", "Quizzes"), l("Өзіңді тексер", "Проверь себя", "Test yourself"), LEARN,
            slot = "more", flags = listOf("quiz"), keys = "quiz квиз тест test"),
        NavModule("qa", "qa", "qa", l("Сұрақ-жауап", "Вопросы и ответы", "Q&A"), l("Пән бойынша сұрақтар", "Вопросы по предметам", "Questions per subject"), LEARN,
            slot = "more", flags = listOf("courseqa"), keys = "question вопрос сұрақ"),
        NavModule("useful", "useful", "folder", l("Кітапхана мен материалдар", "Библиотека и материалы", "Library and materials"), l("Файлдар кітапханасы, IELTS, SAT, түсу, шәкіртақы", "Библиотека файлов, IELTS, SAT, поступление, стипендии", "File library, IELTS, SAT, admission, stipends"), LEARN,
            short = l("Кітапхана", "Библиотека", "Library"), slot = "more", keys = "useful пайдалы материалдар полезные материалы library кітапхана библиотека материал пайдалы полезные ielts sat toefl gre nuet daad erasmus europass scholar материалы resources"),
        NavModule("gpa", "gpa", "calc", l("GPA калькулятор", "Калькулятор GPA", "GPA calculator"), l("Сессиядан кейінгі GPA", "GPA после сессии", "GPA after the session"), LEARN,
            slot = "sub", inPage = "grades", keys = "gpa калькулятор симулятор what-if что если пересдача цель gpa calculator simulator retake target"),
        NavModule("notes", "notes", "edit", l("Конспектілер", "Конспекты", "Notes"), l("Дәріс жазбалары", "Записи лекций", "Lecture notes"), LEARN,
            slot = "sub", inPage = "tools", keys = "note конспект жазба"),
        NavModule("cards", "cards", "cards", l("Карточкалар", "Карточки", "Flashcards"), l("Аралық қайталау", "Интервальное повторение", "Spaced repetition"), LEARN,
            slot = "sub", inPage = "tools", keys = "flashcard карточка"),
        NavModule("focus", "focus", "clock", l("Фокус", "Фокус", "Focus"), l("Таймер: 25 + 5, 50 + 10 немесе өз уақытың", "Таймер: 25 + 5, 50 + 10 или своё время", "Timer: 25 + 5, 50 + 10 or your own"), LEARN,
            slot = "more", flags = listOf("focus"), keys = "focus фокус pomodoro помодоро таймер timer концентрация зейін оқу уақыты время учёбы study time"),
        NavModule("review", "review", "sync", l("Қайталау", "Повторение", "Review"), l("Бүгінгі карточкалар", "Карточки на сегодня", "Today's cards"), LEARN,
            slot = "sub", inPage = "tools", keys = "review повтор"),
        NavModule("studyfiles", "notes?files=1", "file", l("Файлдан оқу", "Учёба по файлам", "Study from files"), l("Карточка, конспект, квиз файлдан", "Карточки, конспект, квиз из файла", "Cards, notes, quiz from a file"), LEARN,
            short = l("Файлдан оқу", "По файлам", "From files"), slot = "sub", inPage = "tools", flags = listOf("studyai", "quiz"), keys = "pdf файл file конспект summary карточка"),
        NavModule("mybooks", "tools?t=books", "book", l("Менің кітаптарым", "Мои книги", "My books"), l("Ашылған кітаптар, соңғы бет", "Открытые книги, последняя страница", "Opened books, last page"), LEARN,
            slot = "sub", inPage = "tools", flags = listOf("reader"), keys = "book книга кітап pdf reader читалка оқу read"),

        /* ---------- Кампус ---------- */
        NavModule("services", "services", "building", l("Университет қызметтері", "Услуги университета", "University services"), l("Анықтама, оқу ақысы, түсу", "Справки, оплата, поступление", "Certificates, tuition, admission"), CAMPUS,
            short = l("Қызметтер", "Услуги", "Services"), keys = "service услуга анықтама справка"),
        NavModule("map", "map", "map", l("Кампус картасы", "Карта кампуса", "Campus map"), l("Ғимараттар мен аудиториялар", "Корпуса и аудитории", "Buildings and rooms"), CAMPUS,
            short = l("Карта", "Карта", "Map"), keys = "map карта аудитория корпус"),
        NavModule("clubs", "clubs", "sport", l("Клубтар", "Клубы", "Clubs"), l("Қызығушылық бойынша", "По интересам", "By interest"), CAMPUS,
            flags = listOf("clubs"), keys = "club клуб"),
        NavModule("campus", "campus", "megaphone", l("Университет жаңалықтары", "Новости университета", "University news"), l("Университет ағыны, сауалнамалар, ресми хабарлар", "Лента вуза, опросы, официальные объявления", "University feed, polls, official notices"), CAMPUS,
            short = l("Жаңалықтар", "Новости вуза", "News"), flags = listOf("campus"), keys = "feed лента ағын кампус кампус сұрақтары вопросы кампуса ресми хабарландырулар официальные объявления announcement объявление хабарландыру university news"),
        NavModule("social", "feed", "chat", l("Студент ағыны", "Студенческая лента", "Student feed"), l("Гранттар, тағылымдама, сұрақтар: жазыңыз, талқылаңыз", "Гранты, стажировки, вопросы: пишите, обсуждайте", "Grants, internships, questions: post and discuss"), CAMPUS,
            short = l("Ағын", "Лента", "Feed"), social = true, keys = "social лента ағын пост post жазба пікір комментарий reddit threads қауымдастық сообщество community"),
        NavModule("feedback", "feedback", "feedback", l("Ұсыныс және шағым", "Предложения и жалобы", "Suggestions and complaints"), l("Анонимді түрде", "Анонимно", "Anonymously"), CAMPUS,
            short = l("Ұсыныс, шағым", "Жалобы", "Feedback"), flags = listOf("feedback"), keys = "feedback жалоба шағым"),
        NavModule("cafe", "cafe", "cup", l("Кофехана", "Кофейня", "Café"), l("Алдын ала тапсырыс", "Предзаказ", "Order ahead"), CAMPUS,
            slot = "more", flags = listOf("cafe"), keys = "cafe кофе coffee асхана столовая"),
        NavModule("print", "print", "printer", l("Полиграфия", "Полиграфия", "Print shop"), l("Басып шығару, көшірме", "Печать, копии", "Printing, copies"), CAMPUS,
            slot = "more", flags = listOf("print"), keys = "print печать басып шығару принтер"),
        NavModule("lostfound", "lostfound", "lostfound", l("Табылған заттар", "Бюро находок", "Lost & found"), l("Жоғалды не табылды", "Потеряли или нашли", "Lost or found"), CAMPUS,
            short = l("Табылғандар", "Находки", "Lost & found"), slot = "more", flags = listOf("lostfound"), keys = "lost found находка потеря"),
        NavModule("market", "market", "gift", l("Тегін заттар", "Отдам даром", "Free stuff"), l("Беру және алу", "Отдать и забрать", "Give and take"), CAMPUS,
            slot = "more", flags = listOf("market"), keys = "market отдам даром тегін free"),
        NavModule("roommates", "roommates", "bed", l("Пәтерлес", "Соседи по жилью", "Roommates"), l("Бөлме не көрші іздеу", "Комната или сосед", "A room or a roommate"), CAMPUS,
            short = l("Пәтерлес", "Соседи", "Roommates"), slot = "more", flags = listOf("roommates"), keys = "roommate сосед пәтер квартира жатақхана общежитие"),
        NavModule("wellbeing", "wellbeing", "health", l("Психологиялық қолдау", "Психологическая поддержка", "Psychological support"), l("Психолог, қолдау", "Психолог, поддержка", "Psychologist, support"), CAMPUS,
            short = l("Психолог", "Психолог", "Support"), slot = "more", flags = listOf("wellbeing"), keys = "wellbeing психолог стресс әл-ауқат благополучие mental health support"),
        NavModule("near", "map:near", "pin", l("Жақын маңда", "Рядом с кампусом", "Near campus"), l("Тамақ, дәріхана, көлік", "Еда, аптека, транспорт", "Food, pharmacy, transport"), CAMPUS,
            slot = "sub", inPage = "map", keys = "near рядом жақын"),
        NavModule("surveys", "surveys", "survey", l("Сауалнамалар", "Опросы", "Surveys"), l("Студент дауысы", "Голос студентов", "Student voice"), CAMPUS,
            slot = "sub", inPage = "feedback", flags = listOf("surveys"), keys = "survey опрос сауалнама voice дауыс голос"),

        /* ---------- Мен ---------- */
        NavModule("edit", "edit", "user", l("Жеке ақпарат", "Личные данные", "Personal details"), l("Факультет, курс, байланыс", "Факультет, курс, контакты", "Faculty, year, contacts"), PROFILE,
            short = l("Жеке ақпарат", "Личные данные", "Details"), keys = "profile профиль"),
        NavModule("platonus", "grades?t=platonus", "chart", l("Platonus", "Platonus", "Platonus"), l("Ресми бағалар, транскрипт, анықтамалар", "Официальные оценки, транскрипт, справки", "Official grades, transcript, certificates"), PROFILE,
            platonus = true, keys = "platonus платонус транскрипт transcript"),
        NavModule("portfolio", "portfolio", "award", l("Жетістіктер", "Достижения", "Achievements"), l("Сертификаттар мен портфолио", "Сертификаты и портфолио", "Certificates and portfolio"), PROFILE,
            keys = "portfolio certificate сертификат портфолио"),
        NavModule("saved", "saved", "bookmark", l("Сақталғандар", "Сохранённое", "Saved"), l("Белгіленген мүмкіндіктер", "Отмеченные возможности", "Bookmarked opportunities"), PROFILE,
            short = l("Сақталған", "Сохранённое", "Saved"), keys = "saved сохран избранное"),
        NavModule("notif", "notif", "bell", l("Хабарламалар", "Уведомления", "Notifications"), l("Мерзімдер мен хаттар", "Сроки и сообщения", "Deadlines and messages"), PROFILE,
            short = l("Хабарлар", "Уведомления", "Inbox"), keys = "inbox notification уведомление"),
        NavModule("settings", "settings", "gear", l("Параметрлер", "Параметры", "Settings"), l("Тіл, тақырып, деректер", "Язык, тема, данные", "Language, theme, data"), PROFILE,
            keys = "settings настройки тіл язык тема"),
        NavModule("points", "points", "trophy", l("Ұпай", "Баллы", "Points"), l("XP, серия, сыйлықтар", "XP, серия, награды", "XP, streak, rewards"), PROFILE,
            slot = "sub", inPage = "portfolio", flags = listOf("points"), keys = "points xp баллы ұпай streak серия"),
        NavModule("mine", "mine", "history", l("Іс-әрекет тарихы", "История действий", "Activity history"), l("Не істедіңіз", "Что вы делали", "What you did"), PROFILE,
            slot = "sub", inPage = "settings", keys = "history история"),
        NavModule("certificates", "certificates", "file", l("Анықтама мен құжаттар", "Справки и документы", "Certificates and documents"), l("Platonus арқылы анықтама, өтінімдер күйі, құжаттар", "Справка через Platonus, статус заявок, документы", "Certificates via Platonus, request status, documents"), CAMPUS,
            descNoPlatonus = l("Анықтама, өтінімдер күйі, құжаттар", "Справки, статус заявок, документы", "Certificates, request status, documents"),
            slot = "sub", inPage = "services", keys = "справка анықтама certificate platonus по месту требования pdf document документ құжаттарым мои документы құжаттар мен анықтамалар документы и справки"),
        NavModule("verify", "profile", "badge", l("Студент мәртебесі", "Статус студента", "Student status"), l("Растау және студент картасы", "Подтверждение и студенческая карта", "Verification and student card"), PROFILE,
            slot = "sub", inPage = "edit", flags = listOf("verify"), searchOnly = true, keys = "verify верификация растау карта card студенттік студенческий"),
        NavModule("privacy", "privacy", "shield", l("Құпиялылық", "Конфиденциальность", "Privacy"), l("Деректер қалай сақталады", "Как хранятся данные", "How data is kept"), PROFILE,
            keys = "privacy приватность"),
        NavModule("admin", "admin", "dashboard", l("Басқару панелі", "Панель управления", "Admin panel"), l("Модерация және контент", "Модерация и контент", "Moderation and content"), PROFILE,
            short = l("Басқару", "Управление", "Admin"), slot = "console", console = true, keys = "admin админ"),
    )

    private val byId = MODULES.associateBy { it.id }

    /** ids merged into another entry (menu cleanup 2026-11-27) */
    val MODULE_ALIASES = mapOf("assignments" to "calendar", "mydocs" to "certificates", "docs" to "certificates", "materials" to "tools", "roadmap" to "journey", "announcements" to "campus")
    private val VIEW_ALIASES = mapOf("announcements" to "campus")

    fun moduleById(id: String): NavModule? = byId[id] ?: MODULE_ALIASES[id]?.let { byId[it] }

    fun moduleHoldingView(name: String): NavModule? =
        Pages.pageOfView(name)?.let { byId[it.id] } ?: VIEW_ALIASES[name]?.let { byId[it] }

    /** the module's switches are on and the viewer may use it (search: empty content does not hide it) */
    fun moduleOn(x: NavModule, c: NavCtx): Boolean {
        val page = Pages.pageOfModule(x.id)
        if (page != null) {
            if (Pages.visiblePageTabs(page, Pages.TabEnv(c.features, c.signedIn)).isEmpty()) return false
        } else if (x.flags.isNotEmpty() && !x.flags.all { c.features[it] == true }) return false
        if (x.console && !c.console) return false
        if (x.account && !c.signedIn) return false
        if (x.platonus && !c.platonus) return false
        if (x.social && !c.social) return false
        if (x.unless != null && c.features[x.unless] == true) return false
        return true
    }

    /** the description shown for [x]: without Platonus on the server, none that names it */
    fun descOf(x: NavModule, c: NavCtx): LText = if (!c.platonus) x.descNoPlatonus ?: x.desc else x.desc

    /** shown in hubs: on, and not known to be empty */
    fun moduleShown(x: NavModule, c: NavCtx): Boolean {
        if (!moduleOn(x, c)) return false
        val d = c.sections
        if (x.section != null && d != null && !d.loading) {
            if (x.tab != null) {
                if (x.tab !in NavSections.visibleTabs(x.section, d)) return false
                if (NavSections.tabCount(x.section, x.tab, d) == 0) return false
            } else if (!NavSections.sectionShown(x.section, d)) return false
        }
        return true
    }

    fun moduleCount(x: NavModule, c: NavCtx): Int? {
        val d = c.sections
        if (x.section == null || d == null || d.loading) return null
        return if (x.tab != null) NavSections.tabCount(x.section, x.tab, d) else NavSections.sectionCount(x.section, d)
    }

    data class HubMenu(val primary: List<NavModule>, val more: List<NavModule>, val console: List<NavModule>)

    fun hubMenu(hub: String, c: NavCtx): HubMenu {
        val shown = MODULES.filter { it.hub == hub && !it.searchOnly && moduleShown(it, c) }
        return HubMenu(shown.filter { it.slot == null }, shown.filter { it.slot == "more" }, shown.filter { it.slot == "console" })
    }

    data class HubSection(val id: String, val label: LText, val items: List<NavModule>)

    /** the primary list and «Тағы» of a hub, empty ones left out (the console entry is not in them) */
    fun hubSections(hub: String, c: NavCtx): List<HubSection> {
        val h = hubById(hub) ?: return emptyList()
        val m = hubMenu(hub, c)
        return listOf(HubSection("main", h.label, m.primary), HubSection("more", MORE_LABEL, m.more)).filter { it.items.isNotEmpty() }
    }

    /** the module whose menu entry lights up for a module inside its page */
    fun menuModule(x: NavModule): NavModule = (if (x.slot == "sub" && x.inPage != null) moduleById(x.inPage) else null) ?: x

    private fun norm(s: String) = s.lowercase().replace('ё', 'е')
    private val WS = Regex("\\s+")

    /** every word of the query in the names, description or keywords (both languages); name-prefix matches first */
    fun searchModules(q: String, c: NavCtx): List<NavModule> {
        val words = norm(q).trim().split(WS).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return MODULES.filter { moduleOn(it, c) }.mapNotNull { x ->
            val names = norm(x.label.kk + " " + x.label.ru)
            val hay = listOf(names, norm(x.desc.kk + " " + x.desc.ru), norm(x.keys), x.id).joinToString(" ")
            if (!words.all { hay.contains(it) }) return@mapNotNull null
            val nameWords = names.split(WS)
            val score = if (words.all { w -> nameWords.any { it.startsWith(w) } }) 0 else 1
            x to score
        }.sortedBy { it.second }.map { it.first }
    }

    /* ---------- which tab lights up ---------- */
    fun tabOfModule(x: NavModule): String = when {
        x.id == "ai" -> "ai"
        x.hub == LEARN -> "learn"
        x.hub == PROFILE -> ""
        else -> "all"
    }

    private val EXTRA_TAB = mapOf(
        "home" to "home", "read" to "learn", "search" to "all", "opportunities" to "all", "campus-life" to "all",
        "opps" to "all", "bonus" to "all", "job" to "all", "opp" to "all", "event" to "all",
        "booth" to "all", "match" to "ai", "checkin" to "all",
        "chat" to "ai", "resume" to "ai", "interview" to "ai", "exam" to "ai", "plan" to "ai", "deck" to "learn", "study" to "ai",
        "club" to "all", "voice" to "all", "v" to "all", "doc" to "all", "pay" to "all", "admission" to "all",
    )

    fun tabOfView(name: String): String = moduleTab(name).ifEmpty { EXTRA_TAB[name] ?: "" }

    fun moduleTab(name: String): String {
        if (name in TAB_IDS) return name
        if (name == "opportunities" || name == "campus-life" || name == "opps" || name == "bonus") return "all"
        if (name == "profile") return ""
        val hit = MODULES.firstOrNull { !it.searchOnly && it.view.split(':', '?')[0] == name } ?: moduleHoldingView(name)
        return hit?.let { tabOfModule(it) } ?: ""
    }

    /* ---------- grids ---------- */
    fun tileLabel(x: NavModule): LText = x.short ?: x.label

    data class AllSection(val hub: Hub, val items: List<NavModule>)

    /** «Барлық қызметтер»: every category with the primary list, «Тағы» and the console entry */
    fun allSections(c: NavCtx): List<AllSection> = HUBS.map { hub ->
        val m = hubMenu(hub.id, c)
        AllSection(hub, m.primary + m.more + m.console)
    }.filter { it.items.isNotEmpty() }

    val LEARN_MAIN = listOf("timetable", "grades", "tools", "subjects", "calendar", "group", "journey")
    val LEARN_TOOLS = listOf("notes", "cards", "review", "focus", "studyfiles", "quiz")

    data class LearnLayout(val main: List<NavModule>, val tools: List<NavModule>, val more: List<NavModule>)

    /** the «Оқу» tab: the academic core as tiles, the study tools as shortcuts, the rest as a short list («ЖИ» is a tab) */
    fun learnLayout(c: NavCtx): LearnLayout {
        fun pick(ids: List<String>) = ids.mapNotNull { moduleById(it) }.filter { moduleShown(it, c) }
        val taken = (LEARN_MAIN + LEARN_TOOLS + "ai").toSet()
        val more = MODULES.filter { it.hub == LEARN && it.slot == null && it.id !in taken && moduleShown(it, c) } +
            MODULES.filter { it.hub == LEARN && it.slot == "more" && it.id !in taken && moduleShown(it, c) }
        return LearnLayout(pick(LEARN_MAIN), pick(LEARN_TOOLS), more)
    }

    /** the module a screen is; a tab or a screen that is no module gives null */
    fun moduleOfView(v: String): NavModule? {
        val name = v.split(':', '?')[0]
        if (name in TAB_IDS || name == "profile" || name == "opportunities" || name == "campus-life") return null
        return MODULES.firstOrNull { !it.searchOnly && it.view == v } ?: MODULES.firstOrNull { !it.searchOnly && it.view == name } ?: moduleHoldingView(name)
    }

    /** the 2×4 grid of «Бүгін» until the student pins their own (lib/pins.ts DEFAULT_PINS) */
    val DEFAULT_PINS = listOf("timetable", "grades", "tools", "certificates", "grants", "internships", "courses", "clubs")

    fun resolveIds(ids: List<String>, c: NavCtx): List<NavModule> = ids.mapNotNull { moduleById(it) }.filter { moduleOn(it, c) }
}

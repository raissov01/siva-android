package kz.siva.app.feature.timetable

/* JSON samples written from the Go structs (backend/internal/groups, backend/internal/katutt) and the TypeScript types
   of frontend/src/lib/groups.ts. The live endpoints need a signed-in student, so they could not be fetched from here:
   these are shape fixtures, not a recording of production. */
object TtFixtures {
    const val MINE = """
{
  "groups": [
    {"id": 41, "university": "Сейфуллин университеті", "name": "ВТ-21-1", "join_code": "ABCD-EFGH", "semester_start": "2026-09-01", "role": "starosta", "members": 23},
    {"id": 900, "university": "Институт цифровых технологий", "name": "06-057-26-01", "join_code": "", "semester_start": null, "role": "official", "members": 0}
  ],
  "entries": [
    {"id": 1, "group_id": 41, "wd": 0, "t": "08:00", "end": "09:20", "subject": "Алгоритмдер", "room": "2501", "teacher": "Оқытушы А.Б.", "kind": "lecture", "parity": "num"},
    {"id": 2, "group_id": 41, "wd": 0, "t": "08:00", "end": "09:20", "subject": "Физика", "room": "1203", "teacher": "", "kind": "practice", "parity": "den"},
    {"id": 3, "group_id": 41, "wd": 2, "t": "10:00", "end": "11:50", "subject": "Деректер базасы", "room": "2304", "teacher": "Оқытушы Д.К.", "kind": "lab", "parity": "every"},
    {"id": 10, "group_id": 900, "wd": 1, "t": "08:00", "end": "09:50", "subject": "Python тілінде программалау", "room": "2410", "teacher": "Оқытушы Н.Т.", "kind": "lab", "parity": "every", "subgroup": "A"},
    {"id": 11, "group_id": 900, "wd": 3, "t": "08:00", "end": "09:50", "subject": "Python тілінде программалау", "room": "2411", "teacher": "Оқытушы Н.Т.", "kind": "lab", "parity": "every", "subgroup": "B"},
    {"id": 12, "group_id": 900, "wd": 0, "t": "13:00", "end": "14:50", "subject": "Философия", "room": "1101", "teacher": "Оқытушы М.С.", "kind": "lecture", "parity": "every"}
  ],
  "overrides": [
    {"entry_id": 3, "group_id": 41, "date": "2026-12-09", "cancelled": true, "room": null, "t": null, "end": null, "note": "Оқытушы ауырып қалды"},
    {"entry_id": 1, "group_id": 41, "date": "2026-12-07", "cancelled": false, "room": "3001", "t": "09:00", "end": "10:20", "note": null}
  ],
  "broadcasts": [
    {"id": 5, "group_id": 41, "body": "Дүйсенбіде коллоквиум", "due_date": "2026-12-14", "link_url": "https://example.kz/kol", "created_at": "2026-12-05T10:30:00Z",
     "poll": {"question": "Қай күні?", "options": [{"idx": 0, "label": "Сейсенбі", "votes": null}, {"idx": 1, "label": "Бейсенбі", "votes": null}], "closes_at": "2026-12-10T18:59:59Z", "closed": false, "my_vote": null, "total": null}}
  ],
  "today": "2026-12-06",
  "official": {
    "group_id": 900, "code": "06-057-26-01", "base_code": "06-057-26-01", "institute": "Институт цифровых технологий", "course": 1,
    "programme": "6B06101 Информатика", "lang": "kk", "valid_from": "2026-10-19", "valid_to": "2026-12-04", "updated_at": "2026-11-20", "checked_at": "2026-12-06",
    "source_url": "https://kazatu.edu.kz/files/idt.zip", "stale": false, "active": true, "auto": true, "notify": false,
    "subgroup": {
      "options": ["A", "B"],
      "subjects": [{"key": "python тілінде программалау", "name": "Python тілінде программалау", "subs": ["A", "B"]}],
      "choice": {"all": "", "subjects": {}}
    }
  },
  "official_match": ""
}
"""

    /** nil slices from Go arrive as null; unknown keys must not break the parse */
    const val MINE_SPARSE = """{"groups": null, "entries": null, "overrides": null, "broadcasts": null, "today": "2026-12-06", "official": null, "future_field": 1}"""

    const val CATALOG = """
{
  "groups": [
    {"group_id": 901, "code": "06-057-26-01 а", "institute": "Институт цифровых технологий", "course": 1, "programme": "6B06101 Информатика", "lang": "kk", "stale": false},
    {"group_id": 902, "code": "06-057-26-01 б", "institute": "Институт цифровых технологий", "course": 1, "programme": "6B06101 Информатика", "lang": "kk", "stale": false},
    {"group_id": 903, "code": "06-057-24-02", "institute": "Институт цифровых технологий", "course": 3, "programme": "6B06101 Информатика", "lang": "ru", "stale": false},
    {"group_id": 904, "code": "05-183-25-29", "institute": "Энергетический институт", "course": 2, "programme": "", "lang": "kk", "stale": true},
    {"group_id": 905, "code": "03-073-26-17", "institute": "Энергетический институт", "course": null, "programme": "", "lang": "", "stale": false}
  ],
  "updated_at": "2026-11-27T05:20:00Z",
  "source": "https://kazatu.edu.kz/ru/pages/obucenie/bakalavriat"
}
"""
}

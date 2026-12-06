package kz.siva.app.feature.social

/* Response samples.
   - CONFIG_REAL and NOT_FOUND_REAL are real anonymous answers of the production API (GET, 2026-12-06): /api/config
     (trimmed: contact numbers, URLs and the push key removed) and /api/social/topics, which answers 404 outside the
     preview list.
   - Everything else could not be fetched (the preview 404s anonymous readers), so it is written from the Go structs that
     encode it (backend/internal/social/feed.go Post/Topic/Author, comments.go Comment, polls.go Poll, mutes.go Mute,
     me.go) with their json tags, plus docs/api/social.md. */

const val CONFIG_REAL = """{"emailAuth":true,"features":{"alerts":true,"cafe":true,"campus":true,"clubs":true,"events":true,"feed":true,"feeds":true,"lostfound":true,"market":true,"print":true,"social_feed":true,"social_rec":true,"streak":true,"studyai":true,"subject_reviews":false,"whatsapp":true},"googleLogin":true,"mapSatellite":null,"marketSeason":null,"platonusConnect":false,"platonusLogin":false,"socialWrite":true}"""

const val NOT_FOUND_REAL = """{"error":{"code":"not_found","message":"Мұндай бет жоқ."}}"""

const val TOPICS_JSON = """{"topics":[
 {"slug":"grants","title_kk":"Гранттар","title_ru":"Гранты","icon":"award","followed":true,"post_count":12},
 {"slug":"qa","title_kk":"Сұрақ-жауап","title_ru":"Вопросы","icon":"chat","followed":false,"post_count":4}]}"""

const val POST_CHANNEL_JSON = """{"id":"0b5c3a52-1f7e-4b8e-9c1a-2d3e4f5a6b7c","kind":"channel",
 "author":{"type":"channel","name":"StudyGrants","handle":"studygrants","avatar_url":"/api/social/images/av1.jpg","verified":true},
 "topic":{"slug":"grants","title_kk":"Гранттар","title_ru":"Гранты"},"title":null,
 "body":"DAAD стипендиясы: https://daad.de/x","images":[{"url":"/api/social/images/a1.jpg","w":1280,"h":720}],
 "link":{"url":"https://daad.de/x","title":"DAAD","domain":"daad.de"},"source_url":"https://t.me/studygrants/7673","deadline":"2026-12-20",
 "created_at":"2026-12-05T08:00:00Z","counts":{"up":7,"down":1,"likes":9,"comments":3},"my":{"vote":1,"liked":false,"saved":true,"is_author":false},
 "status":"published","also_in":[{"name":"Grants KZ","handle":"grantskz","url":"https://t.me/grantskz/1"}],"poll":null,
 "why":{"code":"follow_topic","text_kk":"сен «Гранттар» тақырыбына жазылғансың","text_ru":"вы подписаны на тему «Гранты»"}}"""

const val POST_STUDENT_JSON = """{"id":"p2","kind":"student","author":{"type":"user","name":"Аружан Т.","handle":null,"avatar_url":null,"verified":true},
 "topic":{"slug":"qa","title_kk":"Сұрақ-жауап","title_ru":"Вопросы"},"title":"Кітапхана","body":"Кітапхана сенбіде ашық па?","images":[],"link":null,
 "source_url":null,"deadline":null,"created_at":"2026-12-05T09:30:00Z","counts":{"up":0,"down":0,"likes":2,"comments":0},
 "my":{"vote":0,"liked":false,"saved":false,"is_author":true},"status":"pending","also_in":[],
 "poll":{"options":[{"id":11,"text":"Иә","votes":null},{"id":12,"text":"Жоқ","votes":null}],"total":null,"closes_at":"2026-12-08T09:30:00Z","closed":false,"my_choice":null},
 "moderation":{"hold":"trust","reason":null,"appeal":"none","can_appeal":false}}"""

val FEED_JSON = """{"posts":[$POST_CHANNEL_JSON,$POST_STUDENT_JSON],"next_cursor":"eyJzIjoiaG90In0=","reaction_variant":"likes"}"""
val FEED_FORYOU_JSON = """{"posts":[$POST_CHANNEL_JSON],"next_cursor":null,"reaction_variant":"votes","personalized":true,"session_id":"7d1e2c4a-0000-4000-8000-000000000001"}"""
val POST_ANSWER_JSON = """{"post":$POST_CHANNEL_JSON,"reaction_variant":"votes"}"""

const val COMMENTS_JSON = """{"comments":[
 {"id":"c1","post_id":"p1","parent_id":null,"depth":0,"author":{"type":"user","name":"Дана С.","handle":null,"avatar_url":null,"verified":true},"body":"Рақмет!","created_at":"2026-12-05T10:00:00Z","counts":{"up":2,"down":0,"likes":1},"my":{"vote":0,"liked":false,"is_author":false},"status":"published","muted":false},
 {"id":"c2","post_id":"p1","parent_id":"c1","depth":1,"author":{"type":"user","name":"Студент","handle":null,"avatar_url":null,"verified":false},"body":"[deleted]","created_at":"2026-12-05T10:05:00Z","counts":{"up":0,"down":0,"likes":0},"my":{"vote":0,"liked":false,"is_author":false},"status":"removed","muted":false},
 {"id":"c3","post_id":"p1","parent_id":"c1","depth":1,"author":{"type":"user","name":"Ерлан Б.","handle":null,"avatar_url":null,"verified":true},"body":"Мен де","created_at":"2026-12-05T10:06:00Z","counts":{"up":0,"down":0,"likes":0},"my":{"vote":0,"liked":false,"is_author":true},"status":"removed","muted":true,
  "moderation":{"hold":null,"reason":"spam","appeal":"none","can_appeal":true}}],"reaction_variant":"votes"}"""

const val ME_JSON = """{"trust_level":0,"limits":{"posts_per_day":1,"comments_per_day":10,"posts_left":1,"comments_left":10,"links":false,"images":true},
 "next_level_hint":{"level":1,"days_left":2,"comments_left":3,"activity_left":0,"reactions_left":0,"clean_days_left":0},"demoted_until":null,"posts_held":true}"""

const val MUTES_JSON = """{"mutes":[{"id":"m1","type":"channel","name":"StudyGrants","handle":"studygrants","avatar_url":null,"created_at":"2026-12-01T10:00:00Z"}]}"""

package kz.siva.app.feature.study

import kotlin.random.Random
import kotlinx.serialization.Serializable
import kz.siva.app.core.Lang
import kz.siva.app.platform.nowMs

/*
 * «Лекция конспектісі»: the note model, the three templates, Markdown / plain-text export and search.
 * Port of frontend/src/lib/notes.ts (without the AI prompt: «Қорытып, карточка жаса» needs /api/chat, see the report).
 * A note is a flat list of blocks; the only nesting is one indent level on list and checklist items. A Cornell note
 * splits its blocks into three zones: cues | notes | summary. The strings written into a note (template headings,
 * export labels) are kk or ru, as on the web; English reads Russian.
 */

/** the language a note is written / exported in */
enum class NoteLang { KK, RU }

fun Lang.noteLang(): NoteLang = if (this == Lang.KK) NoteLang.KK else NoteLang.RU

/** a two-language label; English reads the Russian one */
class Tr(val kk: String, val ru: String, val en: String = ru) {
    fun of(lang: NoteLang): String = if (lang == NoteLang.KK) kk else ru
    fun of(lang: Lang): String = when (lang) { Lang.KK -> kk; Lang.RU -> ru; Lang.EN -> en }
}

object BlockType {
    const val P = "p"
    const val H = "h"
    const val LI = "li"
    const val TODO = "todo"
    const val CALLOUT = "callout"
    const val IMG = "img"
    val ALL = listOf(P, H, LI, TODO, CALLOUT, IMG)
    /** the types the editor offers (a photo block cannot be made in the app, but one that exists is kept and exported) */
    val EDITABLE = listOf(P, H, LI, TODO, CALLOUT)
}

/** Cornell zones; the other templates use only MAIN */
object Zone {
    const val CUE = "cue"
    const val MAIN = "main"
    const val SUM = "sum"
    val ALL = listOf(CUE, MAIN, SUM)
}

object Template {
    const val LECTURE = "lecture"
    const val CORNELL = "cornell"
    const val SEMINAR = "seminar"
    val ALL = listOf(LECTURE, CORNELL, SEMINAR)
}

@Serializable
data class Block(
    val id: String,
    val t: String,
    val text: String = "",
    /** checklist item done */
    val checked: Boolean = false,
    /** list / checklist item one level in */
    val indent: Boolean = false,
    val zone: String? = null,
    /** photo block: the id of the picture (photos are not created in the app) */
    val img: String? = null,
)

@Serializable
data class Note(
    val id: String,
    /** subject id */
    val subject: String,
    val template: String,
    val title: String = "",
    val blocks: List<Block> = emptyList(),
    /** optional class day 'YYYY-MM-DD' and start time 'HH:MM' the note belongs to */
    val date: String = "",
    val classT: String = "",
    val created: Long = 0,
    val updated: Long = 0,
)

object Notes {
    val TEMPLATE_LABEL = mapOf(
        Template.LECTURE to Tr("Лекция", "Лекция", "Lecture"),
        Template.CORNELL to Tr("Cornell", "Корнелл", "Cornell"),
        Template.SEMINAR to Tr("Семинар / СӨЖ", "Семинар / СРС", "Seminar / self-study"),
    )
    val TEMPLATE_HINT = mapOf(
        Template.LECTURE to Tr("Негізгі ойлар, терминдер, сұрақтар", "Главные мысли, термины, вопросы", "Main ideas, terms, questions"),
        Template.CORNELL to Tr("Сұрақтар | жазба | қорытынды", "Вопросы | записи | итог", "Cues | notes | summary"),
        Template.SEMINAR to Tr("Тапсырма, жоспар, дереккөздер, қорытынды", "Задание, план, источники, вывод", "Task, plan, sources, conclusion"),
    )
    val ZONE_LABEL = mapOf(
        Zone.CUE to Tr("Сұрақтар мен кілт сөздер", "Вопросы и ключевые слова", "Cues and keywords"),
        Zone.MAIN to Tr("Жазба", "Записи", "Notes"),
        Zone.SUM to Tr("Қорытынды", "Итог", "Summary"),
    )
    val BLOCK_LABEL = mapOf(
        BlockType.P to Tr("Мәтін", "Текст", "Text"),
        BlockType.H to Tr("Тақырыпша", "Подзаголовок", "Heading"),
        BlockType.LI to Tr("Тізім", "Список", "List"),
        BlockType.TODO to Tr("Чекбокс", "Чекбокс", "Checkbox"),
        BlockType.CALLOUT to Tr("Маңызды", "Важно", "Important"),
        BlockType.IMG to Tr("Сурет", "Фото", "Photo"),
    )

    private var seq = 0

    /** a short unique id (time + counter + random), good enough for one device */
    fun newId(prefix: String = "b", now: Long = nowMs()): String {
        seq = (seq + 1) % 1296
        return prefix + now.toString(36) + seq.toString(36).padStart(2, '0') + Random.nextInt(1296).toString(36).padStart(2, '0')
    }

    fun block(t: String, text: String = "", checked: Boolean = false, indent: Boolean = false, zone: String? = null, img: String? = null): Block =
        Block(newId(), t, text, checked, indent, zone, img)

    /** the starting blocks of a template, headings in the note's language */
    fun templateBlocks(tpl: String, lang: NoteLang): List<Block> {
        fun h(kk: String, ru: String) = block(BlockType.H, if (lang == NoteLang.KK) kk else ru)
        if (tpl == Template.CORNELL) {
            return listOf(block(BlockType.P, zone = Zone.CUE), block(BlockType.P, zone = Zone.MAIN), block(BlockType.P, zone = Zone.SUM))
        }
        if (tpl == Template.SEMINAR) {
            return listOf(
                h("Тапсырма", "Задание"), block(BlockType.P),
                h("Жоспар", "План"), block(BlockType.TODO), block(BlockType.TODO),
                h("Дереккөздер", "Источники"), block(BlockType.LI),
                h("Қорытынды", "Вывод"), block(BlockType.CALLOUT),
            )
        }
        return listOf(
            h("Негізгі ойлар", "Главные мысли"), block(BlockType.LI),
            h("Терминдер", "Термины"), block(BlockType.LI),
            h("Сұрақтар", "Вопросы"), block(BlockType.TODO),
        )
    }

    fun newNote(tpl: String, subject: String, lang: NoteLang, now: Long = nowMs(), date: String = "", classT: String = ""): Note =
        Note(newId("n", now), subject, tpl, "", templateBlocks(tpl, lang), date, classT, now, now)

    /** the shown title: the student's, else template + date */
    fun noteTitle(n: Note, lang: NoteLang): String {
        val own = n.title.trim()
        if (own.isNotEmpty()) return own
        val label = (TEMPLATE_LABEL[n.template] ?: TEMPLATE_LABEL.getValue(Template.LECTURE)).of(lang)
        return label + if (n.date.isNotEmpty()) " " + n.date.split('-').reversed().joinToString(".") else ""
    }

    private fun zoneOf(b: Block) = b.zone ?: Zone.MAIN

    /** blocks in display order: Cornell zone by zone, others as stored */
    fun orderedBlocks(n: Note): List<Block> =
        if (n.template != Template.CORNELL) n.blocks else Zone.ALL.flatMap { z -> n.blocks.filter { zoneOf(it) == z } }

    /* ---------- export ---------- */
    private val MD_ESCAPE = Regex("^(#{1,6}\\s|>|\\s*[-*+]\\s|\\d+\\.\\s)")
    private fun mdEscape(s: String) = MD_ESCAPE.replace(s) { "\\" + it.value }

    private fun label(t: String, lang: NoteLang) = BLOCK_LABEL.getValue(t).of(lang)

    private fun blockMd(b: Block, lang: NoteLang): String {
        val pad = if (b.indent) "  " else ""
        val text = b.text.replace("\r\n", "\n").replace('\r', '\n')
        return when (b.t) {
            BlockType.H -> "## " + text.replace(Regex("\n+"), " ")
            BlockType.LI -> pad + "- " + text.replace("\n", "\n$pad  ")
            BlockType.TODO -> pad + (if (b.checked) "- [x] " else "- [ ] ") + text.replace("\n", "\n$pad  ")
            BlockType.CALLOUT -> "> **" + label(BlockType.CALLOUT, lang) + ":** " + text.replace("\n", "\n> ")
            BlockType.IMG -> "*[" + label(BlockType.IMG, lang) + (if (text.isNotBlank()) ": " + text.trim() else "") + "]*"
            else -> text.split('\n').joinToString("\n") { mdEscape(it) }
        }
    }

    private fun blockTxt(b: Block, lang: NoteLang): String {
        val pad = if (b.indent) "    " else ""
        return when (b.t) {
            BlockType.H -> b.text.uppercase()
            BlockType.LI -> pad + "• " + b.text
            BlockType.TODO -> pad + (if (b.checked) "[x] " else "[ ] ") + b.text
            BlockType.CALLOUT -> "! " + label(BlockType.CALLOUT, lang) + ": " + b.text
            BlockType.IMG -> "[" + label(BlockType.IMG, lang) + (if (b.text.isNotBlank()) ": " + b.text.trim() else "") + "]"
            else -> b.text
        }
    }

    /** consecutive list lines stay together, other blocks are separated by a blank line */
    private fun joinBlocks(blocks: List<Block>, one: (Block) -> String): String {
        val out = StringBuilder()
        var prev: Block? = null
        fun listy(x: Block?) = x != null && (x.t == BlockType.LI || x.t == BlockType.TODO)
        for (b in blocks) {
            if (b.text.isBlank() && b.t != BlockType.IMG) continue // empty template slots are not exported
            if (out.isNotEmpty()) out.append(if (listy(prev) && listy(b)) "\n" else "\n\n")
            out.append(one(b))
            prev = b
        }
        return out.toString()
    }

    private fun metaLine(n: Note, subjectName: String, lang: NoteLang): String =
        listOf(
            subjectName,
            (TEMPLATE_LABEL[n.template] ?: TEMPLATE_LABEL.getValue(Template.LECTURE)).of(lang),
            if (n.date.isNotEmpty()) n.date + (if (n.classT.isNotEmpty()) " " + n.classT else "") else "",
        ).filter { it.isNotEmpty() }.joinToString(" · ")

    fun noteToMarkdown(n: Note, subjectName: String, lang: NoteLang): String {
        val parts = ArrayList<String>()
        parts.add("# " + noteTitle(n, lang).replace(Regex("\n+"), " "))
        parts.add("_" + metaLine(n, subjectName, lang) + "_")
        if (n.template == Template.CORNELL) {
            for (z in Zone.ALL) {
                val body = joinBlocks(n.blocks.filter { zoneOf(it) == z }) { blockMd(it, lang) }
                if (body.isNotEmpty()) parts.add("## " + ZONE_LABEL.getValue(z).of(lang) + "\n\n" + body)
            }
        } else {
            val body = joinBlocks(n.blocks) { blockMd(it, lang) }
            if (body.isNotEmpty()) parts.add(body)
        }
        return parts.joinToString("\n\n") + "\n"
    }

    fun noteToText(n: Note, subjectName: String, lang: NoteLang): String {
        val parts = ArrayList<String>()
        parts.add(noteTitle(n, lang))
        parts.add(metaLine(n, subjectName, lang))
        if (n.template == Template.CORNELL) {
            for (z in Zone.ALL) {
                val body = joinBlocks(n.blocks.filter { zoneOf(it) == z }) { blockTxt(it, lang) }
                if (body.isNotEmpty()) parts.add(ZONE_LABEL.getValue(z).of(lang).uppercase() + "\n" + body)
            }
        } else {
            val body = joinBlocks(n.blocks) { blockTxt(it, lang) }
            if (body.isNotEmpty()) parts.add(body)
        }
        return parts.joinToString("\n\n") + "\n"
    }

    /** a safe file name from the title: letters (any script), digits, dashes */
    fun fileName(n: Note, lang: NoteLang, ext: String): String {
        val sb = StringBuilder()
        var gap = false
        for (ch in noteTitle(n, lang).lowercase()) {
            if (ch.isLetterOrDigit()) {
                if (gap && sb.isNotEmpty()) sb.append('-')
                gap = false
                sb.append(ch)
            } else gap = true
        }
        val base = sb.toString().take(60).ifEmpty { "note" }
        return "$base.$ext"
    }

    /* ---------- search ---------- */
    /** the note's text for search: title and every block, in display order */
    fun plainText(n: Note): String = (listOf(n.title) + orderedBlocks(n).map { it.text }).filter { it.isNotBlank() }.joinToString("\n")

    private fun fold(s: String) = s.lowercase().replace('ё', 'е')

    data class NoteHit(val note: Note, val snippet: String)

    /** notes containing every word of the query (case-insensitive), newest first, with a short snippet around the first word */
    fun searchNotes(notes: List<Note>, q: String): List<NoteHit> {
        val words = fold(q).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val sorted = notes.sortedByDescending { it.updated }
        if (words.isEmpty()) return sorted.map { NoteHit(it, "") }
        val out = ArrayList<NoteHit>()
        for (note in sorted) {
            val text = plainText(note)
            val f = fold(text)
            if (!words.all { f.contains(it) }) continue
            val at = f.indexOf(words[0])
            val from = maxOf(0, at - 30)
            val end = maxOf(minOf(from, text.length), minOf(text.length, at + words[0].length + 50))
            val snippet = (if (from > 0) "…" else "") +
                text.substring(minOf(from, text.length), end).replace(Regex("\\s+"), " ").trim() +
                (if (at + words[0].length + 50 < text.length) "…" else "")
            out.add(NoteHit(note, snippet))
        }
        return out
    }

    /* ---------- validation of stored data ---------- */
    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val HM = Regex("^\\d{2}:\\d{2}$")

    /** a stored note -> a valid one, or null when it has no id or subject */
    fun cleanNote(x: Note?): Note? {
        if (x == null || x.id.isEmpty()) return null
        val template = if (x.template in Template.ALL) x.template else Template.LECTURE
        val blocks = ArrayList<Block>()
        for (b in x.blocks) {
            if (b.id.isEmpty() || b.t !in BlockType.ALL) continue
            if (b.t == BlockType.IMG && b.img.isNullOrEmpty()) continue
            blocks.add(
                Block(
                    id = b.id, t = b.t, text = b.text, checked = b.checked,
                    indent = b.indent && (b.t == BlockType.LI || b.t == BlockType.TODO),
                    zone = b.zone?.takeIf { it in Zone.ALL },
                    img = if (b.t == BlockType.IMG) b.img else null,
                ),
            )
        }
        return Note(
            id = x.id, subject = x.subject, template = template, title = x.title.take(300), blocks = blocks,
            date = if (DATE.matches(x.date)) x.date else "", classT = if (HM.matches(x.classT)) x.classT else "",
            created = maxOf(0, x.created), updated = maxOf(0, x.updated),
        )
    }
}

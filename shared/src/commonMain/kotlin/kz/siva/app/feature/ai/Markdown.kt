package kz.siva.app.feature.ai

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val HEADING = Regex("^#{1,4}\\s*(.+)$")
private val BOLD = Regex("\\*\\*(.+?)\\*\\*")

/** What the web's MdLite renders: `**bold**` and `#` headings (as bold lines); everything else, lists included, is plain text. */
fun renderMd(s: String, bold: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold)): AnnotatedString = buildAnnotatedString {
    s.split('\n').forEachIndexed { li, line ->
        if (li > 0) append('\n')
        val h = HEADING.find(line)
        if (h != null) { withStyle(bold) { append(h.groupValues[1]) }; return@forEachIndexed }
        var at = 0
        for (m in BOLD.findAll(line)) {
            append(line.substring(at, m.range.first))
            withStyle(bold) { append(m.groupValues[1]) }
            at = m.range.last + 1
        }
        append(line.substring(at))
    }
}

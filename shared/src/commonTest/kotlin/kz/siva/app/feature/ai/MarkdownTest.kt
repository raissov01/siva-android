package kz.siva.app.feature.ai

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownTest {
    @Test fun boldAndHeadingsLikeTheWebsMdLite() {
        val a = renderMd("# Title\nA **bold** and **more** text\n- item")
        assertEquals("Title\nA bold and more text\n- item", a.text)
        val bolds = a.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.map { a.text.substring(it.start, it.end) }
        assertEquals(listOf("Title", "bold", "more"), bolds)
    }

    @Test fun plainTextAndUnclosedMarkersPassThrough() {
        assertEquals("a ** b", renderMd("a ** b").text)
        assertEquals(0, renderMd("no markup").spanStyles.size)
        assertEquals("", renderMd("").text)
        assertEquals(SpanStyle(fontWeight = FontWeight.Bold), renderMd("**x**").spanStyles.single().item)
    }
}

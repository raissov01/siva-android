package kz.siva.app.feature.grades

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kz.siva.app.core.Lang
import kz.siva.app.core.LocalLang
import kz.siva.app.ui.components.SField
import kz.siva.app.ui.components.SIcon
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/*
 * The site's kk / ru strings are copied verbatim; English comes from the site's own dictionary (lib/i18n/en.ts, keyed by
 * the Kazakh string, `{0}` placeholders) in GradesEn.kt, so the app reads the same as the site in all three languages.
 * A string the dictionary lacks shows the Russian text, like the rest of the app does for API texts.
 */
internal fun fill(t: String, a: Array<out Any?>): String {
    if (a.isEmpty()) return t
    var s = t
    for (i in a.indices) s = s.replace("{$i}", a[i].toString())
    return s
}

internal fun Lang.xt(kk: String, ru: String, vararg a: Any?): String =
    fill(
        when (this) {
            Lang.KK -> kk
            Lang.RU -> ru
            Lang.EN -> GRADES_EN[kk] ?: ru
        },
        a,
    )

@Composable
@ReadOnlyComposable
internal fun tx(kk: String, ru: String, vararg a: Any?): String = LocalLang.current.xt(kk, ru, *a)

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = modifier)

@Composable
internal fun Body(text: String, modifier: Modifier = Modifier, color: Color = Siva.c.text, bold: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = if (bold) FontWeight.SemiBold else null, modifier = modifier)

@Composable
internal fun H3(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = Siva.c.text, modifier = modifier)

@Composable
internal fun Eyebrow(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = Siva.c.muted, modifier = modifier)

@Composable
internal fun BigNum(text: String, modifier: Modifier = Modifier, color: Color = Siva.c.text) =
    Text(text, style = MaterialTheme.typography.headlineMedium, color = color, modifier = modifier)

/** a flat pill: pale fill, ink text, optional 1px border */
@Composable
internal fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(Radii.pill)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { SIcon(icon, tint = fg, size = 14.dp); Spacer(Modifier.width(4.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelSmall)
    }
}

/** the four score bands on the pastel families: ≥90 mint, 75–89 sky, 50–74 peach, below 50 rose */
@Composable
internal fun bandColors(b: Band): Pair<Color, Color> {
    val c = Siva.c
    return when (b) {
        Band.A -> c.pale[2] to c.ink[2]
        Band.B -> c.pale[4] to c.ink[4]
        Band.C -> c.pale[3] to c.ink[3]
        Band.D -> c.dangerSoft to c.danger
    }
}

@Composable
internal fun StatusPill(status: Status, modifier: Modifier = Modifier) {
    val c = Siva.c
    val (bg, fg) = when (status) {
        Status.Good -> c.pale[2] to c.ink[2]
        Status.Edge -> c.pale[3] to c.ink[3]
        Status.Risk -> c.dangerSoft to c.danger
        Status.Passed -> c.pale[4] to c.ink[4]
    }
    val word = when (status) {
        Status.Good -> tx("Жақсы", "Хорошо")
        Status.Edge -> tx("Шекте", "На грани")
        Status.Passed -> tx("Өтті", "Сдано")
        Status.Risk -> tx("Қауіпті", "Опасно")
    }
    Pill(word, bg, fg, modifier, icon = if (status == Status.Risk) SivaIcons.Flag else SivaIcons.Check)
}

/** a flat 1px-bordered block on the page background (the site's .group) */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.r)).border(1.dp, Siva.c.line, RoundedCornerShape(Radii.r))) { content() }
}

@Composable
internal fun KeyValue(label: String, value: String, modifier: Modifier = Modifier, bad: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Siva.c.muted, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = if (bad) Siva.c.danger else Siva.c.text)
    }
}

@Composable
internal fun Rule() { Box(Modifier.fillMaxWidth().height(1.dp).background(Siva.c.line)) }

@Composable
internal fun Gap(h: Int = 10) { Spacer(Modifier.height(h.dp)) }

/**
 * a number typed as text: free while typing, every valid entry is committed at once ([parse] returns the value to commit,
 * or null when the text is not (yet) valid), and the text is tidied to the stored value when the field loses focus.
 */
@Composable
internal fun LiveField(
    label: String, display: String, onText: (String) -> Unit, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Decimal,
    error: String? = null, enabled: Boolean = true, placeholder: String? = null,
) {
    var text by remember { mutableStateOf(display) }
    var focused by remember { mutableStateOf(false) }
    // a value that arrives from outside shows up in the field, unless the student is typing in it
    LaunchedEffect(display) { if (!focused) text = display }
    SField(
        value = text, onChange = { text = it; onText(it) }, label = label, keyboard = keyboard, error = error, enabled = enabled, placeholder = placeholder,
        modifier = modifier.onFocusChanged { st -> if (focused && !st.isFocused) text = display; focused = st.isFocused },
    )
}

/** how many of something, kept out of the string templates */
internal fun d1(x: Double): String = fmtScore(x)

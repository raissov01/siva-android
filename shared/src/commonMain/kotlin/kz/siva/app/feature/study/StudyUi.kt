package kz.siva.app.feature.study

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kz.siva.app.core.Lang
import kz.siva.app.core.tr
import kz.siva.app.ui.components.LinkButton
import kz.siva.app.ui.theme.Siva

/** «1 карточка» / «2 карточки» / «5 карточек»: the Russian plural the site's plural() gives */
internal fun ruPlural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100
    val b = n % 10
    return when {
        a in 11..14 -> many
        b == 1 -> one
        b in 2..4 -> few
        else -> many
    }
}

internal fun cardsText(n: Int, lang: Lang): String = when (lang) {
    Lang.KK -> "$n карточка"
    Lang.RU -> "$n ${ruPlural(n, "карточка", "карточки", "карточек")}"
    Lang.EN -> if (n == 1) "1 card" else "$n cards"
}

/** «бүгін» / «3 күн»: the gap under a grade button */
internal fun daysText(n: Int, lang: Lang): String = when {
    n == 0 -> lang.t("бүгін", "сегодня", "today")
    lang == Lang.KK -> "$n күн"
    lang == Lang.RU -> "$n ${ruPlural(n, "день", "дня", "дней")}"
    else -> if (n == 1) "1 day" else "$n days"
}

/** a flat progress bar: a solid track and a solid fill */
@Composable
internal fun FlatMeter(fraction: Float, modifier: Modifier = Modifier) {
    val c = Siva.c
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(c.surface2)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(c.primary))
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Siva.c.muted, modifier = modifier)
}

@Composable
internal fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Siva.c.muted, modifier = modifier)
}

/** «Жою керек пе?»: a yes/no question */
@Composable
internal fun ConfirmDialog(message: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    val c = Siva.c
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        text = { Text(message, color = c.text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { LinkButton(tr("Жою", "Удалить", "Delete"), onYes, color = c.danger) },
        dismissButton = { LinkButton(tr("Бас тарту", "Отмена", "Cancel"), onDismiss) },
    )
}

package kz.siva.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kz.siva.app.core.tr
import kz.siva.app.ui.icons.SivaIcons
import kz.siva.app.ui.theme.Radii
import kz.siva.app.ui.theme.Siva

/** a web icon by its name in lib/icons.ts */
fun iconOf(name: String): ImageVector = SivaIcons.all[name]?.invoke() ?: SivaIcons.Bell

@Composable
fun SIcon(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Siva.c.text, size: Dp = 22.dp, contentDescription: String? = null) {
    Icon(icon, contentDescription, modifier.size(size), tint = tint)
}

/** a flat card: surface, 1px line, radius 14 */
@Composable
fun SCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, fill: Color = Siva.c.surface, border: Color = Siva.c.line,
          padding: PaddingValues = PaddingValues(14.dp), content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Radii.r)
    Column(
        modifier
            .clip(shape)
            .background(fill)
            .border(1.dp, border, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

enum class BtnKind { Primary, Secondary, Ghost, Danger }

@Composable
fun SButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: BtnKind = BtnKind.Primary, icon: ImageVector? = null,
            enabled: Boolean = true, loading: Boolean = false) {
    val c = Siva.c
    val (bg, fg, line) = when (kind) {
        BtnKind.Primary -> Triple(c.primary, c.onPrimary, c.primary)
        BtnKind.Secondary -> Triple(c.primarySoft, c.primary, c.primarySoft)
        BtnKind.Ghost -> Triple(Color.Transparent, c.text, c.line)
        BtnKind.Danger -> Triple(c.dangerSoft, c.danger, c.dangerSoft)
    }
    val shape = RoundedCornerShape(Radii.sm + 2.dp)
    val on = enabled && !loading
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (on) bg else bg.copy(alpha = if (kind == BtnKind.Ghost) 0f else 0.45f))
            .border(1.dp, if (on) line else line.copy(alpha = 0.45f), shape)
            .clickable(enabled = on, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = fg, strokeWidth = 2.dp)
        else if (icon != null) SIcon(icon, tint = fg, size = 18.dp)
        if (loading || icon != null) Spacer(Modifier.width(8.dp))
        Text(text, color = if (on) fg else fg.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Siva.c.primary) {
    Text(text, color = color, style = MaterialTheme.typography.labelLarge,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp))
}

/** a filter / tab pill */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.pill)
    Row(
        modifier
            .heightIn(min = 38.dp)
            .clip(shape)
            .background(if (selected) c.text else c.surface)
            .border(1.dp, if (selected) c.text else c.line, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { SIcon(icon, tint = if (selected) c.surface else c.muted, size = 16.dp); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (selected) c.surface else c.text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** a small pill tag (tone: 0 violet, 1 rose, 2 mint, 3 peach, 4 sky; -1 = outline) */
@Composable
fun Tag(text: String, tone: Int = -1, modifier: Modifier = Modifier) {
    val c = Siva.c
    val shape = RoundedCornerShape(Radii.pill)
    val m = if (tone >= 0) modifier.clip(shape).background(c.pale[tone % 5]) else modifier.clip(shape).border(1.dp, c.line, shape)
    Text(text, color = if (tone >= 0) c.ink[tone % 5] else c.muted, style = MaterialTheme.typography.labelSmall,
        modifier = m.padding(horizontal = 9.dp, vertical = 3.dp), maxLines = 1)
}

/** the pastel square an icon sits on in rows and tiles */
@Composable
fun IconTile(icon: ImageVector, tone: Int, size: Dp = 40.dp) {
    val c = Siva.c
    Box(Modifier.size(size).clip(RoundedCornerShape(Radii.sm)).background(c.pale[tone % 5]), contentAlignment = Alignment.Center) {
        SIcon(icon, tint = c.ink[tone % 5], size = size * 0.5f)
    }
}

/** the web's .row: icon tile, title, sub, chevron */
@Composable
fun RowItem(title: String, modifier: Modifier = Modifier, sub: String? = null, icon: ImageVector? = null, tone: Int = 0,
            onClick: (() -> Unit)? = null, trailing: (@Composable RowScope.() -> Unit)? = null, titleWeight: FontWeight = FontWeight.SemiBold) {
    val c = Siva.c
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radii.r))
            .background(c.surface)
            .border(1.dp, c.line, RoundedCornerShape(Radii.r))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { IconTile(icon, tone); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = titleWeight), color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        else if (onClick != null) SIcon(SivaIcons.Chev, tint = c.muted, size = 18.dp)
    }
}

@Composable
fun SectionHead(title: String, modifier: Modifier = Modifier, more: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Siva.c.text, modifier = Modifier.weight(1f))
        more?.invoke()
    }
}

@Composable
fun Empty(icon: ImageVector, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val c = Siva.c
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.r)).border(1.dp, c.line, RoundedCornerShape(Radii.r)).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(c.surface2), contentAlignment = Alignment.Center) { SIcon(icon, tint = c.muted) }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, danger: Boolean = false, icon: ImageVector = if (danger) SivaIcons.Feedback else SivaIcons.Bell) {
    val c = Siva.c
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radii.sm)).background(if (danger) c.dangerSoft else c.surface2).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SIcon(icon, tint = if (danger) c.danger else c.muted, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Text(text, color = if (danger) c.danger else c.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Siva.c.primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val c = Siva.c
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { SIcon(SivaIcons.Back, contentDescription = tr("Артқа", "Назад", "Back")) }
            else Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 1.dp).background(c.line))
    }
}

@Composable
fun SField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, singleLine: Boolean = true,
           keyboard: KeyboardType = KeyboardType.Text, visual: VisualTransformation = VisualTransformation.None, error: String? = null,
           minLines: Int = 1, trailing: (@Composable () -> Unit)? = null, placeholder: String? = null, enabled: Boolean = true) {
    val c = Siva.c
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier.fillMaxWidth(), label = if (label.isEmpty()) null else ({ Text(label) }),
        singleLine = singleLine, minLines = minLines, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = visual, isError = error != null, trailingIcon = trailing, enabled = enabled,
        placeholder = placeholder?.let { { Text(it, color = c.muted) } },
        supportingText = error?.let { { Text(it, color = c.danger) } },
        shape = RoundedCornerShape(Radii.sm),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.primary, unfocusedBorderColor = c.lineStrong, focusedLabelColor = c.primary,
            unfocusedLabelColor = c.muted, cursorColor = c.primary, focusedContainerColor = c.surface, unfocusedContainerColor = c.surface,
        ),
        textStyle = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
fun Divider1() { Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(Siva.c.line)) }

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.border(BorderStroke(1.dp, Siva.c.line), RoundedCornerShape(Radii.r)))

/** 'HH:MM' input: digits only, the colon added while typing, the cursor kept at the end */
@Composable
fun HmField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null, placeholder: String? = null) {
    val c = Siva.c
    var tfv by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
    if (tfv.text != value) tfv = androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
    OutlinedTextField(
        value = tfv,
        onValueChange = { v ->
            val d = v.text.filter { it.isDigit() }.take(4)
            val f = if (d.length <= 2) d else d.substring(0, 2) + ":" + d.substring(2)
            tfv = androidx.compose.ui.text.input.TextFieldValue(f, androidx.compose.ui.text.TextRange(f.length))
            onChange(f)
        },
        modifier = modifier, label = { Text(label) }, singleLine = true, isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        placeholder = placeholder?.let { { Text(it, color = c.muted) } },
        supportingText = error?.let { { Text(it, color = c.danger) } },
        shape = RoundedCornerShape(Radii.sm),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.primary, unfocusedBorderColor = c.lineStrong, focusedLabelColor = c.primary,
            unfocusedLabelColor = c.muted, cursorColor = c.primary, focusedContainerColor = c.surface, unfocusedContainerColor = c.surface),
        textStyle = MaterialTheme.typography.bodyLarge,
    )
}

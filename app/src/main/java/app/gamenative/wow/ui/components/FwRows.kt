package app.gamenative.wow.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.wow.ui.theme.Fw

/** Whether rows show their `tip`. The tips button of Settings turns it on. */
val LocalTips = compositionLocalOf { false }

/** Whether this is inside an [FwGroup], which draws the card for its rows. */
private val LocalGrouped = compositionLocalOf { false }

private val Inset = 14.dp

/**
 * Related rows in one card, with a line between them. Every child is one row: put what belongs together, like a row and its
 * warning, in a Column. A child of no height gets no line. When the card is taller than its rows, they share the rest.
 */
@Composable
fun FwGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var lines by remember { mutableStateOf(emptyList<Int>()) }
    val look = modifier.fillMaxWidth().fwCard().drawBehind {
        val inset = Inset.toPx()
        lines.forEach { drawLine(Fw.Rule, Offset(inset, it.toFloat()), Offset(size.width - inset, it.toFloat()), 1.dp.toPx()) }
    }
    CompositionLocalProvider(LocalGrouped provides true) {
        Layout(content, look) { measurables, constraints ->
            val width = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
            val natural = if (constraints.minHeight > 0) measurables.map { it.maxIntrinsicHeight(constraints.maxWidth) } else emptyList()
            val spare = (constraints.minHeight - natural.sum()).coerceAtLeast(0) / measurables.size.coerceAtLeast(1)
            val rows = measurables.mapIndexed { index, row -> row.measure(natural.getOrNull(index)?.takeIf { it > 0 && spare > 0 }?.let { width.copy(minHeight = it + spare) } ?: width) }
            layout(rows.maxOfOrNull { it.width } ?: constraints.minWidth, rows.sumOf { it.height }.coerceAtLeast(constraints.minHeight)) {
                var top = 0
                val tops = mutableListOf<Int>()
                rows.forEach { row ->
                    if (top > 0 && row.height > 0) tops += top
                    row.place(0, top)
                    top += row.height
                }
                lines = tops
            }
        }
    }
}

private enum class RowLook { CARD, LINE, GROUPED, BARE }

/**
 * One row: icon, title, what is set there, and [trailing]. In an [FwGroup] it is a row of that card; outside one, [card] gives it
 * its own, and without that it has a line under it.
 */
@Composable
fun FwSettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    /** One short line under the title, shown while [LocalTips] is on. The row keeps its place for it. */
    tip: String? = null,
    icon: ImageVector? = null,
    card: Boolean = false,
    /** What is set, at the end of the line, or under the title when both don't fit on one. */
    value: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val look = if (LocalGrouped.current) RowLook.GROUPED else if (card) RowLook.CARD else RowLook.LINE
    RowFrame(look, title, modifier, subtitle, enabled, onClick, tip, icon, value, trailing)
}

@Composable
private fun RowFrame(
    look: RowLook,
    title: String,
    modifier: Modifier,
    subtitle: String?,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    tip: String?,
    icon: ImageVector?,
    value: String?,
    trailing: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val lined = look == RowLook.LINE
    val activate = if (onClick == null) {
        Modifier
    } else {
        Modifier
            .fwFocus(interaction, Fw.CardShape, lift = false)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, role = if (lined) null else Role.Button, onClick = onClick)
    }
    val surface = when (look) {
        RowLook.CARD -> Modifier.fwCard()
        RowLook.LINE -> Modifier.drawBehind {
            val stroke = 1.dp.toPx()
            val y = size.height - stroke / 2f
            drawLine(Fw.Rule, Offset(0f, y), Offset(size.width, y), stroke)
        }
        else -> Modifier
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .then(surface)
            .then(activate)
            .then(if (look == RowLook.CARD || look == RowLook.GROUPED) Modifier.padding(horizontal = Inset) else if (lined) Modifier.padding(vertical = 8.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RowLabel(title, Modifier.weight(1f), subtitle, tip, icon, value)
        trailing()
    }
}

/** The icon and texts of a row. Only the texts are padded, so a 48 dp switch fits a 48 dp row. */
@Composable
private fun RowLabel(title: String, modifier: Modifier, subtitle: String? = null, tip: String? = null, icon: ImageVector? = null, value: String? = null) = Row(
    modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    icon?.let { Icon(it, contentDescription = null, tint = Fw.Ash, modifier = Modifier.size(20.dp)) }
    RowText(title, subtitle, tip, value, Modifier.weight(1f).padding(vertical = 5.dp))
}

/**
 * The title with its value beside it, or under it when both don't fit on one line. The tip always takes its height, so turning
 * tips on moves no row; without tips the rest is centred in it.
 */
@Composable
private fun RowText(title: String, subtitle: String?, tip: String?, value: String?, modifier: Modifier) {
    val tips = LocalTips.current
    val text = @Composable { it: String?, tail: Modifier, lines: Int -> if (it != null) Text(it, style = Fw.Data, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = tail) }
    Layout(
        contents = listOf(
            { Text(title, style = Fw.RowTitle) },
            { text(subtitle, Modifier, Int.MAX_VALUE) },
            { if (value != null) Text(value, style = Fw.Data.copy(fontSize = 12.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            { text(tip, if (tips) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}, 1) },
        ),
        modifier = modifier,
    ) { (titles, subtitles, values, hints), constraints ->
        val gap = 12.dp.roundToPx()
        val room = constraints.maxWidth
        val loose = Constraints(maxWidth = room)
        val valueWidth = values.firstOrNull()?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        val beside = values.isNotEmpty() && (!constraints.hasBoundedWidth || titles.first().maxIntrinsicWidth(Constraints.Infinity) + gap + valueWidth <= room)
        val end = values.firstOrNull()?.measure(loose)
        val texts = if (beside && constraints.hasBoundedWidth) Constraints(maxWidth = room - gap - valueWidth) else loose
        val head = (titles + subtitles).map { it.measure(texts) } + listOfNotNull(end.takeUnless { beside })
        val hint = hints.firstOrNull()?.measure(texts)
        val headHeight = head.sumOf { it.height }
        val height = headHeight + (hint?.height ?: 0)
        val natural = (head + listOfNotNull(hint)).maxOf { it.width } + if (beside) gap + valueWidth else 0
        layout(if (constraints.hasBoundedWidth) room else natural, height) {
            var top = if (tips) 0 else (height - headHeight) / 2
            head.forEach {
                it.placeRelative(0, top)
                top += it.height
            }
            hint?.placeRelative(0, headHeight)
            if (beside && end != null) end.placeRelative((if (constraints.hasBoundedWidth) room else natural) - end.width, (height - end.height) / 2)
        }
    }
}

/** A row that opens a page, with what is set there now. */
@Composable
fun FwNavRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, tip: String? = null, icon: ImageVector? = null, enabled: Boolean = true) =
    FwSettingRow(title, modifier, enabled = enabled, onClick = onClick, tip = tip, icon = icon, card = true, value = value) { FwChevron() }

/** The sign at the end of a row that opens something. [icon] can be [FwIcons.External] for a link out of the app. */
@Composable
fun FwChevron(icon: ImageVector = FwIcons.Next) = Icon(
    icon,
    contentDescription = null,
    tint = Fw.Muted,
    // The arrow has room of its own on both sides, which would add to the row's.
    modifier = Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val (start, end) = if (icon == FwIcons.Next) 6.dp.roundToPx() to 4.dp.roundToPx() else 0 to 0
        layout(placeable.width - start - end, placeable.height) { placeable.placeRelative(-start, 0) }
    }.size(20.dp),
)

/** A row that is one switch: one stop for a controller, and its title is what a screen reader says. Without a [card], for a dialog. */
@Composable
fun FwSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    tip: String? = null,
    enabled: Boolean = true,
    subtitle: String? = null,
    icon: ImageVector? = null,
    card: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val look = if (LocalGrouped.current) RowLook.GROUPED else if (card) RowLook.CARD else RowLook.BARE
    val toggle = modifier
        .fwFocus(interaction, Fw.CardShape, lift = false)
        .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    RowFrame(look, title, toggle, subtitle, enabled, null, tip, icon, null) {
        // What is drawn is narrower than its target; its edge lines up with the row's.
        FwSwitch(checked, onCheckedChange, Modifier.offset(x = 4.dp).focusProperties { canFocus = false }.clearAndSetSemantics {}, enabled = enabled)
    }
}

/**
 * A row with its choices beside the title, or under it when a choice would be narrower than 48 dp. A [selected] of -1 picks none.
 * The choices of rows under each other start at the same place.
 */
@Composable
fun FwChoiceRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, tip: String? = null, icon: ImageVector? = null, enabled: Boolean = true) {
    val look = modifier.fillMaxWidth().then(if (enabled) Modifier else Modifier.alpha(0.4f)).then(if (LocalGrouped.current) Modifier else Modifier.fwCard()).padding(horizontal = Inset)
    Layout(
        contents = listOf(
            { RowLabel(title, Modifier.heightIn(min = 40.dp), tip = tip, icon = icon) },
            { FwSegmented(options, selected, onSelect, track = false, enabled = enabled) },
        ),
        modifier = look,
    ) { (labels, choices), constraints ->
        val gap = 12.dp.roundToPx()
        val room = constraints.maxWidth
        val label = labels.first()
        val least = maxOf(label.maxIntrinsicWidth(Constraints.Infinity), if (icon != null) 184.dp.roundToPx() else 152.dp.roundToPx())
        val beside = room - least - gap >= options.size * 48.dp.roundToPx()
        val head = label.measure(Constraints.fixedWidth(if (beside) least else room))
        val cells = choices.first().measure(Constraints.fixedWidth(if (beside) room - least - gap else room))
        val height = if (beside) maxOf(head.height, cells.height) else head.height + cells.height
        layout(room, maxOf(height, constraints.minHeight)) {
            val top = (maxOf(height, constraints.minHeight) - height) / 2
            head.placeRelative(0, if (beside) top + (height - head.height) / 2 else top)
            if (beside) cells.placeRelative(least + gap, top + (height - cells.height) / 2) else cells.placeRelative(0, top + head.height)
        }
    }
}

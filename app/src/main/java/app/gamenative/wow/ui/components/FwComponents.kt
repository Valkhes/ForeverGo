package app.gamenative.wow.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key as groupKey
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import kotlin.math.ceil
import kotlin.math.roundToInt

private val RowShape = RoundedCornerShape(6.dp)
private val SoftIvory = Color(0xFFE6DCCB)

/**
 * Focus ring for a controller: 2.dp [ringColor], drawn 3.dp outside [shape].
 * [lift] stays for existing callers; the ring no longer scales the control.
 */
@Composable
fun Modifier.fwFocus(
    interaction: MutableInteractionSource,
    shape: Shape,
    lift: Boolean = true,
    ringColor: Color = Fw.Link,
): Modifier {
    val focused by interaction.collectIsFocusedAsState()
    return drawBehind {
        if (!focused || size.minDimension <= 0f) return@drawBehind
        drawFocusRing(shape, ringColor)
    }
}

enum class FwButtonKind { Primary, Ghost, Danger }

private val ButtonShape = RoundedCornerShape(10.dp)

@Composable
fun FwButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: FwButtonKind = FwButtonKind.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (!enabled) Fw.Disabled else when (kind) {
        FwButtonKind.Primary -> Fw.OnAction
        FwButtonKind.Ghost -> Fw.Bone
        FwButtonKind.Danger -> Fw.Danger
    }
    val bg = when {
        !enabled -> Fw.Raised
        kind == FwButtonKind.Primary -> Fw.Action
        else -> Color.Transparent
    }
    val border = when {
        !enabled || kind == FwButtonKind.Primary -> null
        kind == FwButtonKind.Ghost -> Fw.Control
        else -> Color(0xFF5A2A2C)
    }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .fwFocus(interaction, ButtonShape, lift = false)
            .background(bg, ButtonShape)
            .then(if (border != null) Modifier.border(1.dp, border, ButtonShape) else Modifier)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = Fw.Heading.copy(fontSize = 14.sp, color = fg), maxLines = 1)
            icon?.let { Icon(it, contentDescription = null, tint = fg, modifier = Modifier.height(16.dp)) }
        }
    }
}

/** A quiet text link for a side path, focusable like the buttons so a controller reaches it. */
@Composable
fun FwLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Fw.Secondary.copy(color = Fw.Link))
    }
}

/** A pill toggle. The current choice uses the selected fill. */
@Composable
fun FwChip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .fwFocus(interaction, Fw.Pill, lift = false)
            .background(if (on) Fw.Selected else Fw.Raised, Fw.Pill)
            .border(1.dp, if (on) Fw.Accent else Color(0xFF2E4351), Fw.Pill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Fw.Text.copy(fontSize = 13.sp, fontWeight = FontWeight(500), color = Fw.Bone), maxLines = 1)
    }
}

/** A selectable list row. Selection uses the accent border; focus uses the link ring. */
@Composable
fun FwRow(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    /** A lower row, for two short lines where height is scarce. */
    compact: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (focused && onFocus != null) onFocus()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 44.dp else 48.dp)
            .fwFocus(interaction, RowShape, lift = false)
            .background(if (selected) Fw.Selected else Fw.Stone, RowShape)
            .then(if (selected) Modifier.border(1.dp, Fw.Accent, RowShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = if (compact) 3.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun FwTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val back = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .fwFocus(back, Fw.Shape, lift = false)
                    .clickable(interactionSource = back, indication = null, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.fw_back),
                    tint = SoftIvory,
                )
            }
            Text(
                title,
                style = Fw.Title.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
    }
}

/** A thin rounded progress bar; indeterminate when [fraction] is null. */
@Composable
fun FwProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val track = Color(0xFF263845)
    val bar = modifier.fillMaxWidth().height(4.dp).clip(Fw.Pill)
    if (fraction == null) {
        LinearProgressIndicator(bar, color = Fw.Accent, trackColor = track)
    } else {
        Box(bar.background(track)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(Fw.Accent))
        }
    }
}

/** How far [drawFocusRing] reaches outside its element. */
private val FocusRingReach = 4.dp
private val DialogFade = 16.dp

/**
 * A dialog's message and extra content: scrolls when a short landscape screen can't hold it, with a bar at the side
 * and a fade at an edge with more behind it. [extra][FwDialog] must not bring its own vertical scroll.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FwDialogScroll(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val margin = with(LocalDensity.current) { (DialogFade + FocusRingReach).toPx() }
    // Focus and bringIntoView stop short of the fade.
    val intoView = remember(margin) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                if (size + 2 * margin > containerSize) super.calculateScrollDistance(offset, size, containerSize)
                else super.calculateScrollDistance(offset - margin, size + 2 * margin, containerSize)
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides intoView) {
        Column(
            Modifier
                // The scroll clips, so it gets room for the focus ring of its first and last element without moving anything.
                .layout { measurable, constraints ->
                    val reach = FocusRingReach.roundToPx()
                    val placeable = measurable.measure(constraints.offset(vertical = 2 * reach))
                    layout(placeable.width, (placeable.height - 2 * reach).coerceAtLeast(0)) { placeable.place(0, -reach) }
                }
                .drawWithContent {
                    drawContent()
                    val fade = DialogFade.toPx()
                    if (scroll.canScrollBackward) drawRect(Brush.verticalGradient(listOf(Fw.Dialog, Color.Transparent), endY = fade), size = size.copy(height = fade))
                    if (scroll.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Fw.Dialog), startY = size.height - fade), Offset(0f, size.height - fade))
                    // In the dialog's side padding: a fade alone doesn't show when it falls between two rows.
                    if (scroll.maxValue > 0) {
                        val thumb = size.height * size.height / (size.height + scroll.maxValue)
                        val top = (size.height - thumb) * scroll.value / scroll.maxValue
                        drawRoundRect(Fw.Control, Offset(size.width + 10.dp.toPx(), top), Size(3.dp.toPx(), thumb), CornerRadius(1.5.dp.toPx()))
                    }
                }
                .verticalScroll(scroll)
                .padding(vertical = FocusRingReach),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun FwDialog(
    title: String,
    /** Null leaves it out, with no gap. */
    message: String?,
    /** Null leaves the button out. */
    confirm: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** The second button's label; null leaves it out. */
    dismiss: String? = stringResource(R.string.fw_cancel),
    /** What the second button does when that isn't the same as closing the dialog. */
    onDismissButton: () -> Unit = onDismiss,
    /** Confirm uses [Fw.DangerFill] when the action destroys something. */
    destructive: Boolean = false,
    /** Takes the full 420 dp on a phone too, where Android's own dialog width is about 320. */
    wide: Boolean = false,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = Fw.Title.copy(fontSize = 17.sp, lineHeight = 22.sp)) },
        text = {
            FwDialogScroll {
                message?.let { Text(it, style = Fw.Secondary.copy(fontSize = 13.sp, lineHeight = 19.sp)) }
                extra()
            }
        },
        confirmButton = {
            if (confirm == null) Unit else if (destructive) FwDangerConfirm(confirm, onConfirm) else FwButton(confirm, onConfirm)
        },
        dismissButton = dismiss?.let { label -> { FwQuietButton(label, onDismissButton) } },
        modifier = (if (wide) Modifier.padding(horizontal = 24.dp) else Modifier).widthIn(max = 420.dp).topStroke(Fw.DialogLine, Fw.SheetShape),
        properties = DialogProperties(usePlatformDefaultWidth = !wide),
        containerColor = Fw.Dialog,
        shape = Fw.SheetShape,
        // Tonal elevation would mix Action into the flat dialog color.
        tonalElevation = 0.dp,
    )
}

@Composable
fun FwSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val at by animateFloatAsState(if (checked) 1f else 0f, label = "switch")
    Box(
        modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = onCheckedChange,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(48.dp, 28.dp)
                .fwFocus(interaction, Fw.Pill, lift = false)
                .then(if (checked) Modifier.background(Fw.Switch, Fw.Pill) else Modifier.border(2.dp, Fw.SwitchOff, Fw.Pill)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .offset(x = lerp(6.dp, 24.dp, at))
                    .size(lerp(16.dp, 20.dp, at))
                    .background(if (checked) Fw.SwitchThumb else Fw.SwitchOffThumb, CircleShape),
            )
        }
    }
}

/** A box and its label, both tappable. The box lines up with the icons of the Quick Menu's rows. */
@Composable
fun FwCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, maxLines: Int = 1) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .toggleable(value = checked, role = Role.Checkbox, interactionSource = interaction, indication = null, onValueChange = onCheckedChange)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(20.dp)
                .background(if (checked) Fw.Action else Color.Transparent, Fw.Shape)
                .border(1.5.dp, if (checked) Fw.Bone else Fw.Ash, Fw.Shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = Fw.OnAction, modifier = Modifier.size(16.dp))
        }

        Text(label, style = Fw.Text.copy(fontWeight = FontWeight(500)), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Text from the size of [style] down to 10.5 sp before a line ellipsises or a word breaks in two. Larger phone text may shrink on
 * to what 10.5 sp is at the normal size: a narrow control can't grow with it. Measured and drawn here, because BasicText only
 * sizes its text itself from Compose foundation 1.8, and the release build has 1.7.
 */
@Composable
fun ShrinkText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1) {
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val policy = remember(measurer, text, style, maxLines, fontScale) {
        object : MeasurePolicy {
            private fun at(size: Float, constraints: Constraints) = measurer.measure(text, style.copy(fontSize = size.sp), TextOverflow.Ellipsis, maxLines = maxLines, constraints = constraints)

            private fun fit(constraints: Constraints): TextLayoutResult {
                val smallest = minOf(10.5f, 10.5f / fontScale)
                val sizes = generateSequence(style.fontSize.value) { it - 0.5f }.takeWhile { it > smallest } + smallest
                val whole = sizes.map { at(it, constraints) }.firstOrNull { layout ->
                    !layout.hasVisualOverflow && (0 until layout.lineCount - 1).none { text[layout.getLineEnd(it) - 1].isLetterOrDigit() }
                }
                return whole ?: at(smallest, constraints)
            }

            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val fitted = fit(constraints)
                shown = fitted
                return layout(fitted.size.width, fitted.size.height) {}
            }

            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ceil(at(style.fontSize.value, Constraints()).multiParagraph.minIntrinsicWidth).toInt()

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = ceil(at(style.fontSize.value, Constraints()).multiParagraph.maxIntrinsicWidth).toInt()

            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = fit(Constraints(maxWidth = width)).size.height

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = minIntrinsicHeight(measurables, width)
        }
    }
    val semantics = Modifier.semantics {
        this.text = AnnotatedString(text)
        getTextLayoutResult { results -> shown?.let(results::add) ?: false }
    }
    Layout(modifier.then(semantics).drawBehind { shown?.let { drawText(it) } }, policy)
}

/**
 * One choice of a few. A [selected] of -1 picks none. Without [track] it draws no background, for use inside a card. The cells
 * are equally wide until a label would be cut; then each gets its share by the length of its label.
 */
@Composable
fun FwSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, track: Boolean = true) {
    val cells = @Composable {
        options.forEachIndexed { index, option ->
            groupKey(index) {
                val interaction = remember { MutableInteractionSource() }
                val on = index == selected
                // The cell takes the touch over the full height; its fill leaves 3 dp of the track.
                Box(
                    Modifier
                        .height(44.dp)
                        .selectable(selected = on, interactionSource = interaction, indication = null, role = Role.RadioButton) { onSelect(index) }
                        .padding(vertical = 3.dp)
                        .fwFocus(interaction, Fw.CardShape, lift = false)
                        .background(if (on) Fw.Brass else Color.Transparent, Fw.CardShape)
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ShrinkText(option, Fw.Heading.copy(fontSize = 13.sp, lineHeight = 16.sp, color = if (on) Fw.BrassInk else Fw.Bone))
                }
            }
        }
    }
    Layout(cells, modifier.selectableGroup().background(if (track) Fw.Raised else Color.Transparent, RoundedCornerShape(10.dp)).padding(horizontal = 3.dp)) { measurables, constraints ->
        val needed = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val total = needed.sum()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else total
        val padding = 4.dp.roundToPx()
        val even = needed.all { (it - padding) * 10.5f / 13f + padding <= width / measurables.size }
        val ends = needed.indices.map { index -> if (even) width * (index + 1) / needed.size else width * needed.take(index + 1).sum() / total }
        val starts = listOf(0) + ends.dropLast(1)
        val placeables = measurables.mapIndexed { index, cell -> cell.measure(Constraints.fixedWidth(ends[index] - starts[index])) }
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) { placeables.forEachIndexed { index, cell -> cell.placeRelative(starts[index], 0) } }
    }
}

/** The name under an icon: a second line for a second word, and smaller before a word is cut. */
@Composable
fun FwIconLabel(text: String, color: Color) = ShrinkText(
    text,
    style = Fw.Heading.copy(fontSize = 12.sp, lineHeight = 14.sp, color = color, textAlign = TextAlign.Center),
    maxLines = if (' ' in text) 2 else 1,
)

/** A square of a quick grid. [on] makes it a switch; null makes it a button. It grows with larger text. */
@Composable
fun FwTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean? = null, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (on == true) Fw.BrassInk else Fw.Bone
    val activate = if (on == null) {
        Modifier.clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch, interactionSource = interaction, indication = null) { onClick() }
    }
    Column(
        modifier
            .heightIn(min = 62.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .fwFocus(interaction, Fw.RowShape, lift = false)
            .background(if (on == true) Fw.Brass else Fw.Stone2, Fw.RowShape)
            .then(activate)
            .padding(horizontal = 3.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        FwIconLabel(label, ink)
    }
}

/**
 * One card of a choice; put the cards in a `selectableGroup()`. The low card has its text at the start and a check in place of
 * [icon] when picked. The [tall] one is centred, keeps its [icon] above the title and has no room for a [tag].
 */
@Composable
fun FwPickCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    icon: ImageVector? = null,
    line: String? = null,
    tall: Boolean = false,
    titleSize: TextUnit = 14.sp,
) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (selected) Fw.BrassInk else Fw.Bone
    val titleStyle = Fw.Heading.copy(fontSize = titleSize, lineHeight = titleSize * 1.3f, color = ink)
    val small = Fw.Heading.copy(fontSize = 12.sp, lineHeight = 16.sp, color = ink)
    val card = modifier
        .heightIn(min = if (tall) 56.dp else 48.dp)
        .fwFocus(interaction, Fw.RowShape, lift = false)
        .background(if (selected) Fw.Brass else Fw.Dialog, Fw.RowShape)
        .selectable(selected = selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = if (tall) 4.dp else 12.dp, vertical = 4.dp)
    if (tall) {
        Column(card, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            icon?.let { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.padding(bottom = 4.dp).size(26.dp)) }
            ShrinkText(title, titleStyle)
            line?.let { Text(it, style = small, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        return
    }
    val sign = if (selected) FwIcons.Check else icon
    Row(card, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sign?.let { Icon(it, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            line?.let { Text(it, style = if (selected) small else small.copy(color = Fw.Ash), maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        tag?.let { Text(it, style = small, maxLines = 1) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FwSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    valueLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val snap = { raw: Float ->
        val stepped = if (step > 0f) (raw / step).roundToInt() * step else raw
        stepped.coerceIn(range.start, range.endInclusive)
    }
    val steps = if (step > 0f) ((range.endInclusive - range.start) / step).roundToInt() - 1 else 0
    val interaction = remember { MutableInteractionSource() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Slider(
            value = snap(value),
            onValueChange = { onChange(snap(it)) },
            modifier = Modifier
                .weight(1f)
                .fwFocus(interaction, Fw.Pill, lift = false)
                .onPreviewKeyEvent { event ->
                    if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val delta = when (event.key) {
                        Key.DirectionLeft -> -step
                        Key.DirectionRight -> step
                        else -> return@onPreviewKeyEvent false
                    }
                    onChange(snap(value + delta))
                    true
                },
            enabled = enabled,
            valueRange = range,
            steps = steps.coerceAtLeast(0),
            interactionSource = interaction,
            // 44 high: the slider takes touches over the height of its parts.
            thumb = {
                Box(Modifier.size(24.dp, 44.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(24.dp).background(if (enabled) Fw.Bone else Fw.Disabled, CircleShape))
                }
            },
            track = { state ->
                val at = (state.value - range.start) / (range.endInclusive - range.start)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(Fw.Pill).background(Fw.Control)) {
                    if (enabled) Box(Modifier.fillMaxWidth(at.coerceIn(0f, 1f)).fillMaxHeight().background(Fw.Brass))
                }
            },
        )
        Text(
            valueLabel,
            style = Fw.Data,
            modifier = Modifier.width(48.dp),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class FwTone { Ok, Warn, Neutral }

@Composable
fun FwStatusPill(text: String, tone: FwTone, modifier: Modifier = Modifier) {
    val dot = when (tone) {
        FwTone.Ok -> Fw.Ok
        FwTone.Warn -> Fw.Warn
        FwTone.Neutral -> Fw.Muted
    }
    Row(
        modifier
            .heightIn(min = 26.dp)
            .clip(Fw.Pill)
            .background(Fw.Ground.copy(alpha = 0.82f))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        Text(text, style = Fw.Data.copy(color = SoftIvory, fontWeight = FontWeight(600)), textAlign = TextAlign.End)
    }
}

@Composable
fun FwBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.height(16.dp).widthIn(min = 16.dp).background(Fw.Accent, Fw.Pill).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = Fw.Label.copy(color = Fw.Ground, fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 0.sp),
            maxLines = 1,
        )
    }
}

/** Whether rows show their `tip`. The "?" of Settings turns it on. */
val LocalTips = compositionLocalOf { false }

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
    /** A filled card instead of a line under the row. */
    card: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val click = onClick
    val activate = if (click == null) {
        Modifier
    } else {
        Modifier
            .fwFocus(interaction, if (card) Fw.RowShape else Fw.Shape, lift = false)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, role = if (card) Role.Button else null) { click() }
    }
    val look = if (card) {
        Modifier.background(Fw.Dialog, Fw.RowShape)
    } else {
        Modifier.drawBehind {
            val stroke = 1.dp.toPx()
            val y = size.height - stroke / 2f
            drawLine(Fw.Rule, Offset(0f, y), Offset(size.width, y), stroke)
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .then(look)
            .then(activate)
            .then(if (card) Modifier.padding(horizontal = 12.dp) else Modifier.padding(vertical = 8.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(22.dp)) }
        // In a card only the text is padded, so a 48 dp switch fits a 48 dp row.
        SettingText(title, subtitle, tip, card, Modifier.weight(1f).then(if (card) Modifier.padding(vertical = 4.dp) else Modifier))
        trailing()
    }
}

private val CardTitle = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp)

/** The title over its tip. The tip always takes its height, so turning tips on moves no row; without tips the title is centred in it. */
@Composable
private fun SettingText(title: String, subtitle: String?, tip: String?, card: Boolean, modifier: Modifier) {
    val tips = LocalTips.current
    Layout(
        content = {
            Column {
                Text(title, style = if (card) CardTitle else Fw.Text.copy(fontWeight = FontWeight(500)))
                if (subtitle != null) Text(subtitle, style = Fw.Secondary)
            }
            if (tip != null) {
                Text(
                    tip,
                    style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (tips) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
                )
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val lines = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val height = lines.sumOf { it.height }
        layout(lines.maxOf { it.width }.coerceAtLeast(constraints.minWidth), height) {
            val head = lines.first()
            head.place(0, if (tips) 0 else (height - head.height) / 2)
            lines.getOrNull(1)?.place(0, head.height)
        }
    }
}

/** A row that opens a page, with what is set there now. The title takes its line first, and the value ends in what is left. */
@Composable
fun FwNavRow(title: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: String? = null, tip: String? = null, icon: ImageVector? = null) {
    FwSettingRow(title, modifier, onClick = onClick, tip = tip, icon = icon, card = true) {
        value?.let {
            val measurer = rememberTextMeasurer()
            Text(
                it,
                style = Fw.Data.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(600)),
                modifier = Modifier.layout { measurable, constraints ->
                    // The row measures its value before its title. After the value come the sign and, with the title's, two gaps.
                    val room = constraints.maxWidth - measurer.measure(title, CardTitle, maxLines = 1).size.width - (2 * 12 + 18).dp.roundToPx()
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = room.coerceIn(0, 160.dp.roundToPx())))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(FwIcons.Next, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(18.dp))
    }
}

data class FwRailItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val badge: String? = null,
    val dot: Boolean = false,
)

@Composable
fun FwRail(
    items: List<FwRailItem>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.width(64.dp).fillMaxHeight().padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items.forEach { item -> RailEntry(item, on = item.route == selected, onSelect = onSelect) }
    }
}

@Composable
private fun RailEntry(item: FwRailItem, on: Boolean, onSelect: (String) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(8.dp)
    val tint = if (on) Fw.Bone else Color(0xFF9A8F7E)
    val description = if (item.badge != null) "${item.label}, ${item.badge}" else item.label
    Box(Modifier.width(64.dp).height(50.dp)) {
        if (on) {
            Box(Modifier.align(Alignment.CenterStart).width(3.dp).height(24.dp).background(Fw.Accent))
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .size(52.dp, 50.dp)
                .fwFocus(interaction, shape, lift = false)
                .background(if (on) Color(0xFF213441) else Color.Transparent, shape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Tab) { onSelect(item.route) }
                .semantics {
                    selected = on
                    contentDescription = description
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp).clearAndSetSemantics {})
                Text(
                    item.label,
                    style = Fw.Heading.copy(fontSize = 9.sp, lineHeight = 11.sp, color = tint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            item.badge?.let { badge ->
                FwBadge(badge, Modifier.align(Alignment.TopEnd).offset(4.dp, 6.dp).clearAndSetSemantics {})
            }
            if (item.dot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(8.dp, 13.dp)
                        .size(9.dp)
                        .background(Fw.Accent, CircleShape)
                        .border(2.dp, Fw.Rail, CircleShape)
                        .clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun FwQuietButton(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Fw.Heading.copy(fontSize = 14.sp, color = SoftIvory), maxLines = 1)
    }
}

@Composable
private fun FwDangerConfirm(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .heightIn(min = 44.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .background(Fw.DangerFill, Fw.Shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Fw.Heading.copy(fontSize = 14.sp, color = Color.White), maxLines = 1)
    }
}

private fun DrawScope.drawFocusRing(shape: Shape, color: Color) {
    val out = 3.dp.toPx()
    val stroke = Stroke(2.dp.toPx())
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rounded -> drawPath(Path().apply { addRoundRect(outline.roundRect.grow(out)) }, color, style = stroke)
        is Outline.Rectangle -> {
            val rect = outline.rect
            drawRect(color, Offset(rect.left - out, rect.top - out), Size(rect.width + out * 2, rect.height + out * 2), style = stroke)
        }
        is Outline.Generic -> translate(-out, -out) {
            drawOutline(
                shape.createOutline(Size(size.width + out * 2, size.height + out * 2), layoutDirection, this),
                color,
                style = stroke,
            )
        }
    }
}

private fun RoundRect.grow(out: Float) = RoundRect(
    left - out,
    top - out,
    right + out,
    bottom + out,
    CornerRadius(topLeftCornerRadius.x + out, topLeftCornerRadius.y + out),
    CornerRadius(topRightCornerRadius.x + out, topRightCornerRadius.y + out),
    CornerRadius(bottomRightCornerRadius.x + out, bottomRightCornerRadius.y + out),
    CornerRadius(bottomLeftCornerRadius.x + out, bottomLeftCornerRadius.y + out),
)

/** 1.dp stroke drawn inside [shape], on top of the content, so art and dialog fill don't cover it. */
private fun Modifier.topStroke(color: Color, shape: Shape, width: Dp = 1.dp): Modifier = drawWithContent {
    drawContent()
    val stroke = width.toPx()
    if (size.width <= stroke || size.height <= stroke) return@drawWithContent
    val half = stroke / 2f
    translate(half, half) {
        drawOutline(
            shape.createOutline(Size(size.width - stroke, size.height - stroke), layoutDirection, this),
            color,
            style = Stroke(stroke),
        )
    }
}

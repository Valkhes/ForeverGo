package app.gamenative.wow.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key as groupKey
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * A light veil while pressed, and the focus ring of a controller: 2.dp [ringColor], drawn 3.dp outside [shape].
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
    val pressed by interaction.collectIsPressedAsState()
    val veil by animateFloatAsState(if (pressed) 1f else 0f, tween(90), label = "pressed")
    return drawWithContent {
        drawContent()
        if (size.minDimension <= 0f) return@drawWithContent
        if (veil > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), Fw.Pressed, alpha = veil)
        if (focused) drawFocusRing(shape, ringColor)
    }
}

/** The one card. [selected] is what was chosen or is on; [onArt] is for a card on the key art. */
fun Modifier.fwCard(selected: Boolean = false, onArt: Boolean = false): Modifier = this
    .background(if (selected) Fw.Selected else if (onArt) Fw.Scrim else Fw.Stone, Fw.CardShape)
    .border(1.dp, if (selected) Fw.SelectedLine else if (onArt) Fw.ScrimLine else Fw.Rule, Fw.CardShape)

/** [Primary] once a screen. [DangerFill] only confirms in a dialog what [Danger] asked for. */
enum class FwButtonKind { Primary, Ghost, Quiet, Danger, DangerFill }

@Composable
fun FwButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: FwButtonKind = FwButtonKind.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    /** Drawn 36 high in the same 48 dp target, for bars and rows. */
    small: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val fg = if (!enabled) Fw.Disabled else when (kind) {
        FwButtonKind.Primary -> Fw.OnAction
        FwButtonKind.Ghost -> Fw.Bone
        FwButtonKind.Quiet -> Fw.Ivory
        FwButtonKind.Danger -> Fw.DangerText
        FwButtonKind.DangerFill -> Color.White
    }
    val bg = when {
        kind == FwButtonKind.Quiet -> Color.Transparent
        !enabled -> Fw.Raised
        kind == FwButtonKind.Primary -> Fw.Action
        kind == FwButtonKind.DangerFill -> Fw.DangerFill
        else -> Color.Transparent
    }
    val line = when {
        !enabled -> Color.Transparent
        kind == FwButtonKind.Primary -> Fw.ActionLine
        kind == FwButtonKind.Ghost -> Fw.Line
        kind == FwButtonKind.Danger -> Fw.DangerLine
        else -> Color.Transparent
    }
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = true,
    ) {
        Row(
            Modifier
                .padding(vertical = if (small) 6.dp else 0.dp)
                .fwFocus(interaction, Fw.ButtonShape, lift = false)
                .background(bg, Fw.ButtonShape)
                .border(1.dp, line, Fw.ButtonShape)
                .padding(horizontal = if (small) 14.dp else 18.dp, vertical = if (small) 4.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        ) {
            icon?.let { Icon(it, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp)) }
            Text(text, style = Fw.RowTitle.copy(fontSize = if (small) 13.sp else 14.sp, color = fg), maxLines = 1)
        }
    }
}

/** A quiet text link for a side path, focusable like the buttons so a controller reaches it. */
@Composable
fun FwLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, /** After the text, like [FwIcons.External]. */ icon: ImageVector? = null) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        Text(text, style = Fw.Secondary.copy(color = Fw.Link))
        icon?.let { Icon(it, contentDescription = null, tint = Fw.Link, modifier = Modifier.size(15.dp)) }
    }
}

/** One of a row of filters, drawn 34 high in a 48 dp target. */
@Composable
fun FwChip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.heightIn(min = 48.dp).clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = 34.dp)
                .fwFocus(interaction, Fw.Pill, lift = false)
                .background(if (on) Fw.Selected else Fw.Raised, Fw.Pill)
                .border(1.dp, if (on) Fw.SoftGold else Fw.Line, Fw.Pill)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = Fw.RowTitle.copy(fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = FontWeight(600), color = if (on) Fw.Bone else Fw.Symbol), maxLines = 1)
        }
    }
}

/** A list row on its own card. [role] makes it one of a choice for a screen reader. */
@Composable
fun FwRow(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    /** Less space above and below, for two short lines where height is scarce. */
    compact: Boolean = false,
    role: Role? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val activate = if (role == null) {
        Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else {
        Modifier.selectable(selected, interaction, indication = null, role = role, onClick = onClick)
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .fwFocus(interaction, Fw.CardShape, lift = false)
            .fwCard(selected)
            .onFocusChanged { if (it.isFocused) onFocus?.invoke() }
            .then(activate)
            .padding(horizontal = 14.dp, vertical = if (compact) 3.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** A thin rounded progress bar; indeterminate when [fraction] is null. */
@Composable
fun FwProgress(fraction: Float?, modifier: Modifier = Modifier) {
    val track = Fw.Rule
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    /** Off while there is nothing to confirm yet, like an empty field. */
    confirmEnabled: Boolean = true,
    /** No screenshots, recordings or recent-apps previews. */
    secure: Boolean = false,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = (if (wide) Modifier.padding(horizontal = 24.dp) else Modifier).widthIn(max = 420.dp),
        properties = DialogProperties(usePlatformDefaultWidth = !wide, securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
    ) {
        // Closer than Material's own: a landscape phone has little height.
        Column(Modifier.background(Fw.Dialog, Fw.SheetShape).border(1.dp, Fw.DialogLine, Fw.SheetShape).padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)) {
            Text(title, style = Fw.Title.copy(fontSize = 18.sp, lineHeight = 23.sp), modifier = Modifier.padding(bottom = 12.dp).semantics { heading() })

            Box(Modifier.weight(1f, fill = false)) {
                FwDialogScroll {
                    message?.let { Text(it, style = Fw.Secondary.copy(fontSize = 13.sp, lineHeight = 19.sp)) }
                    extra()
                }
            }

            if (confirm == null && dismiss == null) return@Column
            FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dismiss?.let { FwButton(it, onDismissButton, kind = FwButtonKind.Quiet) }
                confirm?.let { FwButton(it, onConfirm, kind = if (destructive) FwButtonKind.DangerFill else FwButtonKind.Primary, enabled = confirmEnabled) }
            }
        }
    }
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
                .size(40.dp, 23.dp)
                .then(if (enabled) Modifier else Modifier.alpha(0.4f))
                .fwFocus(interaction, Fw.Pill, lift = false)
                .background(if (checked) Fw.Switch else Fw.SwitchOff, Fw.Pill)
                .border(1.dp, if (checked) Fw.SwitchLine else Fw.SwitchOffLine, Fw.Pill),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.offset(x = lerp(3.dp, 20.dp, at)).size(17.dp).background(if (checked) Fw.SwitchThumb else Fw.SwitchOffThumb, CircleShape))
        }
    }
}

private val ArtShadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 8f)

/** A box and its label, both tappable. [onArt] keeps them readable on the key art. */
@Composable
fun FwCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, maxLines: Int = 1, onArt: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .toggleable(value = checked, role = Role.Checkbox, interactionSource = interaction, indication = null, onValueChange = onCheckedChange)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier
                .size(18.dp)
                .background(if (checked) Fw.Action else if (onArt) Fw.Scrim else Color.Transparent, Fw.Shape)
                .border(1.5.dp, if (checked) Fw.Bone else Fw.Ash, Fw.Shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Filled.Check, contentDescription = null, tint = Fw.OnAction, modifier = Modifier.size(14.dp))
        }

        Text(label, style = Fw.Text.copy(fontWeight = FontWeight(630), shadow = if (onArt) ArtShadow else null), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Text from the size of [style] down to 10.5 sp before a line ellipsises or a word breaks in two. Larger phone text may shrink on
 * to what 10.5 sp is at the normal size: a narrow control can't grow with it. Measured and drawn here, because BasicText only
 * sizes its text itself from Compose foundation 1.8, and the release build has 1.7.
 */
@Composable
fun ShrinkText(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1, atMost: () -> Float = { style.fontSize.value }) {
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale
    var shown by remember { mutableStateOf<TextLayoutResult?>(null) }
    val policy = remember(measurer, text, style, maxLines, fontScale) {
        object : MeasurePolicy {
            private fun at(size: Float, constraints: Constraints) = measurer.measure(text, style.copy(fontSize = size.sp), TextOverflow.Ellipsis, maxLines = maxLines, constraints = constraints)

            private fun fit(constraints: Constraints): TextLayoutResult {
                val smallest = minOf(10.5f, 10.5f / fontScale)
                val sizes = generateSequence(minOf(style.fontSize.value, atMost())) { it - 0.5f }.takeWhile { it > smallest } + smallest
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
 * are equally wide until a label would be cut; then a longer label gets more. None is under 48 dp: where they don't all fit, the
 * strip scrolls and keeps the selected one in view.
 */
@Composable
fun FwSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, track: Boolean = true, enabled: Boolean = true) {
    val scroll = rememberScrollState()
    val measurer = rememberTextMeasurer()
    // The picked cell's weight, the widest, so that picking another moves and resizes nothing.
    val picked = Fw.Heading.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight(750))
    val widths = remember(options, measurer, LocalDensity.current) { options.map { measurer.measure(it, picked, maxLines = 1).size.width } }
    // One text size for all of them, set when the cells' widths are known.
    var textSize by remember { mutableFloatStateOf(13f) }
    val cells = @Composable {
        options.forEachIndexed { index, option ->
            groupKey(index) {
                val interaction = remember { MutableInteractionSource() }
                val on = index == selected
                val divided = index > 0 && !on && index - 1 != selected
                Box(
                    Modifier
                        .height(48.dp)
                        .selectable(selected = on, interactionSource = interaction, indication = null, enabled = enabled, role = Role.RadioButton) { onSelect(index) }
                        .drawBehind { if (divided) drawRect(Fw.Rule, Offset(0f, center.y - 7.dp.toPx()), Size(1.dp.toPx(), 14.dp.toPx())) }
                        .padding(vertical = if (track) 5.dp else 7.dp)
                        .fwFocus(interaction, Fw.ButtonShape, lift = false)
                        .then(if (on) Modifier.background(Fw.Selected, Fw.ButtonShape).border(1.dp, Fw.SelectedLine, Fw.ButtonShape) else Modifier)
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ShrinkText(option, picked.copy(fontWeight = FontWeight(if (on) 750 else 630), color = if (on) Fw.Bone else Fw.Ash), atMost = { textSize })
                }
            }
        }
    }
    LaunchedEffect(selected, scroll.maxValue) {
        val (max, view) = scroll.maxValue to scroll.viewportSize
        if (selected < 0 || max == 0 || max == Int.MAX_VALUE) return@LaunchedEffect
        scroll.scrollTo(((selected + 0.5f) / options.size * (max + view) - view / 2f).roundToInt())
    }
    val strip = modifier
        .fillMaxWidth()
        .then(if (!track) Modifier else Modifier.padding(vertical = 5.dp).background(Fw.Stone, Fw.ButtonShape).border(1.dp, Fw.Rule, Fw.ButtonShape).bleed(vertical = 5.dp))
        // The scroll clips, so it gets room for the focus ring of the first and last cell.
        .bleed(horizontal = FocusRingReach)
        // Off while everything fits, so it doesn't stand between a cell and the scroll of the page.
        .horizontalScroll(scroll, enabled = scroll.maxValue in 1 until Int.MAX_VALUE)
        .keepInnerFocus()
        .padding(horizontal = FocusRingReach)
        .selectableGroup()
    Layout(cells, strip) { measurables, constraints ->
        val padding = 6.dp.roundToPx()
        val needed = widths.map { it + padding }
        val least = needed.map { maxOf(ceil((it - padding) * 10.5f / 13f).toInt() + padding, 48.dp.roundToPx()) }
        val width = maxOf(constraints.minWidth, if (constraints.minWidth == 0) needed.sum() else 0, least.sum())
        val even = least.all { it <= width / measurables.size }
        val spare = width - least.sum()
        val ends = needed.indices.map { index -> if (even) width * (index + 1) / needed.size else least.take(index + 1).sum() + spare * (index + 1) / needed.size }
        val starts = listOf(0) + ends.dropLast(1)
        val fit = widths.indices.minOfOrNull { (ends[it] - starts[it] - padding).toFloat() / widths[it].coerceAtLeast(1) } ?: 1f
        textSize = (floor(13f * fit * 2) / 2).coerceIn(10.5f, 13f)
        val placeables = measurables.mapIndexed { index, cell -> cell.measure(Constraints.fixedWidth(ends[index] - starts[index])) }
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) { placeables.forEachIndexed { index, cell -> cell.placeRelative(starts[index], 0) } }
    }
}

/** Measures what follows larger by this much on each side, without taking the room. */
private fun Modifier.bleed(horizontal: Dp = 0.dp, vertical: Dp = 0.dp) = layout { measurable, constraints ->
    val (x, y) = horizontal.roundToPx() to vertical.roundToPx()
    val placeable = measurable.measure(constraints.offset(2 * x, 2 * y))
    layout((placeable.width - 2 * x).coerceAtLeast(0), (placeable.height - 2 * y).coerceAtLeast(0)) { placeable.place(-x, -y) }
}

/** The name under an icon: a second line for a second word, and smaller before a word is cut. */
@Composable
fun FwIconLabel(text: String, color: Color) = ShrinkText(
    text,
    style = Fw.Heading.copy(fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight(630), color = color, textAlign = TextAlign.Center),
    maxLines = if (' ' in text) 2 else 1,
)

/** A square of a quick grid. [on] makes it a switch, with a small check while it is on; null makes it a button. It grows with larger text. */
@Composable
fun FwTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean? = null, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    val activate = if (on == null) {
        Modifier.clickable(enabled = enabled, interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    } else {
        Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch, interactionSource = interaction, indication = null) { onClick() }
    }
    Box(
        modifier
            .heightIn(min = 64.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .fwFocus(interaction, Fw.CardShape, lift = false)
            .fwCard(on == true)
            .then(activate),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = 3.dp, vertical = 3.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = if (on == true) Fw.Sky else Fw.Symbol, modifier = Modifier.size(23.dp))
            FwIconLabel(label, Fw.Bone)
        }
        if (on == true) Icon(FwIcons.Checked, contentDescription = null, tint = Fw.Sky, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(13.dp))
    }
}

/**
 * One card of a choice; put the cards in a `selectableGroup()`. Icon, name, one short [line], and a round check when picked, whose
 * place is always kept. [tall] is for the main choice of a page. [tag] is a short note after the name. [tight] is for cards under
 * about 170 dp: less padding, and the check goes to the corner.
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
    titleSize: TextUnit = if (tall) 15.5.sp else 14.sp,
    enabled: Boolean = true,
    tight: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val titleStyle = Fw.Heading.copy(fontSize = titleSize, lineHeight = titleSize * 1.3f, fontWeight = FontWeight(715))
    val look = if (selected) Modifier.fwCard(true) else Modifier.background(Fw.Raised, Fw.CardShape).border(1.dp, Fw.Line, Fw.CardShape)
    val check = @Composable { tail: Modifier -> if (selected) Icon(FwIcons.Checked, contentDescription = null, tint = Fw.Sky, modifier = tail) }
    Box(
        modifier
            .heightIn(min = if (tall) 60.dp else 52.dp)
            .then(if (enabled) Modifier else Modifier.alpha(0.4f))
            .fwFocus(interaction, Fw.CardShape, lift = false)
            .then(look)
            .selectable(selected = selected, interactionSource = interaction, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = if (tight) 10.dp else 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let { Icon(it, contentDescription = null, tint = if (selected) Fw.Sky else Fw.Symbol, modifier = Modifier.padding(end = if (tight) 9.dp else 12.dp).size(if (tall && !tight) 25.dp else 22.dp)) }
            Column(Modifier.weight(1f)) {
                // Clear of the check in the corner.
                Row(Modifier.padding(end = if (tight) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShrinkText(title, titleStyle, Modifier.weight(1f, fill = false), maxLines = if (' ' in title) 2 else 1)
                    tag?.let { Text(it, style = Fw.Data.copy(fontSize = 11.sp, color = Fw.Link), maxLines = 1) }
                }
                line?.let { Text(it, style = if (selected) Fw.Data.copy(color = Fw.SkyText) else Fw.Data, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            if (!tight) Box(Modifier.padding(start = 6.dp).size(19.dp)) { check(Modifier) }
        }
        if (tight) check(Modifier.align(Alignment.TopEnd).offset(x = 5.dp).size(13.dp))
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
    /** A finger's changes, when they aren't treated like the others. */
    onDrag: (Float) -> Unit = onChange,
    onLift: (() -> Unit)? = null,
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
            onValueChange = { onDrag(snap(it)) },
            onValueChangeFinished = onLift,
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
            // 48 high: the slider takes touches over the height of its parts.
            thumb = {
                Box(Modifier.size(22.dp, 48.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(20.dp).background(if (enabled) Fw.Bone else Fw.Disabled, CircleShape))
                }
            },
            track = { state ->
                val at = (state.value - range.start) / (range.endInclusive - range.start)
                Box(Modifier.fillMaxWidth().height(5.dp).clip(Fw.Pill).background(Fw.Control)) {
                    if (enabled) Box(Modifier.fillMaxWidth(at.coerceIn(0f, 1f)).fillMaxHeight().background(Fw.Sky))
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
            .background(Fw.Scrim)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        Text(text, style = Fw.Data.copy(color = Fw.Ivory, fontWeight = FontWeight(600)), textAlign = TextAlign.End)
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

data class FwRailItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val badge: String? = null,
    val dot: Boolean = false,
)

/** Which edge of the screen the rail is on. Its marker faces the content. */
enum class FwRailSide { Left, Right }

@Composable
fun FwRail(
    items: List<FwRailItem>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    side: FwRailSide = FwRailSide.Right,
    /** On the current entry, for the focus to enter the rail at. */
    current: FocusRequester? = null,
) {
    // A long name first widens the rail, up to 77 dp, then gets smaller.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun longest(size: TextUnit) = with(density) { items.maxOf { measurer.measure(it.label, RailLabel.copy(fontSize = size), softWrap = false, maxLines = 1).size.width }.toDp() + 2.dp }
    val size = if (longest(10.sp) <= 64.dp) 10.sp else 9.5.sp
    val width = longest(size).coerceIn(53.dp, 64.dp)
    BoxWithConstraints(modifier.width(width + 13.dp).fillMaxHeight()) {
        // On a short screen the gaps go first, then the rail scrolls.
        val gap = ((maxHeight - 52.dp * items.size) / items.size).coerceIn(0.dp, 5.dp)
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items.forEach { item ->
                val on = item.route == selected
                RailEntry(item, on, onSelect, side, width, size, if (on && current != null) Modifier.focusRequester(current) else Modifier)
            }
        }
    }
}

private val RailLabel = Fw.Heading.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight(600))

@Composable
private fun RailEntry(item: FwRailItem, on: Boolean, onSelect: (String) -> Unit, side: FwRailSide, width: Dp, size: TextUnit, focus: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val tint = if (on) Fw.Bone else Fw.RailIdle
    val description = if (item.badge != null) "${item.label}, ${item.badge}" else item.label
    Box(Modifier.fillMaxWidth().height(52.dp)) {
        if (on) {
            val left = side == FwRailSide.Right
            val shape = if (left) AbsoluteRoundedCornerShape(topRight = 2.dp, bottomRight = 2.dp) else AbsoluteRoundedCornerShape(topLeft = 2.dp, bottomLeft = 2.dp)
            Box(Modifier.align(if (left) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight).size(3.dp, 26.dp).background(Fw.Accent, shape))
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .size(width, 52.dp)
                .then(focus)
                .fwFocus(interaction, Fw.CardShape, lift = false)
                .background(if (on) Fw.RailOn else Color.Transparent, Fw.CardShape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Tab) { onSelect(item.route) }
                .semantics {
                    selected = on
                    contentDescription = description
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp).clearAndSetSemantics {})
                Text(item.label, style = RailLabel.copy(fontSize = size, color = tint), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {})
            }
            // At the icon's corner, however wide the rail is.
            item.badge?.let { badge -> FwBadge(badge, Modifier.align(Alignment.TopCenter).offset(16.dp, 3.dp).clearAndSetSemantics {}) }
            if (item.dot) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(12.dp, 5.dp)
                        .size(9.dp)
                        .background(Fw.Accent, CircleShape)
                        .border(2.dp, Fw.Rail, CircleShape)
                        .clearAndSetSemantics {},
                )
            }
        }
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

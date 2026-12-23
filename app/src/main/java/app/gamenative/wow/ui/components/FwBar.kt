package app.gamenative.wow.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.wow.ui.LocalHeroBleed
import app.gamenative.wow.ui.theme.Fw

/**
 * The top of a screen: back arrow, title, and either [actions] at the end or, after a divider, [middle] with the rest of the
 * width. Without [onBack] the title starts at the page's edge. A null [title] is left out, for a bar too narrow for it.
 */
@Composable
fun FwTopBar(
    title: String?,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    backFocus: FocusRequester? = null,
    height: Dp = 56.dp,
    /** On both sides of the divider before [middle]. */
    gap: Dp = 22.dp,
    titleStyle: TextStyle = Fw.Title,
    /** From the page's edge to the title and to what is drawn last. */
    side: Dp = 21.dp,
    middle: (@Composable RowScope.() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val (bleedLeft, bleedRight) = LocalHeroBleed.current
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            // On to the screen's edge, behind the camera.
            .drawBehind {
                val y = size.height - 0.5.dp.toPx()
                drawLine(Fw.BarLine, Offset(-bleedLeft.toPx(), y), Offset(size.width + bleedRight.toPx(), y), 1.dp.toPx())
            }
            .padding(start = if (onBack != null) side - 12.dp else side, end = side),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onBack?.let { FwIconButton(FwIcons.Back, stringResource(R.string.fw_back), it, if (backFocus != null) Modifier.focusRequester(backFocus) else Modifier) }
        val name = @Composable { tail: Modifier -> title?.let { Text(it, style = titleStyle, modifier = tail.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        if (middle == null) {
            name(Modifier.weight(1f).padding(start = if (onBack != null) 4.dp else 0.dp, end = 8.dp))
            if (title == null) Spacer(Modifier.weight(1f))
        } else {
            name(Modifier.padding(start = if (onBack != null) 4.dp else 0.dp))
            if (title != null) Box(Modifier.padding(horizontal = gap).size(1.dp, 21.dp).background(Fw.BarLine.copy(alpha = 0.24f)))
            middle()
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

/** An icon alone, in a 48 dp target. */
@Composable
fun FwIconButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(4.dp)
            .fwFocus(interaction, Fw.ButtonShape, lift = false),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Fw.Bone, modifier = Modifier.size(23.dp))
    }
}

/** [count] stands after the label in gold. [news] puts a dot there, and is what a screen reader says for it. */
data class FwTab(val label: String, val count: String? = null, val news: String? = null)

private class TabFit(val size: Float, val padding: Dp, val gap: Dp)

private val TabFits = listOf(TabFit(13.5f, 7.dp, 13.dp), TabFit(13.5f, 7.dp, 6.dp), TabFit(13f, 5.dp, 4.dp), TabFit(12.5f, 3.dp, 3.dp))

/** The width of each tab at each fit, in the weight of the current one, so picking a tab moves none. */
@Composable
private fun tabWidths(tabs: List<FwTab>): List<List<Dp>> {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(tabs, density, measurer) {
        fun width(text: String, size: Float) = with(density) { measurer.measure(text, TabStyle.copy(fontSize = size.sp), softWrap = false, maxLines = 1).size.width.toDp() } + 1.dp
        TabFits.map { fit ->
            tabs.map { (label, count, news) ->
                val extra = (count?.let { width(it, 12f) + 5.dp } ?: 0.dp) + if (news != null) 12.dp else 0.dp
                (width(label, fit.size) + extra + fit.padding * 2).coerceAtLeast(48.dp)
            }
        }
    }
}

/** What [FwTabs] takes at its widest and at its narrowest before it scrolls. */
@Composable
internal fun fwTabsRange(tabs: List<FwTab>): Pair<Dp, Dp> {
    val totals = tabWidths(tabs).mapIndexed { index, widths -> widths.fold(0.dp, Dp::plus) + TabFits[index].gap * (tabs.size - 1) }
    return totals.first() to totals.last()
}

private val TabStyle = Fw.Heading.copy(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight(750))

/** The parts of a screen, in its bar. Too long for it, they first move together, then scroll and keep the current one in view. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FwTabs(tabs: List<FwTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val fits = tabWidths(tabs)
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val room = maxWidth
        val index = fits.indices.firstOrNull { fits[it].fold(0.dp, Dp::plus) + TabFits[it].gap * (tabs.size - 1) <= room } ?: fits.lastIndex
        val fit = TabFits[index]
        Row(Modifier.fillMaxHeight().horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(fit.gap)) {
            tabs.forEachIndexed { at, (label, count, news) ->
                val interaction = remember { MutableInteractionSource() }
                val shown = remember { BringIntoViewRequester() }
                val on = at == selected
                if (on) LaunchedEffect(selected, room) { shown.bringIntoView() }
                Box(
                    Modifier
                        .width(fits[index][at])
                        .fillMaxHeight()
                        .bringIntoViewRequester(shown)
                        .selectable(on, interaction, indication = null, role = Role.Tab) { onSelect(at) }
                        .drawBehind {
                            if (!on) return@drawBehind
                            val y = size.height - 1.25.dp.toPx()
                            drawLine(Fw.Accent, Offset(4.dp.toPx(), y), Offset(size.width - 4.dp.toPx(), y), 2.5.dp.toPx())
                        }
                        .padding(horizontal = 4.dp, vertical = 9.dp)
                        .fwFocus(interaction, Fw.ButtonShape, lift = false),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val weight = if (on) 750 else 630
                        // The box is narrower than the tab by the room of its ring, the label isn't.
                        Text(label, style = TabStyle.copy(fontSize = fit.size.sp, fontWeight = FontWeight(weight), color = if (on) Fw.Bone else Fw.Ash), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
                        count?.let { Text(it, style = TabStyle.copy(fontSize = 12.sp, color = Fw.Accent), modifier = Modifier.padding(start = 5.dp), maxLines = 1) }
                        news?.let { Box(Modifier.padding(start = 5.dp).size(7.dp).background(Fw.Accent, CircleShape).semantics { contentDescription = it }) }
                    }
                }
            }
        }
    }
}

/** A line of text to fill in, drawn [drawn] high in a 48 dp target. [label] is what a screen reader calls it. */
@Composable
fun FwField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    label: String = placeholder,
    drawn: Dp = 40.dp,
    maxLines: Int = 1,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // By touch the lit border says it; the ring is for a controller.
    val ring = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val focus = LocalFocusManager.current
    // Compose lets the arrows out of a field only for a device that calls itself a D-pad, which many controllers don't.
    val leave = Modifier.onPreviewKeyEvent {
        val direction = when (it.key) {
            Key.DirectionUp -> FocusDirection.Up.takeIf { maxLines == 1 }
            Key.DirectionDown -> FocusDirection.Down.takeIf { maxLines == 1 }
            Key.DirectionLeft -> FocusDirection.Left.takeIf { value.isEmpty() }
            Key.DirectionRight -> FocusDirection.Right.takeIf { value.isEmpty() }
            else -> null
        }
        direction != null && it.type == KeyEventType.KeyDown && focus.moveFocus(direction)
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.then(leave).heightIn(min = 48.dp).semantics { contentDescription = label },
        textStyle = Fw.Text,
        singleLine = maxLines == 1,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        cursorBrush = SolidColor(Fw.Accent),
        decorationBox = { text ->
            Box(contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = drawn)
                        .then(if (ring) Modifier.fwFocus(interaction, Fw.ButtonShape, lift = false) else Modifier)
                        .background(Fw.Ground.copy(alpha = 0.73f), Fw.ButtonShape)
                        .border(1.dp, if (focused) Fw.SelectedLine else Fw.Control, Fw.ButtonShape)
                        .padding(horizontal = 11.dp, vertical = if (maxLines > 1) 8.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    leading?.let { Icon(it, contentDescription = null, tint = Fw.Ash, modifier = Modifier.size(18.dp)) }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(placeholder, style = Fw.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        text()
                    }
                    trailing()
                }
            }
        },
    )
}

package app.gamenative.wow.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import app.gamenative.wow.ui.components.ShrinkToFit
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.semantics.heading
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.LocalTips
import app.gamenative.wow.ui.components.FwSettingRow

@Composable
internal fun FwSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), style = Fw.Label)
        content()
    }
}

private enum class SettingsPane(@StringRes val label: Int, val icon: ImageVector) {
    Graphics(R.string.fw_settings_graphics, FwIcons.Stats),
    Controls(R.string.fw_controls, FwIcons.Controller),
    Game(R.string.fw_settings_game, FwIcons.Game),
    Storage(R.string.fw_storage, FwIcons.Storage),
    Help(R.string.fw_set_fix, FwIcons.Wrench),
    App(R.string.fw_app, FwIcons.Phone),
}

/** The pages a category opens. TOUCH, DEVICE_REPORT and APP_LANGUAGE take the whole screen, the others the space beside the categories. */
internal enum class SettingsPage { DRIVER, FRAME_GEN, TOUCH, GESTURES, CONTROLLER, KEYBOARD, GAME_LANGUAGE, BACKUPS, STORAGE_COPY, STORAGE_COPIES, DEVICE_REPORT, APP_LANGUAGE, CREDITS }

private val FullScreenPages = setOf(SettingsPage.TOUCH, SettingsPage.DEVICE_REPORT, SettingsPage.APP_LANGUAGE)

/** Light blue of what is on or saved, and of the arrows in the drawings. */
internal val SettingsGlow = Color(0xFF8FD6EE)

private val NavInk = Color(0xFFE6DCCB)

/** The back arrow of the open page, for the focus to start from. Null outside a page. */
private val LocalPageBack = staticCompositionLocalOf<FocusRequester?> { null }

/** One column of cards and a slimmer list of categories below this width. */
@Composable
internal fun isNarrowSettings() = LocalConfiguration.current.screenWidthDp < 720

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(
    launcher: LauncherController,
    onBack: () -> Unit,
    onOpenControllerTest: () -> Unit = {},
    onShowTour: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var selectedName by rememberSaveable { mutableStateOf(SettingsPane.Graphics.name) }
    var tips by rememberSaveable { mutableStateOf(false) }
    val selected = SettingsPane.entries.firstOrNull { it.name == selectedName } ?: SettingsPane.Graphics
    val fullScreen = page in FullScreenPages
    val scroll = rememberScrollState()
    val inputMode = LocalInputModeManager.current
    val focus = LocalFocusManager.current
    val content = remember { FocusRequester() }
    val pageBack = remember { FocusRequester() }
    val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars)
    var returning by remember { mutableStateOf(false) }
    val open = { next: SettingsPage ->
        content.saveFocusedChild()
        page = next
    }
    val close = {
        page = null
        returning = true
    }
    BackHandler(enabled = page != null, onBack = close)
    LaunchedEffect(selected, page) {
        scroll.scrollTo(0)
        val back = returning
        returning = false
        // By touch, focus would only open the keyboard of a page with a text field.
        if (inputMode.inputMode == InputMode.Touch || (page == null && !back)) return@LaunchedEffect

        withFrameNanos {}
        if (page == null) {
            if (!content.restoreFocusedChild()) content.requestFocus()
        } else {
            // From the page's back arrow to its first control. A page without one stays on the arrow.
            pageBack.requestFocus()
            focus.moveFocus(FocusDirection.Down)
        }
    }
    CompositionLocalProvider(LocalTips provides tips) {
        Row(Modifier.fillMaxSize().background(Fw.Ground)) {
            if (!fullScreen) {
                SettingsColumn(
                    selected = selected,
                    updateVersion = launcher.appUpdate?.version,
                    insets = insets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical),
                    tips = tips,
                    onTips = { tips = it },
                    onSelect = {
                        selectedName = it.name
                        page = null
                    },
                    onBack = onBack,
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .windowInsetsPadding(if (fullScreen) insets else insets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
                    .then(if (fullScreen) Modifier else Modifier.verticalScroll(scroll).padding(start = 20.dp, end = 20.dp, top = if (page == null) 16.dp else 8.dp, bottom = 16.dp)),
            ) {
                // Stays the same node over a page and back, a full-screen one too: it remembers which row had the focus.
                Column(Modifier.focusRequester(content).focusGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompositionLocalProvider(LocalPageBack provides pageBack) {
                        if (selected == SettingsPane.Storage) {
                            StorageSection(launcher, page, open, close)
                        } else {
                            when (page) {
                                SettingsPage.DRIVER -> DriverPage(launcher, onBack = close)
                                SettingsPage.FRAME_GEN -> FrameGenerationPage(launcher, onBack = close)
                                SettingsPage.TOUCH -> TouchControlsPage(onClose = close)
                                SettingsPage.GESTURES -> GesturesPage(onBack = close)
                                SettingsPage.CONTROLLER -> ControllerPage(onOpenControllerTest, onBack = close)
                                SettingsPage.KEYBOARD -> KeyboardPage(onBack = close)
                                SettingsPage.GAME_LANGUAGE -> GameLanguagePage(launcher, onBack = close)
                                SettingsPage.BACKUPS -> BackupsPage(launcher, onBack = close)
                                SettingsPage.DEVICE_REPORT -> DeviceTestPage(onClose = close, gpuEdition = launcher.gpu.edition)
                                SettingsPage.APP_LANGUAGE -> AppLanguagePage(onClose = close)
                                SettingsPage.CREDITS -> CreditsPage(onBack = close)
                                else -> when (selected) {
                                    SettingsPane.Graphics -> GraphicsPane(launcher, onOpen = open)
                                    SettingsPane.Controls -> ControlsPane(onOpen = open)
                                    SettingsPane.Game -> GamePane(launcher, onOpen = open)
                                    SettingsPane.Help -> HelpPane(launcher, onOpenControllerTest, onOpen = open)
                                    else -> AppPane(launcher, onShowTour, onOpen = open)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Its background reaches the screen's edges, behind the camera and the bars; [insets] keep only what is in it clear of them. */
@Composable
private fun SettingsColumn(
    selected: SettingsPane,
    updateVersion: String?,
    insets: WindowInsets,
    tips: Boolean,
    onTips: (Boolean) -> Unit,
    onSelect: (SettingsPane) -> Unit,
    onBack: () -> Unit,
) {
    val narrow = isNarrowSettings()
    // In large text the title may shrink to what the smallest is in normal text.
    val smallest = with(LocalDensity.current) { 11.dp.toSp() }
    val title = Fw.Title.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700))
    Column(
        Modifier
            .fillMaxHeight()
            .background(Fw.Rail)
            .windowInsetsPadding(insets)
            .width(if (narrow) narrowColumnWidth(title.copy(fontSize = smallest)) else 188.dp)
            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(onBack)

            BasicText(
                stringResource(R.string.fw_settings),
                style = title,
                modifier = Modifier.weight(1f).semantics { heading() },
                softWrap = false,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = smallest, maxFontSize = 18.sp, stepSize = 1.sp),
            )

            TipsButton(tips, onTips)
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SettingsPane.entries.forEach { pane -> SettingsCategoryButton(pane, pane == selected, narrow, updateVersion.takeIf { pane == SettingsPane.App }) { onSelect(pane) } }
        }

        if (NextPlay.pending) NextPlayPill()
    }
}

/** 160 dp, or up to 188 when the title or a category is longer in the app's language. */
@Composable
private fun narrowColumnWidth(title: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val label = Fw.Heading.copy(fontSize = 14.sp)
    val density = LocalDensity.current
    fun width(text: String, style: TextStyle) = with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() } + 1.dp

    // Around the title are its two buttons, around a category its icon, gap, padding and the update dot.
    val titleWidth = width(stringResource(R.string.fw_settings), title) + 108.dp
    val labelWidth = SettingsPane.entries.map { width(stringResource(it.label), label) + if (it == SettingsPane.App) 88.dp else 72.dp }.max()
    return maxOf(titleWidth, labelWidth).coerceIn(160.dp, 188.dp)
}

@Composable
private fun TipsButton(on: Boolean, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(R.string.fw_set_show_tips)
    Box(
        Modifier
            .size(44.dp)
            .fwFocus(interaction, NavShape, lift = false)
            .background(if (on) Fw.Selected else Color.Transparent, NavShape)
            .toggleable(on, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(FwIcons.Help, contentDescription = null, tint = if (on) SettingsGlow else Fw.Bone, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun NextPlayPill() {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .background(Fw.Selected, NavShape)
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(FwIcons.Check, contentDescription = null, tint = SettingsGlow, modifier = Modifier.size(16.dp))

        Text(stringResource(R.string.fw_set_next_play), style = Fw.Heading.copy(fontSize = 13.sp, lineHeight = 16.sp, color = SettingsGlow), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The title of a group of cards. Its [tip] stands beside it, so it takes no height of its own. */
@Composable
internal fun SettingsHeading(title: String, tip: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = Fw.Heading.copy(fontWeight = FontWeight(700)), modifier = Modifier.semantics { heading() })

        if (tip != null && LocalTips.current) Text(tip, style = Fw.Secondary.copy(fontSize = 12.sp, lineHeight = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** An explanation too long for a tip. Only for the end of a page, where it moves nothing. */
@Composable
internal fun SettingsNote(text: String) {
    if (LocalTips.current) Text(text, style = Fw.Secondary)
}

/** Whether the cards of a [SettingsPair] go under each other: half the width is too little for a title and its value in large text. */
@Composable
internal fun isOneColumn() = isNarrowSettings() || LocalDensity.current.fontScale > 1.2f

/** Two cards of the same height beside each other, or one under the other in [isOneColumn]. */
@Composable
internal fun SettingsPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (isOneColumn()) {
        first()
        second()
        return
    }
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { first() }

        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { second() }
    }
}

/** A card that is one switch: one stop for a controller, and its title is what a screen reader says. [art] is drawn above the title. */
@Composable
internal fun SettingsSwitchCard(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    tip: String? = null,
    icon: ImageVector? = null,
    art: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .fwFocus(interaction, Fw.RowShape, lift = false)
            .background(Fw.Dialog, Fw.RowShape)
            .toggleable(checked, interaction, indication = null, role = Role.Switch, onValueChange = onChange),
        verticalArrangement = if (art == null) Arrangement.Center else Arrangement.SpaceBetween,
    ) {
        art?.invoke()

        FwSettingRow(title, subtitle = subtitle, tip = tip, icon = icon, card = true) { FwSwitch(checked, onChange, Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {}) }
    }
}

/** The top of a page beside the categories. */
@Composable
internal fun SettingsPageHeader(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // The arrow, not its touch area, lines up with the cards.
        Row(Modifier.weight(1f).offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsBackButton(onBack)

            Text(
                title,
                style = Fw.Title.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700)),
                modifier = Modifier.semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        action()
    }
}

@Composable
internal fun SettingsBackButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pageBack = LocalPageBack.current
    Box(
        Modifier
            .size(44.dp)
            .then(if (pageBack != null) Modifier.focusRequester(pageBack) else Modifier)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(FwIcons.Back, contentDescription = stringResource(R.string.fw_back), tint = Fw.Bone, modifier = Modifier.size(24.dp))
    }
}

private val NavShape = RoundedCornerShape(10.dp)

/** [updateVersion] puts a dot at the end: a new version of the app is out. */
@Composable
private fun SettingsCategoryButton(pane: SettingsPane, selected: Boolean, narrow: Boolean, updateVersion: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (selected) Fw.BrassInk else NavInk
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .fwFocus(interaction, NavShape, lift = false)
            .background(if (selected) Fw.Brass else Color.Transparent, NavShape)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 12.dp),
    ) {
        Icon(pane.icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))

        val size = if (narrow) 14.sp else 15.sp
        BasicText(
            stringResource(pane.label),
            style = Fw.Heading.copy(fontSize = size, lineHeight = 18.sp, color = ink),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = ShrinkToFit(size),
        )

        if (updateVersion == null) return@Row
        val news = stringResource(R.string.fw_version_1_s_is_available, updateVersion)
        Box(Modifier.size(7.dp).background(if (selected) Fw.BrassInk else Fw.Accent, CircleShape).semantics { contentDescription = news })
    }
}

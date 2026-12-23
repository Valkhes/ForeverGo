package app.gamenative.wow.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwSwitchRow
import app.gamenative.wow.ui.components.FwTab
import app.gamenative.wow.ui.components.FwTabs
import app.gamenative.wow.ui.components.FwTopBar
import app.gamenative.wow.ui.components.LocalTips
import app.gamenative.wow.ui.components.fwCard
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.fwTabsRange
import app.gamenative.wow.ui.components.keepFocus
import app.gamenative.wow.ui.theme.Fw

@Composable
internal fun FwSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), style = Fw.Label)
        content()
    }
}

private enum class SettingsPane(@StringRes val label: Int) {
    Graphics(R.string.fw_settings_graphics),
    Controls(R.string.fw_controls),
    Game(R.string.fw_settings_game),
    Storage(R.string.fw_storage),
    Help(R.string.fw_set_fix),
    App(R.string.fw_app),
}

/** The pages a category opens. TOUCH, DEVICE_REPORT and APP_LANGUAGE scroll and pad their own content. */
internal enum class SettingsPage { DRIVER, FRAME_GEN, TOUCH, GESTURES, CONTROLLER, KEYBOARD, GAME_LANGUAGE, BACKUPS, STORAGE_COPY, STORAGE_COPIES, DEVICE_REPORT, APP_LANGUAGE, CREDITS }

private val OwnScrollPages = setOf(SettingsPage.TOUCH, SettingsPage.DEVICE_REPORT, SettingsPage.APP_LANGUAGE)

/** What the open page puts in the bar. */
private class PageBar {
    var title by mutableStateOf<String?>(null)
    var action by mutableStateOf<@Composable () -> Unit>({})
}

private val LocalPageBar = staticCompositionLocalOf<PageBar?> { null }

/** Whether cards stand in two columns: the content is wide enough, and the text isn't so large that half of it is too little. */
internal val LocalTwoColumns = compositionLocalOf { true }

internal val TwoColumnsFrom = 560.dp

@Composable
internal fun isNarrowSettings() = !LocalTwoColumns.current

private val PageSide = 21.dp

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(
    launcher: LauncherController,
    onBack: () -> Unit,
    onOpenControllerTest: () -> Unit = {},
    onShowTour: () -> Unit = {},
    /** Without the rail beside it, the bar needs an arrow of its own to leave. */
    rootBack: Boolean = false,
    /** Opens on the App tab, for what leads to the app's update or the other version. */
    onAppTab: Boolean = false,
) {
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var selectedName by rememberSaveable { mutableStateOf((if (onAppTab) SettingsPane.App else SettingsPane.Graphics).name) }
    var tips by rememberSaveable { mutableStateOf(false) }
    val selected = SettingsPane.entries.firstOrNull { it.name == selectedName } ?: SettingsPane.Graphics
    val ownScroll = page in OwnScrollPages
    val scroll = rememberScrollState()
    val inputMode = LocalInputModeManager.current
    val focus = LocalFocusManager.current
    val content = remember { FocusRequester() }
    val pageContent = remember { FocusRequester() }
    val pageBack = remember { FocusRequester() }
    val pageBar = remember { PageBar() }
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
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val twoColumns = width - PageSide * 2 >= TwoColumnsFrom && LocalDensity.current.fontScale <= 1.2f
        CompositionLocalProvider(LocalTips provides tips, LocalTwoColumns provides twoColumns, LocalPageBar provides pageBar) {
            Column {
                if (page == null) {
                    CategoryBar(
                        width = width,
                        selected = selected,
                        updateVersion = launcher.appUpdate?.version,
                        tips = tips,
                        onTips = { tips = it },
                        onSelect = { selectedName = it.name },
                        onBack = onBack.takeIf { rootBack },
                    )
                } else {
                    FwTopBar(pageBar.title, close, backFocus = pageBack) { pageBar.action() }
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val pill = NextPlay.pending
                    // The pill floats over the end of the page, which can scroll clear of it. At rest it is low and slim enough to cover no text.
                    val padding = PaddingValues(start = PageSide, end = PageSide, top = 12.dp, bottom = if (pill) 40.dp else 12.dp)
                    Box(if (ownScroll) Modifier.fillMaxSize() else Modifier.fillMaxSize().verticalScroll(scroll).padding(padding)) {
                        // Stays the same node over a page and back: it remembers which row had the focus. Leaving the page must not overwrite that.
                        val ofPage = if (page == null) Modifier else Modifier.keepFocus(pageContent)
                        Column(Modifier.keepFocus(content, save = page == null && !returning).then(ofPage), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

                    if (pill) NextPlayPill(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
                }
            }
        }
    }
}

/** Where the categories don't fit beside everything else, first the word Tips goes, then the title; the rail names the screen too. */
@Composable
private fun CategoryBar(
    width: Dp,
    selected: SettingsPane,
    updateVersion: String?,
    tips: Boolean,
    onTips: (Boolean) -> Unit,
    onSelect: (SettingsPane) -> Unit,
    onBack: (() -> Unit)?,
) {
    val news = updateVersion?.let { stringResource(R.string.fw_version_1_s_is_available, it) }
    val tabs = SettingsPane.entries.map { FwTab(stringResource(it.label), news = news.takeIf { _ -> it == SettingsPane.App }) }
    val title = stringResource(R.string.fw_settings)
    val word = stringResource(R.string.fw_set_tips)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun widthOf(text: String, style: TextStyle) = with(density) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() } + 1.dp

    val least = fwTabsRange(tabs).second
    val room = width - PageSide - if (onBack == null) PageSide else 61.dp
    val (named, wordy, gap) = listOf(Triple(true, true, 22.dp), Triple(true, true, 12.dp), Triple(true, false, 12.dp), Triple(false, false, 0.dp)).first { (named, wordy, gap) ->
        val taken = (if (named) widthOf(title, Fw.Title) + gap * 2 + 1.dp else 0.dp) + if (wordy) widthOf(word, TipsStyle) + TipsIcon + 16.dp else 48.dp
        !named || taken + least <= room
    }
    FwTopBar(
        title = title.takeIf { named },
        onBack = onBack,
        gap = gap,
        middle = { FwTabs(tabs, selected.ordinal, { onSelect(SettingsPane.entries[it]) }, Modifier.weight(1f)) },
        actions = { TipsButton(tips, word.takeIf { wordy }, onTips) },
    )
}

private val TipsStyle = Fw.RowTitle.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(630))
private val TipsIcon = 18.dp

@Composable
private fun TipsButton(on: Boolean, word: String?, onChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val label = stringResource(R.string.fw_set_show_tips)
    val ink = if (on) Fw.Sky else Fw.Ivory
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .toggleable(on, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterEnd,
    ) {
        // Its fill reaches out to the edge, so the word ends where the cards do.
        Row(
            Modifier
                .offset(x = 9.dp)
                .height(36.dp)
                .fwFocus(interaction, Fw.ButtonShape, lift = false)
                .then(if (on) Modifier.background(Fw.Selected, Fw.ButtonShape).border(1.dp, Fw.SelectedLine, Fw.ButtonShape) else Modifier)
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(FwIcons.Tips, contentDescription = null, tint = ink, modifier = Modifier.size(TipsIcon))
            word?.let { Text(it, style = TipsStyle.copy(color = ink), maxLines = 1) }
        }
    }
}

@Composable
private fun NextPlayPill(modifier: Modifier) {
    Row(
        modifier
            .heightIn(min = 26.dp)
            .background(Fw.Selected, Fw.Pill)
            .border(1.dp, Fw.SelectedLine, Fw.Pill)
            .padding(horizontal = 14.dp, vertical = 2.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(FwIcons.Check, contentDescription = null, tint = Fw.Sky, modifier = Modifier.size(16.dp))

        Text(stringResource(R.string.fw_set_next_play), style = Fw.Data.copy(color = Fw.SkyText), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The label of a group of cards. Its [tip] stands beside it, so it takes no height of its own. */
@Composable
internal fun SettingsHeading(title: String, tip: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title.uppercase(), style = Fw.Label, modifier = Modifier.semantics { heading() })

        // Always takes its height, so turning tips on moves nothing.
        val shown = if (LocalTips.current) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}
        if (tip != null) Text(tip, style = Fw.Data, modifier = shown, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** An explanation too long for a tip. Only for the end of a page, where it moves nothing. */
@Composable
internal fun SettingsNote(text: String) {
    if (LocalTips.current) Text(text, style = Fw.Secondary)
}

/** Whether the cards of a [SettingsPair] go under each other. */
@Composable
internal fun isOneColumn() = isNarrowSettings()

/** Two cards of the same height beside each other, or one under the other in [isOneColumn]. */
@Composable
internal fun SettingsPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (isOneColumn()) {
        first()
        second()
        return
    }
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { first() }

        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) { second() }
    }
}

/** [FwSwitchRow] with a drawing above its title. New rows without one use that directly. */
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
    if (art == null) return FwSwitchRow(title, checked, onChange, modifier, tip = tip, subtitle = subtitle, icon = icon)

    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .fwFocus(interaction, Fw.CardShape, lift = false)
            .fwCard()
            .toggleable(checked, interaction, indication = null, role = Role.Switch, onValueChange = onChange),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        art()

        Row(Modifier.padding(horizontal = 14.dp)) {
            FwSwitchRow(title, checked, onChange, Modifier.focusProperties { canFocus = false }.clearAndSetSemantics { text = AnnotatedString(title) }, tip = tip, subtitle = subtitle, icon = icon, card = false)
        }
    }
}

/** The name of a page, its way back and its one [action], which go in the bar of [SettingsScreen]. Alone, it is a bar itself. */
@Composable
internal fun SettingsPageHeader(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    val bar = LocalPageBar.current ?: return FwTopBar(title, onBack) { action() }
    SideEffect {
        bar.title = title
        bar.action = action
    }
    DisposableEffect(bar) {
        onDispose {
            bar.title = null
            bar.action = {}
        }
    }
}

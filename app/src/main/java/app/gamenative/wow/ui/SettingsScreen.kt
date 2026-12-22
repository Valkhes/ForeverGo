package app.gamenative.wow.ui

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
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.FwSettingRow

@Composable
internal fun FwSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), style = Fw.Label)
        content()
    }
}

private enum class SettingsPane(@StringRes val label: Int) {
    App(R.string.fw_app),
    Game(R.string.fw_settings_game),
    Storage(R.string.fw_storage),
    Controls(R.string.fw_controls),
    Graphics(R.string.fw_settings_graphics),
    Troubleshooting(R.string.fw_troubleshooting),
    About(R.string.fw_about),
}

/** The pages a category opens. TOUCH, DEVICE_REPORT and APP_LANGUAGE take the whole screen, the others the space beside the categories. */
internal enum class SettingsPage { DRIVER, FRAME_GEN, TOUCH, GESTURES, CONTROLLER, KEYBOARD, GAME_LANGUAGE, BACKUPS, STORAGE_COPY, STORAGE_COPIES, DEVICE_REPORT, APP_LANGUAGE, CREDITS }

@Composable
fun SettingsScreen(
    launcher: LauncherController,
    onBack: () -> Unit,
    onOpenControllerTest: () -> Unit = {},
    onShowTour: () -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    BackHandler(enabled = page != null) { page = null }
    var selectedName by rememberSaveable { mutableStateOf(SettingsPane.App.name) }
    val panes = SettingsPane.entries
    val selected = panes.firstOrNull { it.name == selectedName } ?: panes.first()
    val paneWidth = if (LocalConfiguration.current.screenWidthDp < 720) 140.dp else 168.dp
    Column(Modifier.fillMaxSize().background(Fw.Ground)) {
        when (page) {
            SettingsPage.TOUCH -> TouchControlsPage(onClose = { page = null })
            SettingsPage.DEVICE_REPORT -> DeviceTestPage(onClose = { page = null })
            SettingsPage.APP_LANGUAGE -> AppLanguagePage(onClose = { page = null })
            else -> Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(paneWidth).fillMaxHeight().padding(horizontal = 8.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.fw_settings),
                            style = Fw.Title.copy(fontSize = 18.sp),
                            modifier = Modifier.padding(start = 10.dp).weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        panes.forEach { pane ->
                            SettingsCategoryButton(
                                label = stringResource(pane.label),
                                selected = pane == selected,
                                dot = pane == SettingsPane.App && launcher.appUpdate != null,
                                onClick = {
                                    selectedName = pane.name
                                    page = null
                                },
                            )
                        }
                    }
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Fw.Rule))
                val scroll = rememberScrollState()
                LaunchedEffect(selected.name, page) { scroll.scrollTo(0) }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (page) {
                        SettingsPage.DRIVER -> DriverPage(launcher, onBack = { page = null })
                        SettingsPage.FRAME_GEN -> FrameGenerationPage(launcher, onBack = { page = null })
                        null -> when (selected) {
                            SettingsPane.App -> {
                                AppSection(launcher)
                                StartOnOpenRow()
                                AppLanguageRow(onOpen = { page = SettingsPage.APP_LANGUAGE })
                            }
                            SettingsPane.Game -> {
                                RegionSection(launcher)
                                LanguageSection(launcher)
                            }
                            SettingsPane.Storage -> StorageSection(launcher)
                            SettingsPane.Controls -> {
                                ControlsSection()
                                PhysicalKeyboardSection()
                                MicrophoneSection()
                                PaddlesSection()
                                FwSettingRow(
                                    title = stringResource(R.string.fw_touch_controls),
                                    subtitle = stringResource(R.string.fw_touch_controls_subtitle),
                                    onClick = { page = SettingsPage.TOUCH },
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Fw.Ash)
                                }
                                FwSettingRow(title = stringResource(R.string.fw_tour_again), onClick = onShowTour)
                                FwSection(stringResource(R.string.fw_device)) {
                                    Text(stringResource(R.string.fw_gpu_profile, launcher.gpu.edition), style = Fw.Data)
                                }
                            }
                            SettingsPane.Graphics -> GraphicsPane(launcher, onOpen = { page = it })
                            SettingsPane.Troubleshooting -> {
                                TroubleshootingSection(launcher, onOpenControllerTest, onOpenDeviceTest = { page = SettingsPage.DEVICE_REPORT })
                                LayoutBackupSection(launcher)
                            }
                            SettingsPane.About -> {
                                AboutSection()
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

/** The top of a page beside the categories. */
@Composable
internal fun SettingsPageHeader(title: String, onBack: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsBackButton(onBack)

        Text(title, style = Fw.Title.copy(fontSize = 18.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)

        action()
    }
}

@Composable
internal fun SettingsBackButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(44.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.fw_back),
            tint = Color(0xFFE6DCCB),
        )
    }
}

@Composable
private fun SettingsCategoryButton(label: String, selected: Boolean, dot: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .fwFocus(interaction, Fw.Shape, lift = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .background(if (selected) Color(0xFF213441) else Color.Transparent, Fw.Shape)
                .padding(start = 10.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                label,
                style = Fw.Heading.copy(fontSize = 13.sp, lineHeight = 16.sp, color = if (selected) Fw.Bone else Fw.Ash),
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (dot) Box(Modifier.size(7.dp).background(Fw.Accent, CircleShape))
        }
    }
}

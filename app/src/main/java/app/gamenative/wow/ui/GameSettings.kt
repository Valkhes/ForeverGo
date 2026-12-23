package app.gamenative.wow.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import java.text.SimpleDateFormat
import java.util.Locale
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow

import app.gamenative.wow.LayoutBackup
import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.GameRegion
import app.gamenative.wow.product.GameRegions
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.product.GameLanguage
import app.gamenative.wow.product.GameLanguages
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.ui.screen.wow.WoWLauncherState
import app.gamenative.wow.ui.components.FwChoiceRow
import app.gamenative.wow.ui.components.FwGroup
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.wow.ui.components.FwSwitchRow

/** Settings, Game. */
@Composable
internal fun GamePane(launcher: LauncherController, onOpen: (SettingsPage) -> Unit) {
    val gamePath = launcher.gamePath
    val product = launcher.files.product
    val language by produceState(GameLanguages.chosen, gamePath, product, launcher.isUpdating) {
        value = GameLanguages.chosen ?: withContext(Dispatchers.IO) { GameLanguage.fromCode(launcher.installedLanguage()) }
    }

    FwGroup {
        RegionSection(launcher)

        FwNavRow(
            stringResource(R.string.fw_game_language),
            { onOpen(SettingsPage.GAME_LANGUAGE) },
            value = language?.label,
            tip = stringResource(R.string.fw_set_language_tip),
            icon = FwIcons.Language,
        )
    }

    FwGroup {
        StartOnOpenRow()

        FwNavRow(
            stringResource(R.string.fw_layout_backups),
            { onOpen(SettingsPage.BACKUPS) },
            value = newestBackup(launcher),
            tip = stringResource(R.string.fw_set_backups_tip),
            icon = FwIcons.Layout,
        )
    }
}

/** What went wrong or stands in the way, under its row in a group. */
@Composable
internal fun GroupWarning(text: String) = Box(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) { WarningLine(text) }

/** The check of a chosen row. Its place is always kept. */
@Composable
internal fun RowCheck(on: Boolean) = Box(Modifier.size(19.dp)) {
    if (on) Icon(FwIcons.Checked, contentDescription = null, tint = Fw.Sky)
}

/** One language of a list, with its [code]. */
@Composable
internal fun LanguageRow(name: String, code: String, picked: Boolean, onPick: () -> Unit) = FwRow(picked, onPick, role = Role.RadioButton) {
    Text(name, style = Fw.RowTitle, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (code.isNotEmpty()) Text(code, style = Fw.Data)
    RowCheck(picked)
}

/** "Today, 14:20", in the app's language and the phone's clock. A name that isn't a date stays as [LayoutBackup.label] shows it. */
internal fun backupDay(context: Context, name: String): String {
    val made = runCatching { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(name) }.getOrNull() ?: return LayoutBackup.label(name)

    return DateUtils.getRelativeDateTimeString(context, made.time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, DateUtils.FORMAT_SHOW_TIME).toString()
}

/** When the newest layout backup was made: null without one, empty until it is read. */
@Composable
internal fun newestBackup(launcher: LauncherController): String? {
    val context = LocalContext.current
    val gameFolder = launcher.gameFolder()
    val newest by produceState<String?>("", gameFolder) {
        value = gameFolder?.let { withContext(Dispatchers.IO) { LayoutBackup.list(context, it) } }?.firstOrNull()?.let { backupDay(context, it) }
    }
    return newest
}

/** Settings, Region: the Battle.net region the game plays in, written as its portal at the next launch. */
@Composable
internal fun RegionSection(launcher: LauncherController) {
    val context = LocalContext.current
    val gamePath = launcher.gamePath
    val product = launcher.files.product
    // Where the game will log in: until a region is picked, that's the portal already in its Config.wtf (#46).
    var current by remember(gamePath, product) { mutableStateOf(GameRegions.chosen) }
    LaunchedEffect(gamePath, product) {
        val detected = withContext(Dispatchers.IO) {
            val branch = app.gamenative.wow.product.BuildInfo.read(File(gamePath))?.active(product)?.get("Branch")
            GameRegions.shown(branch, launcher.gamePortal())
        }
        if (GameRegions.chosen == null) current = detected
    }
    // An update in progress downloads the region it started with, so the region can't change under it.
    val locked = launcher.isUpdating
    val regions = GameRegion.entries
    val pick = pick@{ index: Int ->
        val region = regions[index]
        // Picking the region already shown still saves it when none was picked, so the game is set to it.
        if (launcher.isUpdating || (region == current && GameRegions.chosen != null)) return@pick
        GameRegions.save(context, region)
        current = region
        NextPlay.pending = true
        // Regions can be on different builds, so the install may now need an update.
        launcher.checkVersionStatus()
    }
    Column {
        FwChoiceRow(stringResource(R.string.fw_region), regions.map { regionLabel(it) }, regions.indexOf(current), pick, tip = stringResource(R.string.fw_set_region_tip), icon = FwIcons.Region, enabled = !locked)

        if (locked) GroupWarning(stringResource(R.string.fw_you_can_change_the_region_once_the))
    }
}

/**
 * Settings, Game language: the language of the game's text and voices (#63). A pick the install doesn't have yet
 * offers a download, a repair in that language; the game starts in it once that's done.
 */
@Composable
internal fun GameLanguagePage(launcher: LauncherController, onBack: () -> Unit) {
    val context = LocalContext.current
    val gamePath = launcher.gamePath
    val product = launcher.files.product
    val isUpdating = launcher.isUpdating
    var installed by remember(gamePath, product, isUpdating) { mutableStateOf<String?>(null) }
    var installedLoaded by remember(gamePath, product, isUpdating) { mutableStateOf(false) }
    var current by remember(gamePath, product, isUpdating) { mutableStateOf(GameLanguages.chosen) }
    LaunchedEffect(gamePath, product, isUpdating) {
        val detected = withContext(Dispatchers.IO) { launcher.installedLanguage() }
        installed = detected
        installedLoaded = true
        if (GameLanguages.chosen == null) current = GameLanguage.fromCode(detected)
    }
    val needsDownload = installedLoaded && current != null && !current!!.code.equals(installed, ignoreCase = true)
    SettingsPageHeader(stringResource(R.string.fw_game_language), onBack)

    Text(stringResource(R.string.fw_game_language_explanation), style = Fw.Secondary)

    val languages = GameLanguage.entries.map<GameLanguage, @Composable () -> Unit> { option ->
        {
            LanguageRow(option.label, option.code, option == current) {
                if (launcher.isUpdating) return@LanguageRow
                GameLanguages.save(context, option)
                current = option
                NextPlay.pending = true
            }
        }
    }
    CardGrid(languages, Modifier.selectableGroup())

    if (launcher.isUpdating) {
        Text(launcher.updateStatusText, style = Fw.Secondary)
    } else if (needsDownload) {
        FwButton(stringResource(R.string.fw_download_language, current!!.label), { launcher.downloadLanguage() }, icon = FwIcons.Download, enabled = !launcher.busy)
    }

    launcher.errorMessage?.let { WarningLine(it) }
}

@Composable
internal fun regionLabel(region: GameRegion): String = stringResource(when (region) {
    GameRegion.US -> R.string.fw_region_us
    GameRegion.EU -> R.string.fw_region_eu
    GameRegion.KR -> R.string.fw_region_kr
    GameRegion.TW -> R.string.fw_region_tw
})

/** Settings, Game: whether opening the app also starts the game. */
@Composable
internal fun StartOnOpenRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(WoWLauncherState.startsOnOpen(context)) }
    fun change(next: Boolean) {
        on = next
        WoWLauncherState.setStartsOnOpen(context, next)
    }
    FwSwitchRow(stringResource(R.string.fw_start_on_open), on, ::change, tip = stringResource(R.string.fw_set_start_tip), icon = FwIcons.Auto)
}

/** Settings, Layout backups: put back the Edit Mode layouts and keybinds the app saved before a launch. */
@Composable
internal fun BackupsPage(launcher: LauncherController, onBack: () -> Unit) {
    SettingsPageHeader(stringResource(R.string.fw_layout_backups), onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameFolder = launcher.gameFolder() ?: return Text(stringResource(R.string.fw_layout_backups_none), style = Fw.Secondary)
    var backups by remember(gameFolder) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(gameFolder) {
        backups = withContext(Dispatchers.IO) { LayoutBackup.list(context, gameFolder) }
    }
    var confirming by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<LayoutBackup.Restore?>(null) }
    Text(stringResource(R.string.fw_layout_backups_explanation, LayoutBackup.KEEP), style = Fw.Secondary)

    // Over the list, or it would come up below the last backup.
    val (outcome, color) = when (result) {
        LayoutBackup.Restore.DONE -> R.string.fw_restore_done to Fw.Ok
        LayoutBackup.Restore.GAME_RUNNING -> R.string.fw_restore_game_running to Fw.Warn
        LayoutBackup.Restore.MISSING -> R.string.fw_restore_failed to Fw.Warn
        null -> null to Fw.Ash
    }
    if (outcome != null) Text(stringResource(outcome), style = Fw.Secondary.copy(color = color), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

    if (backups?.isEmpty() == true) Text(stringResource(R.string.fw_layout_backups_none), style = Fw.Secondary)

    if (!backups.isNullOrEmpty()) FwGroup {
        backups.orEmpty().forEach { name ->
            val label = LayoutBackup.label(name)
            val restore = stringResource(R.string.fw_restore)
            FwSettingRow(backupDay(context, name), subtitle = label, icon = FwIcons.Layout) {
                FwButton(restore, { confirming = name }, Modifier.semantics { contentDescription = "$restore, $label" }, kind = FwButtonKind.Ghost, small = true)
            }
        }
    }

    confirming?.let { name ->
        FwDialog(
            title = stringResource(R.string.fw_restore_backup_title, LayoutBackup.label(name)),
            message = stringResource(R.string.fw_restore_backup_message),
            confirm = stringResource(R.string.fw_restore),
            onConfirm = {
                confirming = null
                scope.launch {
                    result = withContext(Dispatchers.IO) { runCatching { LayoutBackup.restore(context, gameFolder, name) }.getOrDefault(LayoutBackup.Restore.MISSING) }
                    backups = withContext(Dispatchers.IO) { LayoutBackup.list(context, gameFolder) }
                }
            },
            onDismiss = { confirming = null },
            destructive = true,
        )
    }
}

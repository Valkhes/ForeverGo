package app.gamenative.wow.ui

import android.content.Context
import android.text.format.DateUtils
import java.text.SimpleDateFormat
import java.util.Locale
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.selection.selectableGroup

import app.gamenative.wow.LayoutBackup
import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.GameRegion
import app.gamenative.wow.product.GameRegions
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.FwPickCard
import app.gamenative.wow.product.GameLanguage
import app.gamenative.wow.product.GameLanguages
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.ui.screen.wow.WoWLauncherState

/** Settings, Game. */
@Composable
internal fun GamePane(launcher: LauncherController, onOpen: (SettingsPage) -> Unit) {
    val gamePath = launcher.gamePath
    val product = launcher.files.product
    val language by produceState(GameLanguages.chosen, gamePath, product, launcher.isUpdating) {
        value = GameLanguages.chosen ?: withContext(Dispatchers.IO) { GameLanguage.fromCode(launcher.installedLanguage()) }
    }

    RegionSection(launcher)

    FwNavRow(
        stringResource(R.string.fw_game_language),
        { onOpen(SettingsPage.GAME_LANGUAGE) },
        value = language?.label,
        tip = stringResource(R.string.fw_set_language_tip),
        icon = FwIcons.Language,
    )

    StartOnOpenRow()

    FwNavRow(
        stringResource(R.string.fw_layout_backups),
        { onOpen(SettingsPage.BACKUPS) },
        value = newestBackup(launcher),
        tip = stringResource(R.string.fw_set_backups_tip),
        icon = FwIcons.Layout,
    )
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
    SettingsHeading(stringResource(R.string.fw_region), stringResource(R.string.fw_set_region_tip))

    Row(Modifier.padding(bottom = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GameRegion.entries.forEach { r ->
            FwPickCard(
                title = r.name,
                selected = r == current,
                onClick = {
                    // Picking the region already shown still saves it when none was picked, so the game is set to it.
                    if (launcher.isUpdating || (r == current && GameRegions.chosen != null)) return@FwPickCard
                    GameRegions.save(context, r)
                    current = r
                    NextPlay.pending = true
                    // Regions can be on different builds, so the install may now need an update.
                    launcher.checkVersionStatus()
                },
                modifier = Modifier.weight(1f).heightIn(min = 72.dp).then(if (locked) Modifier.alpha(0.5f).semantics { disabled() } else Modifier),
                line = regionLabel(r),
                tall = true,
                titleSize = 20.sp,
            )
        }
    }

    if (locked) Text(stringResource(R.string.fw_you_can_change_the_region_once_the), style = Fw.Secondary.copy(color = Fw.Warn))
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

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.fw_game_language_explanation), style = Fw.Secondary)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GameLanguage.entries.forEach { l ->
                FwRow(selected = l == current, onClick = {
                    if (launcher.isUpdating) return@FwRow
                    GameLanguages.save(context, l)
                    current = l
                    NextPlay.pending = true
                }, modifier = Modifier.semantics {
                    role = Role.RadioButton
                    selected = l == current
                }) {
                    Text(l.label, style = Fw.Text, modifier = Modifier.weight(1f))
                    Text(l.code, style = Fw.Data.copy(color = Fw.Ash))
                    if (l == current) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
                }
            }
        }
        if (launcher.isUpdating) {
            Text(launcher.updateStatusText, style = Fw.Secondary)
        } else if (needsDownload) {
            FwButton(stringResource(R.string.fw_download_language, current!!.label), { launcher.downloadLanguage() }, enabled = !launcher.busy)
        }
        launcher.errorMessage?.let { Text(it, style = Fw.Secondary.copy(color = Fw.Warn)) }
    }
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
    SettingsSwitchCard(stringResource(R.string.fw_start_on_open), on, ::change, tip = stringResource(R.string.fw_set_start_tip), icon = FwIcons.Auto)
}

/** Settings, Layout backups: put back the Edit Mode layouts and keybinds the app saved before a launch. */
@Composable
internal fun BackupsPage(launcher: LauncherController, onBack: () -> Unit) {
    SettingsPageHeader(stringResource(R.string.fw_layout_backups), onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameFolder = launcher.gameFolder() ?: return Text(stringResource(R.string.fw_layout_backups_none), style = Fw.Secondary)
    var backups by remember(gameFolder) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(gameFolder) {
        backups = withContext(Dispatchers.IO) { LayoutBackup.list(context, gameFolder) }
    }
    var picking by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<LayoutBackup.Restore?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.fw_layout_backups_explanation, LayoutBackup.KEEP), style = Fw.Secondary)
        if (backups.isEmpty()) Text(stringResource(R.string.fw_layout_backups_none), style = Fw.Secondary)
        FwButton(stringResource(R.string.fw_restore_last_backup), { confirming = backups.first() }, kind = FwButtonKind.Ghost, enabled = backups.isNotEmpty())
        FwButton(stringResource(R.string.fw_restore_from), { picking = true }, kind = FwButtonKind.Ghost, enabled = backups.isNotEmpty())
        when (result) {
            LayoutBackup.Restore.DONE -> Text(stringResource(R.string.fw_restore_done), style = Fw.Secondary.copy(color = Fw.Brass))
            LayoutBackup.Restore.GAME_RUNNING -> Text(stringResource(R.string.fw_restore_game_running), style = Fw.Secondary.copy(color = Fw.Warn))
            LayoutBackup.Restore.MISSING -> Text(stringResource(R.string.fw_restore_failed), style = Fw.Secondary.copy(color = Fw.Warn))
            null -> Unit
        }
    }
    if (picking) {
        FwDialog(
            title = stringResource(R.string.fw_restore_from),
            message = stringResource(R.string.fw_restore_pick),
            confirm = stringResource(R.string.fw_close),
            onConfirm = { picking = false },
            onDismiss = { picking = false },
            dismiss = null,
        ) {
            Column {
                backups.forEach { name ->
                    FwButton(LayoutBackup.label(name), {
                        picking = false
                        confirming = name
                    }, kind = FwButtonKind.Ghost, modifier = Modifier.fillMaxWidth())
                }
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

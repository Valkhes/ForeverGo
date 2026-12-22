package app.gamenative.wow.ui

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
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.rememberCoroutineScope

import app.gamenative.wow.LayoutBackup
import app.gamenative.R
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.product.GameRegion
import app.gamenative.wow.product.GameRegions
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.product.GameLanguage
import app.gamenative.wow.product.GameLanguages
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow
import app.gamenative.ui.screen.wow.WoWLauncherState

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
    FwSection(stringResource(R.string.fw_region)) {
        Text(stringResource(R.string.fw_the_battle_net_region_you_play_in), style = Fw.Secondary)
        // An update in progress downloads the region it started with, so the region can't change under it.
        if (launcher.isUpdating) Text(stringResource(R.string.fw_you_can_change_the_region_once_the), style = Fw.Secondary.copy(color = Fw.Warn))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GameRegion.entries.forEach { r ->
                FwRow(selected = r == current, onClick = {
                    // Picking the region already shown still saves it when none was picked, so the game is set to it.
                    if (launcher.isUpdating || (r == current && GameRegions.chosen != null)) return@FwRow
                    GameRegions.save(context, r)
                    current = r
                    // Regions can be on different builds, so the install may now need an update.
                    launcher.checkVersionStatus()
                }) {
                    Text(regionLabel(r), style = Fw.Text, modifier = Modifier.weight(1f))
                    Text(r.portal, style = Fw.Data.copy(color = Fw.Ash))
                    if (r == current) Text(stringResource(R.string.fw_selected), style = Fw.Data.copy(color = Fw.Brass))
                }
            }
        }
    }
}

/**
 * Settings, Game language: the language of the game's text and voices (#63). A pick the install doesn't have yet
 * offers a download, a repair in that language; the game starts in it once that's done.
 */
@Composable
internal fun LanguageSection(launcher: LauncherController) {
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
    FwSection(stringResource(R.string.fw_game_language)) {
        Text(stringResource(R.string.fw_game_language_explanation), style = Fw.Secondary)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GameLanguage.entries.forEach { l ->
                FwRow(selected = l == current, onClick = {
                    if (launcher.isUpdating) return@FwRow
                    GameLanguages.save(context, l)
                    current = l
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

/** Settings, App: whether opening the app also starts the game. */
@Composable
internal fun StartOnOpenRow() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(WoWLauncherState.startsOnOpen(context)) }
    fun change(next: Boolean) {
        on = next
        WoWLauncherState.setStartsOnOpen(context, next)
    }
    FwSettingRow(
        title = stringResource(R.string.fw_start_on_open),
        subtitle = stringResource(R.string.fw_start_on_open_hint),
        onClick = { change(!on) },
    ) {
        FwSwitch(on, { change(it) }, enabled = true)
    }
}

/** Settings, Troubleshooting: put back the Edit Mode layouts and keybinds the app saved before a launch. */
@Composable
internal fun LayoutBackupSection(launcher: LauncherController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gameFolder = launcher.gameFolder() ?: return
    var backups by remember(gameFolder) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(gameFolder) {
        backups = withContext(Dispatchers.IO) { LayoutBackup.list(context, gameFolder) }
    }
    var picking by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<LayoutBackup.Restore?>(null) }
    FwSection(stringResource(R.string.fw_layout_backups)) {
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

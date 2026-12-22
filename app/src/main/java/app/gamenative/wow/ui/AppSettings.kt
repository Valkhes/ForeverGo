package app.gamenative.wow.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.text.font.FontWeight

import app.gamenative.R
import app.gamenative.BuildConfig
import app.gamenative.PrefManager
import app.gamenative.utils.LocaleHelper
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.ui.components.FwRow
import app.gamenative.wow.ui.components.FwIcons
import app.gamenative.wow.ui.components.FwNavRow
import app.gamenative.wow.ui.components.Links
import app.gamenative.utils.renderReleaseNotes
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwProgress
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow

/** Settings, App. */
@Composable
internal fun AppPane(launcher: LauncherController, onShowTour: () -> Unit, onOpen: (SettingsPage) -> Unit) {
    val context = LocalContext.current

    VersionCard(launcher)

    AppLanguageRow(onOpen = { onOpen(SettingsPage.APP_LANGUAGE) })

    FwNavRow(stringResource(R.string.fw_set_tour), onShowTour, tip = stringResource(R.string.fw_set_tour_tip), icon = FwIcons.Help)

    FwNavRow(stringResource(R.string.fw_set_made_by), { Links.open(context, AUTHOR_LINKS.first().second) }, tip = stringResource(R.string.fw_set_made_by_tip), icon = FwIcons.Heart)

    FwNavRow(stringResource(R.string.fw_set_credits), { onOpen(SettingsPage.CREDITS) }, tip = stringResource(R.string.fw_set_credits_tip), icon = FwIcons.Report)
}

/** The app's version and everything about its update. */
@Composable
private fun VersionCard(launcher: LauncherController) {
    val update = launcher.appUpdate
    val version = "v${BuildConfig.VERSION_NAME}"
    val state = when {
        update != null -> stringResource(R.string.fw_version_1_s_is_available, update.version)
        launcher.appUpdateCheckFailed -> stringResource(R.string.fw_couldn_t_reach_github_to_check_for)
        else -> stringResource(R.string.fw_set_up_to_date)
    }
    Column(Modifier.fillMaxWidth().background(Fw.Dialog, Fw.RowShape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp).background(Fw.Selected, Fw.RowShape), contentAlignment = Alignment.Center) {
                Icon(FwIcons.Game, contentDescription = null, tint = Fw.Brass, modifier = Modifier.size(30.dp))
            }

            Column(Modifier.weight(1f)) {
                Text("ForeverGo", style = Fw.Title.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700)))

                if (update == null && !launcher.appUpdateCheckFailed) {
                    Text("$version · $state", style = Fw.Secondary)
                } else {
                    Text(version, style = Fw.Secondary)
                    Text(state, style = Fw.Secondary.copy(color = if (update != null) Fw.Brass else Fw.Warn))
                }
            }

            when {
                update == null -> FwButton(stringResource(R.string.fw_set_check_updates), launcher::checkAppUpdate, kind = FwButtonKind.Ghost)
                !launcher.isDownloadingAppUpdate ->
                    FwButton(if (launcher.downloadedApk?.exists() == true) stringResource(R.string.fw_install_update) else stringResource(R.string.fw_update_app), launcher::performAppUpdate)
            }
        }

        if (update == null) return@Column
        if (launcher.isDownloadingAppUpdate) {
            Text(stringResource(R.string.fw_app_update_progress, (launcher.appUpdateProgress * 100).toInt()), style = Fw.Data)
            FwProgress(launcher.appUpdateProgress)
        }
        if (update.notes.isNotBlank()) Text(renderReleaseNotes(update.notes), style = Fw.Secondary)
    }
}

/** Settings, App: compact entry showing the active app language and opening [AppLanguagePage]. */
@Composable
internal fun AppLanguageRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val current = remember {
        PrefManager.init(context.applicationContext)
        LocaleHelper.normalizeLanguageCode(PrefManager.appLanguage)
    }
    val currentLabel = if (current.isEmpty()) {
        stringResource(R.string.fw_app_language_system)
    } else {
        LocaleHelper.getLanguageDisplayName(current)
    }
    FwNavRow(stringResource(R.string.fw_app_language), onOpen, value = currentLabel, tip = stringResource(R.string.fw_set_app_language_tip), icon = FwIcons.Language)
}

/** Settings › App › App language: full-screen picker matching [TouchControlsPage], 2 columns on landscape phones. */
@Composable
internal fun AppLanguagePage(onClose: () -> Unit, onLanguageApplied: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var current by remember {
        PrefManager.init(context.applicationContext)
        mutableStateOf(LocaleHelper.normalizeLanguageCode(PrefManager.appLanguage))
    }
    var applying by remember { mutableStateOf(false) }
    val entries = remember { LocaleHelper.SUPPORTED_LANGUAGES.entries.toList() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(onClose)
            Text(
                stringResource(R.string.fw_app_language),
                style = Fw.Title.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${stringResource(R.string.fw_settings)} › ${stringResource(R.string.fw_app)}",
                style = Fw.Data,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            val columns = if (maxWidth >= 520.dp) 2 else 1
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.fw_app_language_explanation), style = Fw.Secondary)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entries.chunked(columns).forEach { rowEntries ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowEntries.forEach { (code, name) ->
                                val selected = code == current
                                val label = if (code.isEmpty()) stringResource(R.string.fw_app_language_system) else name
                                FwRow(
                                    selected = selected,
                                    onClick = {
                                        if (applying || selected) return@FwRow
                                        applying = true
                                        current = code
                                        scope.launch {
                                            PrefManager.setAppLanguage(code)
                                            onClose()
                                            if (onLanguageApplied != null) {
                                                onLanguageApplied()
                                                applying = false
                                            } else {
                                                context.findActivity()?.recreate() ?: run { applying = false }
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        label,
                                        style = Fw.Text,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (code.isNotEmpty()) Text(code, style = Fw.Data.copy(color = Fw.Ash))
                                    if (selected) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = stringResource(R.string.fw_selected),
                                            tint = Fw.Brass,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (rowEntries.size < columns) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val SOURCE_URL = "https://github.com/racha/ForeverGo"

// Shown in Credits and licenses; URLs mirror THIRD_PARTY_NOTICES.
private val AUTHOR_LINKS = listOf(
    "GitHub" to "https://github.com/racha",
    "CurseForge" to "https://www.curseforge.com/members/houselegend/projects",
)

private val UPSTREAM_PROJECTS = listOf(
    "WoW Foreverywhere" to "https://github.com/YoruDev-Ryland/WoWForeverywhere",
    "wow-forever-android" to "https://github.com/jaredgei/wow-forever-android",
    "GameNative" to "https://github.com/utkarshdalal/GameNative",
    "Winlator" to "https://github.com/brunodev85/winlator",
    "ZeroFG" to "https://github.com/ZeroFGLabs/ZeroFG",
    "WinNative (WFG)" to "https://github.com/WinNative-Emu/WinNative",
)

/** Settings, App, Credits and licenses. */
@Composable
internal fun CreditsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val link: @Composable (Pair<String, String>) -> Unit = { (title, url) ->
        FwSettingRow(title, subtitle = url.removePrefix("https://"), card = true, onClick = { Links.open(context, url) }) {
            Icon(FwIcons.Next, contentDescription = null, tint = Fw.Bone, modifier = Modifier.size(18.dp))
        }
    }
    SettingsPageHeader(stringResource(R.string.fw_set_credits), onBack)

    SettingsHeading(stringResource(R.string.fw_about_made_by))

    SettingsPair({ link(AUTHOR_LINKS[0]) }, { link(AUTHOR_LINKS[1]) })

    link(stringResource(R.string.fw_source_code_on_github) to SOURCE_URL)

    SettingsHeading(stringResource(R.string.fw_about_built_on))

    Text(stringResource(R.string.fw_about_built_on_note), style = Fw.Secondary)

    UPSTREAM_PROJECTS.chunked(2).forEach { (first, second) -> SettingsPair({ link(first) }, { link(second) }) }

    Text(stringResource(R.string.fw_about_project), style = Fw.Secondary)
}

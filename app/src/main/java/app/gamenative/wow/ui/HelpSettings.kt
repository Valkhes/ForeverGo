package app.gamenative.wow.ui

import java.io.File
import timber.log.Timber
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.foundation.focusable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.interaction.MutableInteractionSource

import app.gamenative.R
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import android.graphics.Bitmap
import app.gamenative.wow.ui.theme.Fw
import app.gamenative.wow.debug.DebugLog
import app.gamenative.wow.debug.DebugMark
import app.gamenative.wow.debug.DebugSessions
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.debug.DeviceTestReport
import app.gamenative.wow.ui.components.FwChip
import app.gamenative.wow.ui.components.fwFocus
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwSwitch
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwSettingRow

/** Settings, Troubleshooting: the controller test, the device test report, debug logging and a debug report for the maintainers. */
@Composable
internal fun TroubleshootingSection(launcher: LauncherController, onOpenControllerTest: () -> Unit, onOpenDeviceTest: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logging by remember { mutableStateOf(DebugLog.isEnabled(context)) }
    var deleting by remember { mutableStateOf(false) }
    var marks by remember { mutableStateOf(emptyList<File>()) }
    var building by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { marks = withContext(Dispatchers.IO) { DebugMark.pictures(context) } }
    FwSection(stringResource(R.string.fw_troubleshooting)) {
        Text(stringResource(R.string.fw_if_a_button_doesn_t_work_in), style = Fw.Secondary)
        FwButton(stringResource(R.string.fw_controller_test), onOpenControllerTest, kind = FwButtonKind.Ghost)
        Text(stringResource(R.string.fw_device_test_explanation), style = Fw.Secondary)
        FwButton(stringResource(R.string.fw_device_test), onOpenDeviceTest, kind = FwButtonKind.Ghost)
        FwSettingRow(stringResource(R.string.fw_debugging), subtitle = stringResource(R.string.fw_debugging_hint)) {
            FwSwitch(logging, { on ->
                DebugLog.setEnabled(context, on)
                logging = on
                deleting = !on
            })
        }

        if (marks.isNotEmpty()) MarkedPictures(marks)

        Text(stringResource(R.string.fw_debug_report_contents), style = Fw.Secondary)
        FwButton(if (building) stringResource(R.string.fw_preparing_report) else stringResource(R.string.fw_share_debug_report), {
            building = true
            failed = false
            scope.launch {
                val zip = withContext(Dispatchers.IO) {
                    runCatching { launcher.debugReport() }.onFailure { Timber.w(it, "Report failed") }.getOrNull()
                }
                building = false
                if (zip != null) DebugReport.share(context, zip) else failed = true
            }
        }, kind = FwButtonKind.Ghost, enabled = !building)
        if (failed) Text(stringResource(R.string.fw_couldn_t_put_the_report_together_try), style = Fw.Secondary.copy(color = Fw.Warn))

        FwButton(stringResource(R.string.fw_copy_diagnostics), {
            scope.launch { copied = copyText(context, withContext(Dispatchers.IO) { DebugReport.diagnostics(context) }) }
        }, kind = FwButtonKind.Ghost)

        if (copied) Text(stringResource(R.string.fw_diagnostics_copied), style = Fw.Secondary)
    }

    if (!deleting) return
    FwDialog(
        title = stringResource(R.string.fw_debug_delete_title),
        message = stringResource(R.string.fw_debug_delete_text),
        confirm = stringResource(R.string.fw_storage_delete),
        onConfirm = {
            deleting = false
            scope.launch {
                withContext(Dispatchers.IO) { DebugSessions.clear(context) }
                marks = emptyList()
            }
        },
        onDismiss = { deleting = false },
        dismiss = stringResource(R.string.fw_debug_keep),
        destructive = true,
    )
}

/** The pictures of the marked problems. They stay on the phone, for the player to show what went wrong. */
@Composable
private fun MarkedPictures(marks: List<File>) {
    Text(stringResource(R.string.fw_debug_pictures), style = Fw.Secondary)

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        marks.forEachIndexed { index, mark ->
            val picture by produceState<Bitmap?>(null, mark) { value = withContext(Dispatchers.IO) { DebugMark.preview(mark) } }
            Column(Modifier.width(168.dp)) {
                picture?.let { Image(it.asImageBitmap(), contentDescription = null, Modifier.fillMaxWidth().height(78.dp), contentScale = ContentScale.Crop) }

                Text(stringResource(R.string.fw_debug_picture, index + 1), style = Fw.Secondary)
            }
        }
    }
}

internal fun copyText(context: Context, text: String): Boolean {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("ForeverGo report", text))
    return true
}

/** An answer in the device test report. [report] is what the copied text says, in English for the maintainers. */
private class TestAnswer(@StringRes val label: Int, val report: String)

private val TEST_RESULTS = listOf(
    TestAnswer(R.string.fw_device_test_works, "Works"),
    TestAnswer(R.string.fw_device_test_partly, "Partly"),
    TestAnswer(R.string.fw_device_test_fails, "Doesn't work"),
)

private val TEST_HEAT = listOf(
    TestAnswer(R.string.fw_device_test_cool, "Cool"),
    TestAnswer(R.string.fw_device_test_warm, "Warm"),
    TestAnswer(R.string.fw_device_test_hot, "Hot"),
)

/** Troubleshooting, Device test report: the player's answers, the exact text to copy and two ways to copy it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceTestPage(onClose: () -> Unit) {
    val context = LocalContext.current
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var heat by rememberSaveable { mutableStateOf<String?>(null) }
    var notes by rememberSaveable { mutableStateOf("") }
    var copied by remember { mutableStateOf<Int?>(null) }
    val report by produceState<DeviceTestReport?>(null) { value = withContext(Dispatchers.IO) { DeviceTestReport.of(context) } }
    val text = remember(report, result, heat, notes) { report?.forDiscord(result, heat, notes) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(onClose)
            Text(
                stringResource(R.string.fw_device_test),
                style = Fw.Title.copy(fontSize = 18.sp),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(stringResource(R.string.fw_device_test_path), style = Fw.Data, modifier = Modifier.padding(end = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Fw.Rule))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.fw_device_test_hint), style = Fw.Secondary)
            TestAnswerRow(R.string.fw_device_test_result, TEST_RESULTS, result) { result = it }
            TestAnswerRow(R.string.fw_device_test_heat, TEST_HEAT, heat) { heat = it }
            OutlinedTextField(
                notes,
                { notes = it.take(DeviceTestReport.NOTES_LIMIT) },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.fw_device_test_notes)) },
                textStyle = Fw.Text,
                maxLines = 4,
            )
            CopiedText(R.string.fw_device_test_preview, text ?: stringResource(R.string.fw_preparing_report))
            CopiedText(R.string.fw_device_test_prompt, DeviceTestReport.ASSISTANT_PROMPT)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FwButton(stringResource(R.string.fw_device_test_copy), {
                    if (copyText(context, text.orEmpty())) copied = R.string.fw_device_test_copied
                }, enabled = text != null)
                FwButton(stringResource(R.string.fw_device_test_copy_ai), {
                    if (copyText(context, DeviceTestReport.ASSISTANT_PROMPT + "\n\n" + text)) copied = R.string.fw_device_test_copied_ai
                }, kind = FwButtonKind.Ghost, enabled = text != null)
            }
            copied?.let { message ->
                Text(
                    stringResource(message),
                    style = Fw.Secondary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

/** One question of the device test report. Picking the chosen answer again takes it back. */
@Composable
private fun TestAnswerRow(@StringRes label: Int, answers: List<TestAnswer>, picked: String?, onPick: (String?) -> Unit) {
    val question = stringResource(label)
    FwSection(question) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            answers.forEach { answer ->
                val name = stringResource(answer.label)
                val on = answer.report == picked
                FwChip(
                    name,
                    on,
                    { onPick(if (on) null else answer.report) },
                    Modifier.semantics {
                        selected = on
                        contentDescription = "$question, $name"
                    },
                )
            }
        }
    }
}

/** A text as it will be copied. It takes focus, so a controller can scroll to it. */
@Composable
private fun CopiedText(@StringRes label: Int, text: String) {
    val interaction = remember { MutableInteractionSource() }
    FwSection(stringResource(label)) {
        Text(
            text,
            style = Fw.Data,
            modifier = Modifier
                .fillMaxWidth()
                .fwFocus(interaction, Fw.CardShape, lift = false)
                .background(Fw.Stone, Fw.CardShape)
                .border(1.dp, Fw.Rule, Fw.CardShape)
                .focusable(interactionSource = interaction)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}

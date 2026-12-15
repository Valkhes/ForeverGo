package app.gamenative.wow.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsSetup
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.RecoveryChoice
import app.gamenative.wow.RecoveryPrompt
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.theme.Fw

/** The choices that could help, best first: the last working setup, then whichever of Automatic and System isn't what just failed. */
internal fun recoveryChoices(prompt: RecoveryPrompt): List<RecoveryChoice> {
    val failed = prompt.failed
    val onAutomatic = failed.wrapper == GraphicsWrapper.AUTO && failed.driver == null
    val onSystem = failed.effectiveDriver == GraphicsDrivers.SYSTEM
    return buildList {
        if (prompt.restore != null) add(RecoveryChoice.RESTORE)
        if (!onAutomatic) add(RecoveryChoice.AUTOMATIC)
        if (!onSystem) add(RecoveryChoice.SYSTEM)
        // Still worth having on Automatic: it also resets the advanced options.
        if (onAutomatic) add(RecoveryChoice.AUTOMATIC)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraphicsRecoveryDialog(prompt: RecoveryPrompt, onChoice: (RecoveryChoice) -> Unit) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val choices = recoveryChoices(prompt)
    FwDialog(
        title = stringResource(R.string.fw_recovery_title),
        message = stringResource(R.string.fw_recovery_message, prompt.exits),
        confirm = choiceLabel(choices.first()),
        onConfirm = { onChoice(choices.first()) },
        onDismiss = { onChoice(RecoveryChoice.KEEP) },
        dismiss = stringResource(R.string.fw_recovery_keep),
    ) {
        // Landscape phones are short: the details scroll and the main buttons stay in view.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.fw_recovery_current, setupLabel(prompt.failed)), style = Fw.Data)
            prompt.restore?.let { Text(stringResource(R.string.fw_recovery_last_working, setupLabel(it)), style = Fw.Data) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.drop(1).forEach { choice -> FwButton(choiceLabel(choice), { onChoice(choice) }, kind = FwButtonKind.Ghost) }
                FwButton(stringResource(R.string.fw_copy_diagnostics), {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("ForeverGo diagnostics", DebugReport.diagnostics(context)))
                    copied = clipboard != null
                }, kind = FwButtonKind.Ghost)
            }
            if (copied) Text(stringResource(R.string.fw_diagnostics_copied), style = Fw.Secondary)
        }
    }
}

@Composable
private fun choiceLabel(choice: RecoveryChoice) = stringResource(
    when (choice) {
        RecoveryChoice.RESTORE -> R.string.fw_recovery_restore
        RecoveryChoice.AUTOMATIC -> R.string.fw_recovery_automatic
        RecoveryChoice.SYSTEM -> R.string.fw_recovery_system
        RecoveryChoice.KEEP -> R.string.fw_recovery_keep
    },
)

/** Wrapper, driver and resolution, e.g. "Automatic · Turnip-V32 · 720p". */
@Composable
private fun setupLabel(setup: GraphicsSetup): String {
    val wrapper = stringResource(
        when (setup.wrapper) {
            GraphicsWrapper.AUTO -> R.string.fw_wrapper_automatic
            GraphicsWrapper.STANDARD -> R.string.fw_wrapper_standard
            GraphicsWrapper.GAMENATIVE -> R.string.fw_wrapper_gamenative
        },
    )
    return stringResource(R.string.fw_recovery_setup, wrapper, setup.effectiveDriver, RenderSize.fromKey(setup.resolution).label)
}

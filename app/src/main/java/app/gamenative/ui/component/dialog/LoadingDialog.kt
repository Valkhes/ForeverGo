package app.gamenative.ui.component.dialog

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.components.FwProgress
import app.gamenative.wow.ui.theme.Fw
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * @param progress A value between 0 and 1 (inclusive), if the value is below 0 then the bar is
 * displayed as indeterminate
 */
@Composable
fun LoadingDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit = {},
    progress: Float,
    message: String = "Loading...",
) {
    if (!visible) return

    FwDialog(title = message, message = null, confirm = null, onConfirm = {}, onDismiss = onDismissRequest, dismiss = null) {
        FwProgress(progress.takeIf { it >= 0 })
        if (progress >= 0) Text(min(100, (progress * 100.0).roundToInt()).toString() + "%", style = Fw.Data)
    }
}

@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL)
@Composable
private fun Preview_LoadingDialog() {
    PluviaTheme {
        LoadingDialog(
            visible = true,
            progress = .75f,
        )
    }
}

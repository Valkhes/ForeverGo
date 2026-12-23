package app.gamenative.ui.component.dialog

import android.content.res.Configuration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import app.gamenative.ui.theme.PluviaTheme
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwButtonKind
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.theme.Fw

@Composable
fun MessageDialog(
    visible: Boolean,
    onDismissRequest: (() -> Unit)? = null,
    onConfirmClick: (() -> Unit)? = null,
    onDismissClick: (() -> Unit)? = null,
    onActionClick: (() -> Unit)? = null,
    confirmBtnText: String = "Confirm",
    dismissBtnText: String = "Dismiss",
    actionBtnText: String? = null,
    title: String? = null,
    message: String? = null,
    useHtmlInMsg: Boolean = false,
) {
    if (!visible) return

    // A dialog with one button shows it as the main one, also when it only closes the dialog.
    val onlyDismiss = onConfirmClick == null && onDismissClick != null
    FwDialog(
        title = title.orEmpty(),
        message = message.takeUnless { useHtmlInMsg },
        confirm = if (onlyDismiss) dismissBtnText else confirmBtnText.takeIf { onConfirmClick != null },
        onConfirm = { (onConfirmClick ?: onDismissClick)?.invoke() },
        onDismiss = { onDismissRequest?.invoke() },
        dismiss = dismissBtnText.takeIf { onDismissClick != null && !onlyDismiss },
        onDismissButton = { onDismissClick?.invoke() },
    ) {
        if (useHtmlInMsg && message != null) {
            val link = SpanStyle(textDecoration = TextDecoration.Underline, color = Fw.Link)
            Text(AnnotatedString.fromHtml(message, linkStyles = TextLinkStyles(style = link)), style = Fw.Secondary.copy(lineHeight = 19.sp))
        }
        if (actionBtnText != null && onActionClick != null) FwButton(actionBtnText, onActionClick, kind = FwButtonKind.Ghost)
    }
}

@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL)
@Composable
private fun Preview_MessageDialog() {
    PluviaTheme {
        MessageDialog(
            visible = true,
            title = "Title",
            message = "Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed " +
                "do eiusmod tempor incididunt ut labore et dolore magna aliqua. " +
                "Ut enim ad minim veniam, quis nostrud exercitation ullamco " +
                "laboris nisi ut aliquip ex ea commodo consequat. Duis aute " +
                "irure dolor in reprehenderit in voluptate velit esse cillum " +
                "dolore eu fugiat nulla pariatur. Excepteur sint occaecat " +
                "cupidatat non proident, sunt in culpa qui officia deserunt " +
                "mollit anim id est laborum.",
            onDismissRequest = {},
            onDismissClick = {},
            onConfirmClick = {},
            onActionClick = {},
            actionBtnText = "Action",
        )
    }
}

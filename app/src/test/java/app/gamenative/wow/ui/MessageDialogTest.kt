package app.gamenative.wow.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.gamenative.ui.component.dialog.LoadingDialog
import app.gamenative.ui.component.dialog.MessageDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class MessageDialogTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theOnlyButtonCloses() {
        var closed = 0
        rule.setContent { MessageDialog(visible = true, onDismissClick = { closed++ }, dismissBtnText = "OK", title = "Title", message = "Message") }

        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
        rule.onNodeWithText("OK").performClick()
        rule.runOnIdle { assertEquals(1, closed) }
    }

    @Test
    fun everyButtonHasItsOwnAction() {
        val pressed = mutableListOf<String>()
        rule.setContent {
            MessageDialog(
                visible = true,
                onConfirmClick = { pressed += "Yes" },
                onDismissClick = { pressed += "No" },
                onActionClick = { pressed += "More" },
                confirmBtnText = "Yes",
                dismissBtnText = "No",
                actionBtnText = "More",
                title = "Title",
            )
        }

        listOf("More", "No", "Yes").forEach { rule.onNodeWithText(it).performClick() }
        rule.runOnIdle { assertEquals(listOf("More", "No", "Yes"), pressed) }
    }

    @Test
    fun loadingHasNoButtons() {
        rule.setContent { LoadingDialog(visible = true, progress = 0.4f, message = "Installing") }

        rule.onNodeWithText("Installing").assertIsDisplayed()
        rule.onNodeWithText("40%").assertIsDisplayed()
        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }
}

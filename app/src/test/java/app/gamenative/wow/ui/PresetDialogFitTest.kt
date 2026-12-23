package app.gamenative.wow.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import app.gamenative.R
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.ui.theme.ForeverGoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The graphics preset dialog on a landscape phone 832 x 384 dp, in every language. 330 dp is what the status and gesture bars
 * leave a dialog there.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text sizes.
@Config(sdk = [34])
class PresetDialogFitTest(private val language: String) {
    // Before the compose rule opens its activity.
    @get:Rule(order = 0)
    val screen = object : ExternalResource() {
        override fun before() = RuntimeEnvironment.setQualifiers("$language-w832dp-h330dp-land-xxhdpi")
    }

    @get:Rule(order = 1)
    val rule = createComposeRule()

    @Test
    fun fitsBeforeTheFirstStart() = check(R.string.fw_preset_apply_and_play, R.string.fw_preset_skip, R.string.fw_preset_dialog_message)

    @Test
    fun fitsInSettings() = check(R.string.fw_preset_apply, R.string.fw_cancel, null)

    @Test
    fun fitsBeforeTheFirstStartWithTheAddon() = check(R.string.fw_preset_apply_and_play, R.string.fw_preset_skip, R.string.fw_preset_dialog_message, overridden = true)

    @Test
    fun fitsInSettingsWithTheAddon() = check(R.string.fw_preset_apply, R.string.fw_cancel, null, overridden = true)

    private fun check(confirm: Int, dismiss: Int, message: Int?, overridden: Boolean = false) {
        val text = { id: Int -> RuntimeEnvironment.getApplication().getString(id) }
        rule.setContent {
            ForeverGoTheme { GraphicsPresetDialog(GpuProfile("", "", "", "", ""), text(confirm), text(dismiss), {}, {}, message = message?.let(text), overridden = overridden) }
        }
        rule.onAllNodesWithText(text(R.string.fw_preset_overridden)).assertCountEquals(if (overridden) 1 else 0)
        message?.let { rule.onAllNodesWithText(text(it)).assertCountEquals(if (overridden) 0 else 1) }
        val rows = listOf(R.string.fw_preset_minimum_desc, R.string.fw_preset_low_desc, R.string.fw_preset_medium_desc)
            .map { rule.onNode(hasText(text(it)) and hasClickAction()) }
        fun bounds() = rows.map { it.fetchSemanticsNode().boundsInRoot }

        val before = bounds()
        val scroll = rule.onNode(hasScrollAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
        assertEquals("scrolls", 0f, scroll!!.maxValue(), 0f)
        before.forEach { assertEquals("rows differ in height", before[0].height, it.height, 0f) }
        // One line each for the name and the text, and still a full target.
        assertEquals("row height", 48f, with(rule.density) { before[0].height.toDp() }.value, 0.6f)
        rows.forEach { row ->
            row.performClick()
            rule.waitForIdle()
            assertEquals("selecting moved a row", before, bounds())
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages() = listOf("en", "da", "de", "es", "fr", "it", "ja", "ko", "pl", "pt-rBR", "ro", "ru", "uk", "zh-rCN", "zh-rTW")
    }
}

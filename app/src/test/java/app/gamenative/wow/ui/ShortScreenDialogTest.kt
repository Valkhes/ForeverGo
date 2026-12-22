package app.gamenative.wow.ui

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.height
import androidx.test.platform.app.InstrumentationRegistry
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.GraphicsPreset
import app.gamenative.wow.GraphicsSetup
import app.gamenative.wow.GraphicsWrapper
import app.gamenative.wow.RecoveryPrompt
import app.gamenative.wow.ui.components.FwButton
import app.gamenative.wow.ui.components.FwDialog
import app.gamenative.wow.ui.theme.ForeverGoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dialogs on a landscape phone 384 dp high (S26 Ultra): nothing may end up out of reach. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text heights.
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class ShortScreenDialogTest {
    @get:Rule
    val rule = createComposeRule()
    private val adreno = GpuProfile("", "", "", "", "")
    private val mali = adreno.copy(isMali = true)

    @Before
    fun setUp() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    private fun showPresets(gpu: GpuProfile = adreno, onApply: (GraphicsPreset) -> Unit = {}) = rule.setContent {
        ForeverGoTheme { GraphicsPresetDialog(gpu, "Apply & Play", "Skip", onApply, onDismiss = {}, message = "You can change this later in Settings.") }
    }

    private fun assertWholeRowShown(title: String) {
        val row = rule.onNodeWithText(title, substring = true)
        val clipped = row.fetchSemanticsNode().boundsInRoot.height
        assertEquals("$title is cut off", with(rule.density) { row.getUnclippedBoundsInRoot().height.toPx() }, clipped, 1f)
    }

    private fun assertButtonsShown() {
        rule.onNodeWithText("Apply & Play").assertIsDisplayed()
        rule.onNodeWithText("Skip").assertIsDisplayed()
    }

    @Test
    fun everyPresetCanBePicked() {
        var applied: GraphicsPreset? = null
        showPresets(onApply = { applied = it })
        for ((title, preset) in listOf("Detailed" to GraphicsPreset.MEDIUM, "Fast" to GraphicsPreset.MINIMUM, "Balanced" to GraphicsPreset.LOW)) {
            rule.onNodeWithText(title, substring = true).performScrollTo().performClick()
            rule.waitForIdle()
            assertWholeRowShown(title)
            assertButtonsShown()
            rule.onNodeWithText("Apply & Play").performClick()
            assertEquals(preset, applied)
        }
    }

    @Test
    fun thePreselectedPresetIsVisible() {
        showPresets()
        rule.waitForIdle()
        assertWholeRowShown("Balanced")
        assertButtonsShown()
    }

    @Test
    fun startsAtTheTopWhenThePreselectedPresetFitsThere() {
        showPresets(mali)
        rule.waitForIdle()
        assertWholeRowShown("Fast")
    }

    @Test
    fun focusBringsARowIntoView() {
        showPresets()
        for (title in listOf("Fast", "Detailed", "Balanced")) {
            rule.onNodeWithText(title, substring = true).requestFocus().assertIsFocused()
            rule.waitForIdle()
            assertWholeRowShown(title)
        }
    }

    @Test
    fun aControllerGetsFromTheRowsToTheButtons() {
        lateinit var focus: FocusManager
        rule.setContent {
            ForeverGoTheme {
                FwDialog("Title", "Message ".repeat(80), "Confirm", {}, {}) {
                    focus = LocalFocusManager.current
                    FwButton("First", {})
                    FwButton("Last", {})
                }
            }
        }
        rule.onNodeWithText("First").requestFocus()
        rule.runOnIdle { assertTrue(focus.moveFocus(FocusDirection.Down)) }
        rule.onNodeWithText("Last").assertIsFocused().assertIsDisplayed()
        rule.runOnIdle { assertTrue(focus.moveFocus(FocusDirection.Down)) }
        assertTrue(listOf("Confirm", "Cancel").any { rule.onAllNodes(hasText(it) and isFocused()).fetchSemanticsNodes().isNotEmpty() })
    }

    @Test
    fun theRecoveryDialogScrollsAsOne() {
        val setup = GraphicsSetup(GraphicsWrapper.STANDARD, "Turnip", "Turnip", "", "720p")
        rule.setContent { ForeverGoTheme { GraphicsRecoveryDialog(RecoveryPrompt(setup, 2, setup.copy(driver = null))) {} } }
        rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().let { assertEquals(1, it.size) }
        rule.onNodeWithText("Copy diagnostics", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDialogThatFitsHasNothingToScroll() {
        rule.setContent { ForeverGoTheme { FwDialog("Title", "Short message", "OK", {}, {}) } }
        val range = rule.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, range.maxValue(), 0f)
    }
}

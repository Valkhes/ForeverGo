package app.gamenative.wow.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import app.gamenative.wow.ui.theme.ForeverGoTheme
import app.gamenative.wow.ui.theme.Fw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text heights.
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class FwComponentsTest {
    @get:Rule
    val rule = createComposeRule()

    private fun role(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun tipsMoveNoRow() {
        var tips by mutableStateOf(false)
        var font by mutableFloatStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalTips provides tips, LocalDensity provides Density(LocalDensity.current.density, font)) {
                ForeverGoTheme {
                    Column {
                        FwNavRow("Driver", {}, value = "Automatic", tip = "For crashes or glitches")
                        FwSettingRow("Vibration", tip = "Buzz on tap") { FwSwitch(true, {}) }
                        FwSettingRow("Card", tip = "A card with a switch", card = true) { FwSwitch(true, {}) }
                    }
                }
            }
        }
        val titles = listOf("Driver", "Vibration", "Card")
        val row = rule.onNodeWithText("Driver")
        fun rowHeight() = row.getUnclippedBoundsInRoot().height
        fun tops() = titles.map { rule.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot().top }

        listOf(1f, 1.5f).forEach { scale ->
            font = scale
            tips = false
            rule.waitForIdle()
            val (height, centred) = rowHeight() to tops()
            rule.onNodeWithText("Buzz on tap").assertDoesNotExist()

            tips = true
            rule.waitForIdle()
            assertEquals("row height at $scale", height, rowHeight())
            rule.onNodeWithText("Buzz on tap").assertExists()
            // Each title goes up by half a tip: had a row grown, the next titles would go down.
            centred.zip(tops()).forEach { (before, after) -> assertTrue("title at $scale: $before to $after", (before - after).value in 7f..13f) }
        }
        row.assert(role(Role.Button))
    }

    @Test
    fun aCardWithASwitchIs48High() {
        rule.setContent { ForeverGoTheme { FwSettingRow("Vibration", onClick = {}, tip = "Buzz on tap", card = true) { FwSwitch(true, {}) } } }
        rule.onNodeWithText("Vibration").assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun segmentsPickOneOrNone() {
        var picked by mutableStateOf(-1)
        rule.setContent { ForeverGoTheme { FwSegmented(listOf("30", "60"), picked, { picked = it }) } }
        listOf("30", "60").forEach { rule.onNodeWithText(it).assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsAtLeast(44.dp) }

        rule.onNodeWithText("60").performClick().assertIsSelected()
        rule.onNodeWithText("30").assertIsNotSelected()
    }

    @Test
    fun tilesSayWhatTheyAre() {
        var on by mutableStateOf(true)
        rule.setContent {
            ForeverGoTheme {
                Column {
                    FwTile("Stats", Icons.Filled.Keyboard, { on = !on }, on = on)
                    FwTile("Paste", Icons.Filled.Keyboard, {})
                    FwTile("Voice", Icons.Filled.Keyboard, {}, on = false, enabled = false)
                }
            }
        }
        rule.onNodeWithText("Stats").assertIsOn().assert(role(Role.Switch)).performClick().assertIsOff()
        rule.onNodeWithText("Paste").assertIsEnabled().assert(role(Role.Button))
        rule.onNodeWithText("Voice").assertIsNotEnabled()
    }

    @Test
    fun aPickCardIsARadioButton() {
        var picked by mutableStateOf(false)
        rule.setContent { ForeverGoTheme { FwPickCard("Balanced", picked, { picked = true }, tag = "Best for you") } }
        rule.onNodeWithText("Balanced").assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsAtLeast(48.dp).performClick().assertIsSelected()
    }

    @Test
    fun aTallCardIsARadioButton() {
        var picked by mutableStateOf(false)
        rule.setContent { ForeverGoTheme { FwPickCard("EU", picked, { picked = true }, line = "Europe", tall = true, titleSize = 18.sp) } }
        val card = rule.onNodeWithText("EU").assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsAtLeast(56.dp)
        card.performClick().assertIsSelected()
        rule.onNodeWithText("Europe").assertIsSelected()
    }

    @Test
    fun segmentTextShrinksOnlyWhenItMust() {
        val style = Fw.Heading.copy(lineHeight = 16.sp)
        rule.setContent {
            ForeverGoTheme {
                Column {
                    FwSegmented(listOf("Auto", "Touch"), 0, {}, Modifier.width(300.dp))
                    FwSegmented(listOf("Gamepad-Steuerung", "Touch-Bedienung"), 0, {}, Modifier.width(150.dp))
                    BasicText("Size 13", style = style.copy(fontSize = 13.sp))
                    BasicText("Size 10.5", style = style.copy(fontSize = 10.5.sp))
                }
            }
        }
        // The semantics of an auto-sized text report its style from before sizing, so this compares what was laid out.
        fun height(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().height
        assertTrue(height("Size 13") > height("Size 10.5"))
        assertEquals(height("Size 13"), height("Auto"))
        assertEquals(height("Size 10.5"), height("Gamepad-Steuerung"))
    }

    @Test
    fun aLongSegmentTakesRoomOnlyWhenItWouldBeCut() {
        val numbers = listOf("30", "40", "60", "120", "144")
        rule.setContent {
            ForeverGoTheme {
                Column {
                    FwSegmented(listOf("Off") + numbers, 0, {}, Modifier.width(172.dp))
                    FwSegmented(listOf("Выкл.") + numbers.map { "$it " }, 0, {}, Modifier.width(172.dp))
                }
            }
        }
        fun width(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().width.value
        assertEquals(width("144"), width("Off"), 1f)
        assertTrue(width("Выкл.") > width("144 ") + 5)
    }

    @Test
    fun aLongValueGivesWayToTheTitle() {
        rule.setContent {
            ForeverGoTheme {
                Column(Modifier.width(220.dp)) {
                    FwNavRow("Controller", {}, value = "Xbox Wireless Controller", icon = Icons.Filled.Keyboard)
                    FwNavRow("Controllers", {}, icon = Icons.Filled.Keyboard)
                }
            }
        }
        fun bounds(text: String) = rule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(bounds("Controllers").height, bounds("Controller").height)
        val value = bounds("Xbox Wireless Controller")
        assertTrue(value.width > 40.dp && value.left >= bounds("Controller").right)
    }

    @Test
    fun aTileKeepsItsHeightWithTwoLinesAndGrowsWithLargeText() {
        var font by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, font)) {
                ForeverGoTheme { FwTile("Круг заклинаний", Icons.Filled.Keyboard, {}, Modifier.width(75.dp)) }
            }
        }
        rule.onNodeWithText("Круг заклинаний").assertHeightIsEqualTo(62.dp)
        font = 1.5f
        rule.onNodeWithText("Круг заклинаний").assertHeightIsAtLeast(66.dp)
    }

    @Test
    fun aSliderTakesTouchesAboveItsThinTrack() {
        var value by mutableStateOf(0f)
        rule.setContent { ForeverGoTheme { FwSlider(value, 0f..10f, 1f, { value = it }, "x", Modifier.width(300.dp).testTag("slider")) } }
        rule.onNodeWithTag("slider").assertHeightIsAtLeast(44.dp).performTouchInput { click(Offset(120.dp.toPx(), centerY - 20.dp.toPx())) }
        rule.runOnIdle { assertTrue("$value", value in 4f..6f) }
    }
}

package app.gamenative.wow.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import android.view.View
import android.graphics.Canvas
import android.graphics.Bitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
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
        listOf("30", "60").forEach { rule.onNodeWithText(it).assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsEqualTo(48.dp).assertWidthIsAtLeast(48.dp) }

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
        rule.onNodeWithText("Balanced").assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsAtLeast(52.dp).performClick().assertIsSelected()
    }

    @Test
    fun aTallCardIsARadioButton() {
        var picked by mutableStateOf(false)
        rule.setContent { ForeverGoTheme { FwPickCard("EU", picked, { picked = true }, line = "Europe", tall = true, titleSize = 18.sp) } }
        val card = rule.onNodeWithText("EU").assertIsNotSelected().assert(role(Role.RadioButton)).assertHeightIsAtLeast(60.dp)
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

    /** Real text sizes; picked and unpicked, a long label and short ones. */
    @Test
    fun allSegmentsHaveOneTextSize() {
        var picked by mutableStateOf(0)
        val regions = listOf("Amerika", "Europa", "Korea", "Taiwan")
        rule.setContent { ForeverGoTheme { FwSegmented(regions, picked, { picked = it }, Modifier.width(228.dp)) } }
        fun heights() = regions.map { rule.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot().height }

        regions.forEach { region ->
            rule.onNodeWithText(region).performClick()
            assertEquals(region, 1, heights().toSet().size)
        }
    }

    @Test
    fun aLongSegmentTakesRoomOnlyWhenItWouldBeCut() {
        val numbers = listOf("30", "40", "60", "120", "144")
        val long = "Automatisch"
        rule.setContent {
            ForeverGoTheme {
                Column {
                    FwSegmented(listOf("Off") + numbers, 0, {}, Modifier.width(330.dp))
                    FwSegmented(listOf(long) + numbers.map { "$it " }, 0, {}, Modifier.width(330.dp))
                }
            }
        }
        fun width(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().width.value
        assertEquals(width("144"), width("Off"), 1f)
        assertTrue(width(long) > width("144 ") + 5)
    }

    @Test
    fun segmentsThatDontFitScrollToThePickedOne() {
        val sizes = listOf("Auto", "30", "40", "60", "120", "144")
        rule.setContent { ForeverGoTheme { FwSegmented(sizes, 5, {}, Modifier.width(172.dp)) } }
        rule.onNodeWithText("144").assertIsDisplayed()
        sizes.forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(48.dp) }
    }

    @Test
    fun aBarHasAnArrowOnlyWhereThereIsSomewhereToGo() {
        var back by mutableStateOf<(() -> Unit)?>(null)
        var left = 0
        rule.setContent { ForeverGoTheme { FwTopBar("Driver", back) } }
        rule.onNodeWithContentDescription("Back").assertDoesNotExist()
        rule.onNodeWithText("Driver").assert(isHeading())
        back = { left++ }
        rule.onNodeWithContentDescription("Back").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        rule.runOnIdle { assertEquals(1, left) }
    }

    @Test
    fun aPressedRowIsLighter() {
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            ForeverGoTheme { FwNavRow("Driver", {}, Modifier.testTag("row")) }
        }
        val row = rule.onNodeWithTag("row")
        // Between the title and the arrow.
        val (x, y) = row.fetchSemanticsNode().boundsInRoot.center.let { it.x.toInt() to it.y.toInt() }
        fun light() = rule.runOnIdle { Color(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }.getPixel(x, y)).luminance() }
        val before = light()
        row.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        assertTrue(light() > before)
        row.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals(before, light(), 0.001f)
    }

    @Test
    fun rowsOfAGroupAreOneCard() {
        rule.setContent {
            ForeverGoTheme {
                FwGroup(Modifier.width(400.dp)) {
                    FwNavRow("Driver", {}, value = "Automatic")
                    FwSwitchRow("Cool down when hot", true, {})
                    FwChoiceRow("Render scale", listOf("75%", "85%", "100%"), 2, {})
                }
            }
        }
        val (driver, cool) = listOf("Driver", "Cool down when hot").map { rule.onNodeWithText(it).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot() }
        assertEquals(driver.bottom, cool.top)
        rule.onNodeWithText("Cool down when hot").assertIsOn().assert(role(Role.Switch))
        rule.onNodeWithText("100%").assertIsSelected()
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
        assertTrue("both whole, the value below", value.width > 120.dp && value.top >= bounds("Controller").bottom)
    }

    @Test
    fun aTileKeepsItsHeightWithTwoLinesAndGrowsWithLargeText() {
        var font by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f, font)) {
                ForeverGoTheme { FwTile("Круг заклинаний", Icons.Filled.Keyboard, {}, Modifier.width(75.dp)) }
            }
        }
        rule.onNodeWithText("Круг заклинаний").assertHeightIsEqualTo(64.dp)
        font = 1.5f
        rule.onNodeWithText("Круг заклинаний").assertHeightIsAtLeast(66.dp)
    }

    @Test
    fun aSliderTakesTouchesAboveItsThinTrack() {
        var value by mutableStateOf(0f)
        rule.setContent { ForeverGoTheme { FwSlider(value, 0f..10f, 1f, { value = it }, "x", Modifier.width(300.dp).testTag("slider")) } }
        rule.onNodeWithTag("slider").assertHeightIsAtLeast(48.dp).performTouchInput { click(Offset(120.dp.toPx(), centerY - 20.dp.toPx())) }
        rule.runOnIdle { assertTrue("$value", value in 4f..6f) }
    }
}

package app.gamenative.wow.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.wow.ui.components.ShrinkText
import app.gamenative.wow.ui.theme.Fw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text sizes.
@Config(sdk = [34], qualifiers = "w832dp-h384dp-land-xhdpi")
class ShrinkTextTest {
    @get:Rule
    val rule = createComposeRule()

    private fun shown(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private val TextLayoutResult.sp get() = layoutInput.style.fontSize.value

    @Test
    fun shrinksOnlyAsFarAsNeededAndNeverBelowTheSmallest() {
        var font by mutableFloatStateOf(1f)
        val style = Fw.Heading.copy(fontSize = 14.sp, lineHeight = 18.sp)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                Column {
                    ShrinkText("Stats", style, Modifier.width(92.dp))

                    ShrinkText("Fernbedienung", style, Modifier.width(92.dp))

                    ShrinkText("Leistungsbegrenzungsmodus", style, Modifier.width(92.dp))

                    // As in the tiles: the height comes from the text, at the width it gets.
                    Row(Modifier.width(92.dp).height(IntrinsicSize.Min)) { ShrinkText("Rasten sparen", style, Modifier.weight(1f).fillMaxHeight(), maxLines = 2) }
                }
            }
        }
        assertEquals(14f, shown("Stats").sp)
        shown("Fernbedienung").let {
            assertTrue("${it.sp}", it.sp < 14f && it.sp >= 10.5f)
            assertFalse(it.hasVisualOverflow)
        }
        assertEquals(10.5f, shown("Leistungsbegrenzungsmodus").sp)
        assertTrue(shown("Leistungsbegrenzungsmodus").hasVisualOverflow)
        assertFalse(shown("Rasten sparen").hasVisualOverflow)

        font = 1.5f
        rule.waitForIdle()
        assertEquals("shrinks on to 10.5 sp of the normal size", 7f, shown("Leistungsbegrenzungsmodus").sp, 0.01f)
    }
}

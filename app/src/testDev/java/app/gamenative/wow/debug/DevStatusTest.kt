package app.gamenative.wow.debug

import app.gamenative.wow.debug.DevStatus.Light
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs with -Pdev only, like the code it tests. */
class DevStatusTest {
    private fun parse(arg: String, last: DevStatus? = null) = DevStatus.parse(arg, 1_000_000, last)

    @Test
    fun readsColourTextAndProgress() {
        assertEquals(DevStatus(Light.RED, "It's 2×, 3× and 4×, all of it", 1_000_000), parse("red|It's 2×, 3× and 4×, all of it"))
        assertEquals(DevStatus(Light.GREEN, "Phone is free", 1_000_000, 0, 8), parse("green| Phone  is free |0/8"))
        assertNull(parse("off"))
        listOf("blue|x", "Red|x", "red", "red|", "red|a|b|1/2", "red|a|9/8", "red|a|0/0", "red|a|-1/8", "red|a|half", "red|a|", "").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { parse(it) }
        }
    }

    @Test
    fun keepsTheStepBefore() {
        val first = parse("red|LSFG|1/3")
        assertNull(first?.before)
        val second = parse("red|WFG|2/3", first)
        assertEquals("LSFG", second?.before)
        assertEquals("LSFG", parse("yellow|WFG|3/3", second)?.before)
    }

    @Test
    fun redAndYellowGoStaleAfterFifteenMinutes() {
        val limit = 1_000_000 + 15 * 60_000L
        listOf("red|a", "yellow|a").mapNotNull(::parse).forEach {
            assertFalse(it.isStale(limit - 1))
            assertTrue(it.isStale(limit))
        }
        assertFalse(parse("green|a")!!.isStale(limit * 10))
        // The phone's clock can be set back.
        assertEquals(0, parse("red|a")!!.minutes(0))
    }
}

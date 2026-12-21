package app.gamenative.ui.screen.xserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The swipe-and-replay order from the Astra review: a setup that outlives its launch must not take over the next one. */
class GameLaunchTest {
    @Test
    fun aSetupThatOutlivedItsLaunchCannotPublishOrEndTheNextOne() {
        val first = GameLaunch.begin()
        GameLaunch.end()
        val second = GameLaunch.begin()
        val published = mutableListOf<Long>()

        assertFalse(GameLaunch.publish(first) { published += first })
        assertTrue("its game's exit is not the new one's", GameLaunch.superseded(first))
        assertTrue(GameLaunch.publish(second) { published += second })
        assertEquals(listOf(second), published)
        assertFalse(GameLaunch.superseded(second))
    }

    @Test
    fun aTeardownStopsTheSetupItInterrupts() {
        val launch = GameLaunch.begin()
        GameLaunch.end()

        assertFalse(GameLaunch.isCurrent(launch))
        assertFalse(GameLaunch.publish(launch) { throw AssertionError("published after its teardown") })
        assertFalse("without a newer start, its own game's exit is still handled", GameLaunch.superseded(launch))
    }
}

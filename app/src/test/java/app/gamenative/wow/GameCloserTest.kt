package app.gamenative.wow

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.gamenative.GameSessionService
import app.gamenative.PluviaApp
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.wow.product.WowProduct
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameCloserTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val stops = mutableListOf<String>()

    private fun gameEnds() {
        PluviaApp.keepAlive = false
        val giveUp = System.currentTimeMillis() + 5_000
        while (GameCloser.closing && System.currentTimeMillis() < giveUp) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse("the close ends with the game", GameCloser.closing)
    }

    @After
    fun tearDown() {
        PluviaApp.keepAlive = false
        PluviaApp.isBootingSplashShowing = false
        if (GameCloser.closing) GameCloser.stopNow()
        GameSessionService.stop(app)
    }

    @Test
    fun finishesWhenTheGameIsGone() {
        val rules = CloseRules(1_000)
        assertEquals(CloseStep.WAIT, rules.step(1_250, running = true, saved = true))
        assertEquals(CloseStep.FINISHED, rules.step(1_500, running = false, saved = false))
        assertEquals("also after the limit", CloseStep.FINISHED, CloseRules(0).step(CloseRules.LIMIT_MS, running = false, saved = false))
    }

    @Test
    fun asksWithTaskkillOnceWhenNothingWasSaved() {
        val rules = CloseRules(1_000)
        assertEquals(CloseStep.WAIT, rules.step(3_999, running = true, saved = false))
        assertEquals(CloseStep.TASKKILL, rules.step(4_000, running = true, saved = false))
        assertEquals(CloseStep.WAIT, rules.step(4_250, running = true, saved = false))

        val saving = CloseRules(1_000)
        saving.step(2_000, running = true, saved = true)
        assertEquals("a game that saves was asked already", CloseStep.WAIT, saving.step(9_000, running = true, saved = false))
    }

    @Test
    fun killsAtTheLimitEvenWhileSaving() {
        val rules = CloseRules(1_000)
        assertEquals(CloseStep.WAIT, rules.step(30_999, running = true, saved = true))
        assertEquals(CloseStep.KILL, rules.step(31_000, running = true, saved = true))
    }

    @Test
    fun offersCloseNowOnceTheFilesAreQuiet() {
        val rules = CloseRules(0)
        rules.step(1_000, running = true, saved = true)
        assertFalse(rules.canSkip(2_999))
        rules.step(2_500, running = true, saved = true)
        assertFalse("a later file starts the wait again", rules.canSkip(3_000))
        assertTrue(rules.canSkip(4_500))

        val stuck = CloseRules(0)
        assertFalse(stuck.canSkip(2_900))
        stuck.step(3_000, running = true, saved = false)
        assertFalse("taskkill gets its chance first", stuck.canSkip(4_999))
        assertTrue(stuck.canSkip(5_000))
    }

    @Test
    fun stopsAtOnceWithNothingToSave() {
        GameCloser.close { stops += "no game" }
        PluviaApp.keepAlive = true
        PluviaApp.isBootingSplashShowing = true
        GameCloser.close { stops += "still starting" }
        assertEquals(listOf("no game", "still starting"), stops)
        assertFalse(GameCloser.closing)
    }

    @Test
    fun aSecondExitIsDroppedAndTheGameScreenCleansUpAfterANormalEnd() {
        PluviaApp.keepAlive = true
        GameCloser.close { stops += "first" }
        GameCloser.close { stops += "second" }
        assertTrue(GameCloser.closing)
        gameEnds()
        assertEquals(emptyList<String>(), stops)
    }

    @Test
    fun closeNowStopsTheFirstRequestOnce() {
        PluviaApp.keepAlive = true
        GameCloser.close { stops += "first" }
        GameCloser.close { stops += "second" }
        GameCloser.stopNow()
        GameCloser.stopNow()
        assertEquals(listOf("first"), stops)
        assertFalse(GameCloser.closing)
    }

    @Test
    fun aSwipeTakesOverARunningCloseAndCleansUpItself() {
        GameSessionService.ensureStarted(app)
        PluviaApp.keepAlive = true
        GameCloser.close { stops += "exit" }
        GameCloser.close(screenGone = true) { stops += "swipe" }
        assertTrue(GameCloser.closing)
        gameEnds()
        assertEquals(listOf("swipe"), stops)
    }

    @Test
    fun aSwipeWithoutTheServiceStopsAtOnce() {
        PluviaApp.keepAlive = true
        GameCloser.close(screenGone = true) { stops += "swipe" }
        assertEquals(listOf("swipe"), stops)
        assertFalse(GameCloser.closing)
    }

    /** No game screen is there to hear an event in these: the screen goes before the activity's onDestroy. */
    @Test
    fun aSwipeClosesTheGameAndCleansUpWithoutAScreen() {
        startGame()
        GameCloser.onScreenGone()
        assertTrue("the game gets to save", GameCloser.closing)
        gameEnds()
        assertCleanedUp()
    }

    @Test
    fun aSwipeDuringAnExitCleansUpWithoutTheScreen() {
        startGame()
        GameCloser.close { stops += "the old screen" }
        GameCloser.onScreenGone()
        gameEnds()
        assertCleanedUp()
        assertEquals(emptyList<String>(), stops)
    }

    @Test
    fun aSwipeWhileTheGameIsStartingStopsItAtOnce() {
        startGame()
        PluviaApp.isBootingSplashShowing = true
        GameCloser.onScreenGone()
        assertFalse(GameCloser.closing)
        assertCleanedUp()
        assertFalse("the next game's splash starts clean", PluviaApp.isBootingSplashShowing)
    }

    @Test
    fun aSwipeWithoutAGameOnlyRemovesTheLoginFile() {
        GameSessionService.ensureStarted(app)
        loginFile.writeText("player")
        GameCloser.onScreenGone()
        assertFalse(GameCloser.closing)
        assertFalse(loginFile.exists())
        assertTrue("no session was ended", GameSessionService.running)
    }

    private val loginFile by lazy {
        val root = File(app.cacheDir, "game").also { GamePath.save(app, it.path) }
        File(root, "${WowProduct.FOREVER.flavorDir}/login.txt").apply { parentFile?.mkdirs() }
    }

    private fun startGame() {
        GameSessionService.ensureStarted(app)
        loginFile.writeText("player")
        PluviaApp.keepAlive = true
    }

    private fun assertCleanedUp() {
        val giveUp = System.currentTimeMillis() + 5_000
        while (GameSessionService.running && System.currentTimeMillis() < giveUp) Thread.sleep(20)
        assertFalse("service", GameSessionService.running)
        assertFalse("login.txt", loginFile.exists())
        assertFalse("game", PluviaApp.keepAlive)
    }
}

package app.gamenative.wow

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.gamenative.GameSessionService
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.util.SnackbarManager
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.product.WowProduct
import java.io.File
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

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
        DebugReport.gameFolder = null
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
    fun neverKillsWhileTheSaveIsProgressing() {
        val rules = CloseRules(0)
        assertEquals(CloseStep.WAIT, rules.step(29_900, running = true, saved = true))
        assertEquals(CloseStep.WAIT, rules.step(30_000, running = true, saved = true))
        assertEquals(CloseStep.WAIT, rules.step(30_250, running = true, saved = false))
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
    fun aSwipeWithoutTheServiceWarnsAndStillLetsTheGameSave() {
        PluviaApp.keepAlive = true
        GameCloser.close(screenGone = true) { stops += "swipe" }
        assertTrue("the game still gets to save", GameCloser.closing)
        assertShown(R.string.fw_closing_unprotected)
        gameEnds()
        assertEquals(listOf("swipe"), stops)
    }

    @Test
    fun aSaveThatKeepsWritingIsNotKilled() {
        val saves = File(game, "WTF/Account/ACCOUNT/SavedVariables").apply { mkdirs() }
        val temp = File(saves, "Big.lua.tmp").apply { writeText("x") }
        PluviaApp.keepAlive = true
        GameCloser.close { stops += "killed" }
        // Two seconds pass per poll: a temp file that grows, then a new character's folder.
        repeat(30) { i ->
            if (i % 2 == 0) temp.appendText("x".repeat(64)) else File(game, "WTF/Account/ACCOUNT/Realm/Char$i/SavedVariables").mkdirs()
            Thread.sleep(300)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals("still saving after a minute", emptyList<String>(), stops)
        gameEnds()
    }

    @Test
    fun aForcedEndTellsThePlayerTheSaveMayBeLost() {
        File(game, "WTF/Account/ACCOUNT/SavedVariables").mkdirs()
        PluviaApp.keepAlive = true
        GameCloser.close { stops += "killed" }
        val giveUp = System.currentTimeMillis() + 10_000
        while (stops.isEmpty() && System.currentTimeMillis() < giveUp) {
            Thread.sleep(300)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals(listOf("killed"), stops)
        assertShown(R.string.fw_closing_forced)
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

    private val game by lazy { File(app.cacheDir, "closing-game").apply { deleteRecursively() }.also { DebugReport.gameFolder = it } }

    private val loginFile by lazy {
        val root = File(app.cacheDir, "game").also { GamePath.save(app, it.path) }
        File(root, "${WowProduct.FOREVER.flavorDir}/login.txt").apply { parentFile?.mkdirs() }
    }

    private fun startGame() {
        GameSessionService.ensureStarted(app)
        loginFile.writeText("player")
        PluviaApp.keepAlive = true
    }

    private fun assertShown(message: Int) {
        val text = app.getString(message)
        runBlocking { withTimeout(5_000) { SnackbarManager.messages.first { it == text } } }
    }

    private fun assertCleanedUp() {
        val giveUp = System.currentTimeMillis() + 5_000
        while (GameSessionService.running && System.currentTimeMillis() < giveUp) Thread.sleep(20)
        assertFalse("service", GameSessionService.running)
        assertFalse("login.txt", loginFile.exists())
        assertFalse("game", PluviaApp.keepAlive)
    }
}

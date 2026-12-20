package app.gamenative.wow.debug

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.GraphicsRecovery
import app.gamenative.wow.debug.LaunchHistory.Launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LaunchHistoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("launch_history", Context.MODE_PRIVATE)

    @Before
    fun clear() {
        LaunchHistory.live = null
        prefs.edit().clear().commit()
    }

    private fun launch(resolution: String = "1280x720", driver: String = DEFAULT_DRIVER) {
        val at = 1_700_000_000_000
        LaunchHistory.start(context, Launch(at, "9.9.9 (1)", "Wrapper", "Automatic", driver, "2.4.1", resolution, "bcn:full", false))
        DriverEvidence.start(context, driver, adreno = true)
    }

    @Test
    fun nothingOnAFirstInstall() {
        assertTrue(LaunchHistory.list(context).isEmpty())
        assertTrue(LaunchHistory.report(context).contains("none recorded"))
    }

    @Test
    fun keepsTheLastFive() {
        (1..7).forEach { launch(resolution = "${it}x1") }
        assertEquals(listOf("7x1", "6x1", "5x1", "4x1", "3x1"), LaunchHistory.lines(context).map { Regex("""\dx1""").find(it)!!.value })
    }

    @Test
    fun completesOnExit() {
        launch()
        DriverEvidence.observe("info:    Driver : Wrapper driver 26.99.99")
        GraphicsRecovery.guestExited(context, 3)
        LaunchHistory.complete("guest_terminated", 41.6f, 605f)
        val line = LaunchHistory.lines(context).single()
        assertTrue(line, line.contains("9.9.9 (1), Wrapper, Automatic > $DEFAULT_DRIVER > Mesa Turnip 26.99.99, DXVK 2.4.1, 1280x720, "))
        assertTrue(line, line.contains("options bcn:full, frame generation off"))
        assertTrue(line, line.endsWith("42 FPS average, 10 min, Wine status 3"))

        // The kill that follows an exit reports a status too.
        GraphicsRecovery.guestExited(context, 137)
        LaunchHistory.complete("guest_terminated", 1f, 1f)
        assertEquals(line, LaunchHistory.lines(context).single())
    }

    @Test
    fun anExitWithoutReadingsHasNoFps() {
        launch()
        GraphicsRecovery.guestExited(context, 5)
        LaunchHistory.complete("quick_menu", 0f, 0f)
        val line = LaunchHistory.lines(context).single()
        assertTrue(line, line.endsWith("frame generation off, closed (quick menu)"))
        assertFalse(line, line.contains("FPS"))
    }

    @Test
    fun aKilledSessionStays() {
        launch()
        DriverEvidence.observe("info:    Driver : turnip Mesa driver 26.3.2")
        assertTrue(LaunchHistory.lines(context, running = true).single().endsWith("still running"))

        LaunchHistory.live = null
        LaunchHistory.complete("activity_destroyed", 30f, 30f)
        assertTrue(LaunchHistory.lines(context).single().endsWith("no exit recorded"))

        launch(driver = GraphicsDrivers.SYSTEM)
        LaunchHistory.complete("quick_menu", 30f, 30f)
        val (latest, killed) = LaunchHistory.lines(context)
        assertTrue(latest, latest.contains("> System > unverified") && latest.endsWith("30 FPS average, 30 s, closed (quick menu)"))
        assertTrue("keeps the driver it really had: $killed", killed.contains("> Mesa Turnip,") && killed.endsWith("no exit recorded"))
    }

    @Test
    fun onlyTheFirstEndCounts() {
        launch()
        GraphicsRecovery.guestExited(context, 3)
        LaunchHistory.complete("setup_failed", null, null)
        LaunchHistory.complete("game_screen_closed", null, null)
        assertTrue(LaunchHistory.lines(context).single().endsWith("frame generation off, closed (setup failed)"))

        launch()
        LaunchHistory.complete("quick_menu", 30f, 30f)
        LaunchHistory.complete("game_screen_closed", null, null)
        assertTrue(LaunchHistory.lines(context).first().endsWith("30 FPS average, 30 s, closed (quick menu)"))

        launch()
        LaunchHistory.complete("game_screen_closed", null, null)
        assertTrue(LaunchHistory.lines(context).first().endsWith("closed (game screen closed)"))
    }

    @Test
    fun aCrashNamesTheEngineThatRanLast() {
        launch()
        LaunchHistory.start(context, LaunchHistory.list(context).last().copy(frameGeneration = true, engine = "LSFG 3.1"))
        LaunchHistory.engineChanged("ZeroFG 1.3.0")
        LaunchHistory.live = null
        LaunchHistory.engineChanged("WFG 72d145b")
        assertTrue(LaunchHistory.lines(context, running = false).first().endsWith("frame generation on (ZeroFG 1.3.0), no exit recorded"))
    }

    @Test
    fun launchesFromBeforeTheEngineChoiceStillRead() {
        launch()
        prefs.edit().putString("launches", prefs.getString("launches", "")!!.replace("\"frameGeneration\":false", "\"frameGeneration\":true")).commit()
        assertFalse("engine" in prefs.getString("launches", "")!!)
        assertTrue(LaunchHistory.lines(context).single().contains("frame generation on, "))
    }

    @Test
    fun survivesUnreadableJson() {
        for (broken in listOf("", "{", "[{\"at\":1}]", "null")) {
            prefs.edit().putString("launches", broken).commit()
            assertTrue(broken, LaunchHistory.list(context).isEmpty())
            launch()
            assertEquals(broken, 1, LaunchHistory.list(context).size)
        }
    }
}

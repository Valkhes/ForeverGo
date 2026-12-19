package app.gamenative.wow.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.screen.wow.WoWLauncherState
import java.io.File
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupDecisionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        WoWLauncherState.shouldAutoLaunch = true
    }

    @Test
    fun launchesOnlyWhenNothingNeedsTheUserFirst() {
        assertTrue(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true))
        assertFalse(shouldAutoLaunch(gameOutdated = true, appUpdate = false, switchToLaunch = false, supportedGpu = true))
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = true, switchToLaunch = false, supportedGpu = true))
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = false))
    }

    @Test
    fun aBetaInstallWaitingForTheSwitchNeverAutoLaunches() {
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = true, supportedGpu = true))
    }

    @Test
    fun debugLoggingKeepsTheGameFromStartingByItself() {
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = true))
        assertTrue(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = false))
    }

    @Test
    fun theSettingIsOnUntilThePlayerTurnsItOff() {
        assertTrue(WoWLauncherState.startsOnOpen(context))
        assertTrue(decide())

        WoWLauncherState.setStartsOnOpen(context, false)
        assertFalse(decide())
        assertFalse(decide(debugLogging = true))
        assertFalse(decide(appUpdate = true))
        assertFalse(decide(gameOutdated = true))
    }

    @Test
    fun theSettingOnDoesNotOverruleDebugLoggingOrAPendingUpdate() {
        WoWLauncherState.setStartsOnOpen(context, true)
        assertTrue(decide())
        assertFalse(decide(debugLogging = true))
        assertFalse(decide(appUpdate = true))
        assertFalse(decide(gameOutdated = true))
    }

    @Test
    fun changingTheSettingDropsAStartThatIsStillWaiting() {
        listOf(false, true).forEach { enabled ->
            WoWLauncherState.shouldAutoLaunch = true
            WoWLauncherState.setStartsOnOpen(context, enabled)
            assertFalse(WoWLauncherState.shouldAutoLaunch)
        }
    }

    @Test
    fun playStartsTheGameWithTheSettingOff() {
        val root = File(context.filesDir, "WoW Forever").apply { mkdirs() }
        File(root, "Data/data").mkdirs()
        File(root, "_forever_").mkdirs()
        File(root, "_forever_/Wow-arm64.exe").createNewFile()
        File(root, ".build.info").writeText("Branch!STRING:0|Active!DEC:1|Version!STRING:0|Product!STRING:0\nus|1|1.60.1.1|wowf\n")
        GamePath.save(context, root.path)
        WoWLauncherState.setStartsOnOpen(context, false)
        // The test scope never runs the preparation itself: only whether Play is accepted matters here.
        val launcher = LauncherController(context, TestScope()) {}
        assertFalse(launcher.isLaunching)

        launcher.launchGame(confirmedUnsupported = true, confirmedRestart = true)
        assertTrue(launcher.isLaunching)
    }

    private fun decide(gameOutdated: Boolean = false, appUpdate: Boolean = false, debugLogging: Boolean = false) =
        shouldAutoLaunch(gameOutdated, appUpdate, switchToLaunch = false, supportedGpu = true, debugLogging, WoWLauncherState.startsOnOpen(context))
}

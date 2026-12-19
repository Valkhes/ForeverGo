package app.gamenative.wow.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.gamenative.ui.screen.wow.WoWLauncherState
import app.gamenative.wow.debug.DebugLog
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
        DebugLog.setEnabled(context, false)
    }

    @Test
    fun launchesOnlyWhenNothingNeedsTheUserFirst() {
        assertTrue(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = false, startOnOpen = true))
        assertFalse(shouldAutoLaunch(gameOutdated = true, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = false, startOnOpen = true))
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = true, switchToLaunch = false, supportedGpu = true, debugLogging = false, startOnOpen = true))
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = false, debugLogging = false, startOnOpen = true))
    }

    @Test
    fun aBetaInstallWaitingForTheSwitchNeverAutoLaunches() {
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = true, supportedGpu = true, debugLogging = false, startOnOpen = true))
    }

    @Test
    fun debugLoggingKeepsTheGameFromStartingByItself() {
        assertFalse(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = true, startOnOpen = true))
        assertTrue(shouldAutoLaunch(gameOutdated = false, appUpdate = false, switchToLaunch = false, supportedGpu = true, debugLogging = false, startOnOpen = true))
    }

    @Test
    fun theSettingIsOffUntilThePlayerTurnsItOn() {
        assertFalse(WoWLauncherState.startsOnOpen(context))
        assertFalse(decide())

        WoWLauncherState.setStartsOnOpen(context, true)
        assertTrue(WoWLauncherState.startsOnOpen(context))
        assertTrue(decide())

        WoWLauncherState.setStartsOnOpen(context, false)
        assertFalse(WoWLauncherState.startsOnOpen(context))
        assertFalse(decide())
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
        WoWLauncherState.setStartsOnOpen(context, false)
        val launcher = launcherWithGame()
        assertFalse(launcher.isLaunching)

        launcher.launchGame(confirmedUnsupported = true, confirmedRestart = true)
        assertTrue(launcher.isLaunching)
    }

    @Test
    fun aFinishedGameUpdateStartsTheGameOnlyWithTheSettingOn() {
        assertFalse(startsAfterUpdate(onAtTap = false, onAtEnd = false))
        assertTrue(startsAfterUpdate(onAtTap = true, onAtEnd = true))
        // Changed while the update ran: turning it on waits for the next opening, turning it off counts.
        assertFalse(startsAfterUpdate(onAtTap = false, onAtEnd = true))
        assertFalse(startsAfterUpdate(onAtTap = true, onAtEnd = false))
    }

    @Test
    fun debugLoggingHoldsTheStartAfterAnUpdateToo() {
        DebugLog.setEnabled(context, true)
        assertFalse(startsAfterUpdate(onAtTap = true, onAtEnd = true))
    }

    private fun startsAfterUpdate(onAtTap: Boolean, onAtEnd: Boolean): Boolean {
        WoWLauncherState.setStartsOnOpen(context, onAtEnd)
        val launcher = launcherWithGame().apply { useSupportedGpu() }
        launcher.finishUpdate("1.60.1.1", autoStart = onAtTap)
        assertFalse(launcher.isUpdating)
        if (!launcher.isLaunching) assertTrue(launcher.canPlay)
        return launcher.isLaunching
    }

    // The test scope never runs the preparation itself: only whether a start is accepted matters here.
    private fun launcherWithGame() = installFakeGame(context).let { LauncherController(context, TestScope()) {} }

    private fun decide(gameOutdated: Boolean = false, appUpdate: Boolean = false, debugLogging: Boolean = false) =
        shouldAutoLaunch(gameOutdated, appUpdate, switchToLaunch = false, supportedGpu = true, debugLogging, WoWLauncherState.startsOnOpen(context))
}

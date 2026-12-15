package app.gamenative.wow

import android.app.ApplicationExitInfo
import app.gamenative.wow.ui.recoveryChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicsRecoveryRulesTest {
    private val setup = GraphicsSetup(GraphicsWrapper.AUTO, "Turnip-A", "Turnip-A", "t1", "720")
    private val attempt = LaunchAttempt(setup, pid = 100, startedAt = 10_000)

    private fun exit(reason: Int, status: Int = 0, pid: Int = 100, process: String = APP, at: Long = 20_000) =
        ProcessExit(pid, process, reason, status, at)

    private fun verdict(vararg exits: ProcessExit, updatedAt: Long = 0) = abnormalEarlyExit(attempt, exits.toList(), APP, updatedAt)

    @Test fun faultsCount() {
        assertNotNull(verdict(exit(ApplicationExitInfo.REASON_CRASH)))
        assertNotNull(verdict(exit(ApplicationExitInfo.REASON_CRASH_NATIVE, status = 11)))
        assertNotNull(verdict(exit(ApplicationExitInfo.REASON_ANR)))
        assertNotNull(verdict(exit(ApplicationExitInfo.REASON_SIGNALED, status = 6)))
    }

    @Test fun intentionalNormalAndInconclusiveExitsDoNot() {
        listOf(
            ApplicationExitInfo.REASON_UNKNOWN,
            ApplicationExitInfo.REASON_EXIT_SELF,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            ApplicationExitInfo.REASON_OTHER,
            ApplicationExitInfo.REASON_PACKAGE_UPDATED,
        ).forEach { assertNull("reason $it", verdict(exit(it))) }
        // SIGKILL is also how Android and task killers stop a healthy app.
        assertNull(verdict(exit(ApplicationExitInfo.REASON_SIGNALED, status = 9)))
        assertNull(verdict())
    }

    @Test fun onlyTheLaunchsOwnProcessMatches() {
        val crash = ApplicationExitInfo.REASON_CRASH_NATIVE
        assertNull(verdict(exit(crash, pid = 101)))
        assertNull(verdict(exit(crash, process = "$APP:panvk")))
        assertNull("an older process with the same id", verdict(exit(crash, at = 9_999)))
        // The first exit after the start ended this launch; a later one belongs to a process that got the same id.
        assertNull(verdict(exit(crash, at = 30_000), exit(ApplicationExitInfo.REASON_USER_REQUESTED, at = 20_000)))
    }

    @Test fun lateExitsAndUpdatesAreNotCounted() {
        val crash = ApplicationExitInfo.REASON_CRASH_NATIVE
        assertNotNull(verdict(exit(crash, at = attempt.startedAt + EARLY_EXIT_MS)))
        assertNull(verdict(exit(crash, at = attempt.startedAt + EARLY_EXIT_MS + 1)))
        assertNull(verdict(exit(crash), updatedAt = 15_000))
    }

    @Test fun aStreakNeedsTheSameSetupWithinTheWindow() {
        val first = nextStreak(null, setup, 1_000, 0)
        assertEquals(1, first.count)
        assertEquals(2, nextStreak(first, setup, 2_000, 0).count)
        assertEquals(1, nextStreak(first, setup.copy(tuning = "t2"), 2_000, 0).count)
        assertEquals(1, nextStreak(first, setup.copy(effectiveDriver = GraphicsDrivers.SYSTEM), 2_000, 0).count)
        assertEquals(1, nextStreak(first, setup, 1_001 + STREAK_WINDOW_MS, 0).count)
        assertEquals("the clock went back", 1, nextStreak(first, setup, 500, 0).count)
        assertEquals("updated in between", 1, nextStreak(first, setup, 2_000, 1_500).count)
    }

    @Test fun recoveryNeedsRepeatsAndUnchangedChoices() {
        val current = setup.copy(effectiveDriver = "")
        assertFalse(needsRecovery(ExitStreak(setup, 1, 1_000), current))
        val streak = ExitStreak(setup, EXITS_BEFORE_RECOVERY, 1_000)
        assertTrue(needsRecovery(streak, current))
        assertFalse(needsRecovery(streak, current.copy(driver = null)))
        assertFalse(needsRecovery(streak, current.copy(resolution = "900")))
    }

    @Test fun aStreakExpiresWithTimeOrAnUpdate() {
        val streak = ExitStreak(setup, EXITS_BEFORE_RECOVERY, 1_000)
        assertTrue(isCurrent(streak, 1_000 + STREAK_WINDOW_MS, 0))
        assertFalse(isCurrent(streak, 1_001 + STREAK_WINDOW_MS, 0))
        assertFalse("updated since", isCurrent(streak, 2_000, 1_001))
    }

    @Test fun onlyFaultSignalsCountAsGuestFaults() {
        listOf(134, 135, 139).forEach { assertTrue("status $it", isGuestFault(it)) }
        // Plain codes, a bare signal number, a failed start, SIGHUP, SIGINT, SIGKILL and SIGTERM.
        listOf(0, 1, 5, 11, -1, 128, 129, 130, 137, 143, 255).forEach { assertFalse("status $it", isGuestFault(it)) }
        assertTrue(isEarlyGuestFault(attempt, 139, attempt.startedAt + EARLY_EXIT_MS))
        assertFalse(isEarlyGuestFault(attempt, 139, attempt.startedAt + EARLY_EXIT_MS + 1))
        assertFalse("the clock went back", isEarlyGuestFault(attempt, 139, attempt.startedAt - 1))
    }

    @Test fun automaticIsRestoredOnlyWhileItPicksTheSameDriver() {
        val automatic = setup.copy(driver = null)
        assertNull(driverToRestore(automatic, "Turnip-A"))
        assertEquals("Turnip-A", driverToRestore(automatic, "Turnip-B"))
        // PanVK was picked but its check fell back, so System is what worked.
        assertEquals(GraphicsDrivers.SYSTEM, driverToRestore(setup.copy(driver = GraphicsDrivers.PANVK, effectiveDriver = GraphicsDrivers.SYSTEM), "Turnip-A"))
    }

    @Test fun restoringNeedsAnInstalledDriverAndStandingConsent() {
        val installed = listOf("Turnip-A", GraphicsDrivers.PANVK)
        assertTrue(canRestoreDriver(null, "Turnip-A", emptyList(), experimental = false))
        assertTrue(canRestoreDriver("Turnip-A", null, installed, experimental = false))
        assertFalse(canRestoreDriver("Removed", null, installed, experimental = false))
        assertFalse(canRestoreDriver(GraphicsDrivers.PANVK, null, installed, experimental = true))
        assertTrue(canRestoreDriver(GraphicsDrivers.PANVK, GraphicsDrivers.PANVK, installed, experimental = true))
    }

    @Test fun onlyTimeInTheGameMakesASetupWork() {
        val play = SustainedPlay()
        var now = 0L
        fun run(ms: Long, inGame: Boolean): Boolean {
            var reached = false
            repeat((ms / 200).toInt()) { now += 200; reached = play.tick(now, inGame) || reached }
            return reached
        }
        assertFalse("first frame", play.tick(now, true))
        assertFalse("login screen", run(SUSTAINED_PLAY_MS * 2, inGame = false))
        assertFalse(run(SUSTAINED_PLAY_MS / 2, inGame = true))
        now += SUSTAINED_PLAY_MS
        assertFalse("suspended", play.tick(now, true))
        assertTrue(run(SUSTAINED_PLAY_MS / 2, inGame = true))
        assertFalse("reported once", run(SUSTAINED_PLAY_MS, inGame = true))
    }

    @Test fun theFirstSuggestionIsNeverWhatJustFailed() {
        fun first(failed: GraphicsSetup, restore: GraphicsSetup? = null) = recoveryChoices(RecoveryPrompt(failed, 2, restore)).first()
        assertEquals(RecoveryChoice.RESTORE, first(setup, setup.copy(driver = "Turnip-B")))
        assertEquals(RecoveryChoice.AUTOMATIC, first(setup))
        assertEquals(RecoveryChoice.SYSTEM, first(setup.copy(driver = null)))
        assertFalse(RecoveryChoice.SYSTEM in recoveryChoices(RecoveryPrompt(setup.copy(effectiveDriver = GraphicsDrivers.SYSTEM), 2, null)))
    }

    private companion object {
        const val APP = "app.test"
    }
}

package app.gamenative.wow

import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import app.gamenative.PluviaApp
import app.gamenative.events.AndroidEvent
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.touch.TouchSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GraphicsRecoveryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val adreno = GpuProfile.ADRENO_740
    private val mali = GpuProfile.forRenderer("Mali-G715", 34)
    // Past any install time the test package reports.
    private var now = System.currentTimeMillis() + 60_000

    @Before @After fun clean() {
        GraphicsRecovery.live = null
        GraphicsRecovery.handOff(null)
        RenderSizes.selected = RenderSize.DEFAULT
    }

    private fun play(effective: String) {
        GraphicsRecovery.handOff(GraphicsRecovery.current(context, effective))
        now += 60_000
        GraphicsRecovery.begin(context, now)
    }

    /** The app starts again after its process ended for [reason]. */
    private fun restart(gpu: GpuProfile, reason: Int): RecoveryPrompt? {
        GraphicsRecovery.live = null
        val exit = ProcessExit(Process.myPid(), context.applicationInfo.processName, reason, 0, now + 5_000)
        return GraphicsRecovery.review(context, { listOf(exit) }, now + 10_000) { gpu }
    }

    /** The game's process ends with [status] while the app lives, as XServerScreen reports it. */
    private fun guestExit(status: Int, after: Long = 5_000) {
        GraphicsRecovery.guestExited(context, status, now + after)
        PluviaApp.events.emit(AndroidEvent.GuestProgramTerminated)
    }

    private fun crash(gpu: GpuProfile, effective: String): RecoveryPrompt? {
        play(effective)
        return restart(gpu, ApplicationExitInfo.REASON_CRASH_NATIVE)
    }

    @Test fun asksAfterTheSecondCrashAndCountsEachLaunchOnce() {
        assertNull(crash(adreno, adreno.driver))
        assertNull("the same exit again", restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
        val prompt = crash(adreno, adreno.driver)
        assertEquals(2, prompt?.exits)
        assertNull("nothing has worked yet", prompt?.restore)
        assertNotNull("asked until answered", restart(adreno, ApplicationExitInfo.REASON_USER_REQUESTED))

        assertTrue(GraphicsRecovery.apply(context, adreno, RecoveryChoice.KEEP))
        assertNull(restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertNull("a new streak", crash(adreno, adreno.driver))
    }

    @Test fun aCanceledHandOffOrAnOpenLauncherLeavesNothingToCount() {
        repeat(3) {
            GraphicsRecovery.handOff(GraphicsRecovery.current(context, adreno.driver))
            assertNull(restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
        }
    }

    @Test fun exitsTheAppSeesAreDropped() {
        val exits = listOf(
            { GraphicsRecovery.ended() },
            { PluviaApp.events.emit(AndroidEvent.ForceCloseApp); Unit },
            { PluviaApp.events.emit(AndroidEvent.GuestProgramTerminated); Unit },
            { PluviaApp.events.emit(AndroidEvent.ActivityDestroyed); Unit },
        )
        exits.forEach { close ->
            play(adreno.driver)
            close()
            // A crash during the shutdown comes after the player's exit.
            assertNull(restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
        }
    }

    @Test fun aLaunchThatEndsAnyOtherWayEndsTheStreak() {
        val endings = listOf<() -> Unit>(
            { GraphicsRecovery.ended() },
            { guestExit(0) },
            { restart(adreno, ApplicationExitInfo.REASON_USER_REQUESTED) },
            { restart(adreno, ApplicationExitInfo.REASON_LOW_MEMORY) },
            {
                GraphicsRecovery.live = null
                GraphicsRecovery.review(context, { emptyList() }, now + 10_000) { adreno }
            },
        )
        endings.forEachIndexed { i, end ->
            assertNull("before ending $i", crash(adreno, adreno.driver))
            play(adreno.driver)
            end()
        }
        assertNull(crash(adreno, adreno.driver))
        assertNotNull("in a row again", crash(adreno, adreno.driver))
    }

    @Test fun aStreakDoesNotCrossAnAppUpdate() {
        assertNull(crash(adreno, adreno.driver))
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).lastUpdateTime = now + 20_000
        assertNull(crash(adreno, adreno.driver))
        assertEquals(2, crash(adreno, adreno.driver)?.exits)
    }

    @Test fun anExpiredStreakIsNotOffered() {
        crash(adreno, adreno.driver)
        assertNotNull(crash(adreno, adreno.driver))
        assertNull(GraphicsRecovery.review(context, { error("not asked") }, now + 2 * STREAK_WINDOW_MS) { adreno })
        assertNull("dropped for good", GraphicsRecovery.review(context, { error("not asked") }, now + 10_000) { adreno })
    }

    @Test fun anEarlyGuestFaultCountsOnce() {
        play(adreno.driver)
        guestExit(139)
        assertNull("the app dying afterwards is the same launch", restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
        play(adreno.driver)
        guestExit(134)
        assertEquals(2, GraphicsRecovery.review(context, { error("not asked") }, now + 10_000) { adreno }?.exits)
    }

    @Test fun otherGuestExitsAreNotCounted() {
        val exits = listOf<() -> Unit>(
            { guestExit(137) },
            { guestExit(143) },
            { guestExit(-1) },
            { guestExit(139, after = EARLY_EXIT_MS + 1) },
            // Stopped by the player first.
            { GraphicsRecovery.ended(); guestExit(139) },
            { GraphicsRecovery.onWorking(); guestExit(139) },
        )
        exits.forEachIndexed { i, exit ->
            assertNull("before exit $i", crash(adreno, adreno.driver))
            play(adreno.driver)
            exit()
        }
        assertNull(crash(adreno, adreno.driver))
    }

    @Test fun aFaultBeforeTheGameStartsIsOnlyReported() {
        repeat(3) {
            GraphicsRecovery.handOff(GraphicsRecovery.current(context, adreno.driver))
            guestExit(139)
        }
        assertNull(GraphicsRecovery.review(context, { error("not asked") }, now + 10_000) { adreno })
        assertTrue(GraphicsRecovery.exitReport(context).contains("Wine exit status: 139"))
    }

    @Test fun aLaunchBeginsOnceAndNeverAfterACancel() {
        play(adreno.driver)
        GraphicsRecovery.ended()
        GraphicsRecovery.begin(context, now)
        assertNull("a later window of the same game", GraphicsRecovery.live)

        GraphicsRecovery.handOff(GraphicsRecovery.current(context, adreno.driver))
        PluviaApp.events.emit(AndroidEvent.ForceCloseApp)
        GraphicsRecovery.begin(context, now)
        assertNull("canceled while preparing", GraphicsRecovery.live)
    }

    @Test fun theTouchLayerDoesNotEndTheLaunch() {
        play(adreno.driver)
        TouchSession.detach()
        assertNotNull(GraphicsRecovery.live)
    }

    @Test fun theRunningLaunchIsNotReviewed() {
        crash(adreno, adreno.driver)
        play(adreno.driver)
        assertNull(GraphicsRecovery.review(context, { error("not asked") }) { adreno })
        assertNotNull(restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))
    }

    @Test fun restoresTheLastWorkingSetup() {
        play(adreno.driver)
        GraphicsRecovery.onWorking()
        assertNull("a crash after a long session", restart(adreno, ApplicationExitInfo.REASON_CRASH_NATIVE))

        WrapperSettings.chooseDriver(context, adreno, GraphicsDrivers.SYSTEM)
        WrapperSettings.choose(context, GraphicsWrapper.GAMENATIVE)
        RenderSizes.save(context, RenderSize.P1080)
        assertNull(crash(adreno, GraphicsDrivers.SYSTEM))
        assertNotNull(crash(adreno, GraphicsDrivers.SYSTEM)?.restore)

        assertTrue(GraphicsRecovery.apply(context, adreno, RecoveryChoice.RESTORE))
        assertNull(GraphicsDrivers.chosen(context))
        assertEquals(GraphicsWrapper.AUTO, WrapperSettings.chosen(context))
        assertEquals(RenderSize.DEFAULT, RenderSizes.selected)
    }

    @Test fun neverBringsBackPanVkWithoutConsent() {
        assertTrue(WrapperSettings.chooseDriver(context, mali, GraphicsDrivers.PANVK, confirmed = true))
        play(GraphicsDrivers.PANVK)
        GraphicsRecovery.onWorking()

        WrapperSettings.chooseDriver(context, mali, GraphicsDrivers.SYSTEM)
        assertNull(crash(mali, GraphicsDrivers.SYSTEM))
        val prompt = crash(mali, GraphicsDrivers.SYSTEM)
        assertNotNull(prompt)
        assertNull(prompt?.restore)
        assertFalse(GraphicsRecovery.apply(context, mali, RecoveryChoice.RESTORE))
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.chosen(context))
    }

    @Test fun systemAndAutomaticReplaceTheManualChoices() {
        WrapperSettings.choose(context, GraphicsWrapper.GAMENATIVE)
        GraphicsRecovery.apply(context, adreno, RecoveryChoice.SYSTEM)
        assertEquals(GraphicsDrivers.SYSTEM, GraphicsDrivers.chosen(context))
        assertEquals(GraphicsWrapper.AUTO, WrapperSettings.chosen(context))
        GraphicsRecovery.apply(context, adreno, RecoveryChoice.AUTOMATIC)
        assertNull(GraphicsDrivers.chosen(context))
    }

    @Test fun theReportHoldsReasonTimeAndStatusOnly() {
        val text = GraphicsRecovery.exitReport(listOf(ProcessExit(4321, "app.test", ApplicationExitInfo.REASON_CRASH_NATIVE, 11, now)))
        assertTrue(text.contains("native crash (reason 5, status 11)"))
        assertFalse(text.contains("4321"))
        assertFalse(text.contains("app.test"))
        assertTrue(GraphicsRecovery.exitReport(emptyList()).contains("none recorded"))
    }
}

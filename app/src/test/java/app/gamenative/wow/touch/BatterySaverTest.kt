package app.gamenative.wow.touch

import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Test

class BatterySaverTest {
    private val after = 60_000L

    private fun cap(
        idle: Long,
        visible: Boolean = true,
        loading: Boolean = false,
        enabled: Boolean = true,
    ) = BatterySaver.autoCap(enabled, visible, idle, after, loading)

    @Test
    fun playing() = assertEquals(0, cap(idle = 0))

    @Test
    fun background() = assertEquals(BatterySaver.BACKGROUND_FPS, cap(idle = 0, visible = false))

    @Test
    fun idle() {
        assertEquals(0, cap(idle = after - 1))
        assertEquals(BatterySaver.IDLE_FPS, cap(idle = after))
        assertEquals(BatterySaver.DEEP_IDLE_FPS, cap(idle = after * 5))
    }

    @Test
    fun loadingWaitsOutARecentInput() {
        assertEquals(0, cap(idle = 2_999, loading = true))
        assertEquals(BatterySaver.IDLE_FPS, cap(idle = 3_000, loading = true))
    }

    @Test
    fun touchRestores() {
        assertEquals(0, cap(idle = 0, loading = true))
        assertEquals(0, cap(idle = 0))
    }

    @Test
    fun switchedOff() = assertEquals(0, cap(idle = after * 5, visible = false, loading = true, enabled = false))

    @Test
    fun playersOwnCapIsKeptWhenLower() {
        assertEquals(60, BatterySaver.lower(60, 0))
        assertEquals(30, BatterySaver.lower(60, 30))
        assertEquals(20, BatterySaver.lower(20, 30))
        assertEquals(8, BatterySaver.lower(0, 8))
        assertEquals(0, BatterySaver.lower(0, 0))
    }

    @Test
    fun thermalStatusMapsToSteppedProtectiveCaps() {
        assertEquals(0, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_NONE))
        assertEquals(0, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals(BatterySaver.THERMAL_MODERATE_FPS, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(BatterySaver.THERMAL_SEVERE_FPS, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_SEVERE))
        assertEquals(BatterySaver.THERMAL_CRITICAL_FPS, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_CRITICAL))
        assertEquals(BatterySaver.THERMAL_CRITICAL_FPS, BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_EMERGENCY))
    }

    @Test
    fun thermalCapCombinesWithIdleAndBackgroundAndRespectsOptInToggle() {
        // Opt-in toggle off: thermal cap never applies even when idle saver is on.
        assertEquals(0, BatterySaver.combinedCap(true, true, 0, after, false, thermalEnabled = false, thermalCap = 30))
        // Opt-in toggle on: applies independently of idle saver.
        assertEquals(45, BatterySaver.combinedCap(false, true, 0, after, false, thermalEnabled = true, thermalCap = 45))
        assertEquals(45, BatterySaver.combinedCap(true, true, 0, after, false, thermalEnabled = true, thermalCap = 45))
        // Stricter cap wins between idle/background and thermal.
        assertEquals(30, BatterySaver.combinedCap(true, true, after, after, false, thermalEnabled = true, thermalCap = 45))
        assertEquals(20, BatterySaver.combinedCap(true, true, after, after, false, thermalEnabled = true, thermalCap = 20))
        assertEquals(BatterySaver.BACKGROUND_FPS, BatterySaver.combinedCap(true, false, 0, after, false, thermalEnabled = true, thermalCap = 20))
    }

    @Test
    fun thermalTrackerDebouncesSpikesAndCoolsDownWithHysteresis() {
        val tracker = ThermalCapTracker(holdHotMs = 1_000L, cooldownMs = 10_000L)

        // Single brief spike does not dip FPS.
        assertEquals(0, tracker.update(45, nowMs = 0L))
        assertEquals(0, tracker.update(45, nowMs = 500L))
        assertEquals(0, tracker.update(0, nowMs = 700L))

        // Sustained moderate heat engages 45 FPS after holdHotMs.
        assertEquals(0, tracker.update(45, nowMs = 1_000L))
        assertEquals(0, tracker.update(45, nowMs = 1_500L))
        assertEquals(45, tracker.update(45, nowMs = 2_000L))

        // Escalating to severe tightens to 30 FPS after holdHotMs.
        assertEquals(45, tracker.update(30, nowMs = 3_000L))
        assertEquals(30, tracker.update(30, nowMs = 4_000L))

        // Cooling down waits out cooldownMs before releasing the cap.
        assertEquals(30, tracker.update(0, nowMs = 5_000L))
        assertEquals(30, tracker.update(0, nowMs = 14_500L))
        assertEquals(0, tracker.update(0, nowMs = 15_000L))
    }

    @Test
    fun oneReadingAtTheEndOfTheWaitSkipsNoStep() {
        val tracker = ThermalCapTracker(holdHotMs = 1_000L, cooldownMs = 10_000L)
        tracker.update(45, nowMs = 0L)
        tracker.update(45, nowMs = 500L)
        assertEquals(45, tracker.update(20, nowMs = 1_000L))
        tracker.update(20, nowMs = 1_500L)
        assertEquals(20, tracker.update(20, nowMs = 2_500L))

        tracker.update(30, nowMs = 3_000L)
        assertEquals(30, tracker.update(0, nowMs = 13_000L))
        tracker.update(0, nowMs = 13_500L)
        assertEquals(30, tracker.update(0, nowMs = 23_000L))
        assertEquals(0, tracker.update(0, nowMs = 23_500L))
    }

    private fun route(present: Int, shm: Int, hint: Int) = BatterySaver.CapRoute(present, shm, hint)

    private fun native(user: Int, auto: Int, multiplier: Int = 2) =
        BatterySaver.route(user, auto, fgAvailable = true, multiplier = multiplier, native = true)

    private fun legacy(user: Int, auto: Int, multiplier: Int = 2) =
        BatterySaver.route(user, auto, fgAvailable = true, multiplier = multiplier, native = false)

    @Test
    fun routeWithoutGenerationPacesPresentAndShmOnBothBackends() {
        for (backend in listOf(true, false)) {
            assertEquals(route(20, 20, 20), BatterySaver.route(20, 0, fgAvailable = false, multiplier = 2, native = backend))
            assertEquals(route(20, 20, 20), BatterySaver.route(20, 0, fgAvailable = true, multiplier = 1, native = backend))
            assertEquals(route(0, 0, 0), BatterySaver.route(0, 0, fgAvailable = true, multiplier = 1, native = backend))
        }
    }

    @Test
    fun nativeGenerationHoldsTheGameToThePlayersCapUnchanged() {
        // 35 means 35 game frames before interpolation, at every multiplier.
        for (multiplier in 2..4) assertEquals(route(35, 35, 0), native(35, 0, multiplier))
    }

    @Test
    fun nativeGenerationWithoutACapIsNotPaced() {
        assertEquals(route(0, 0, 0), native(0, 0))
    }

    @Test
    fun theLowestCapWinsWithNativeGeneration() {
        assertEquals(route(20, 20, 0), native(60, 20))
        assertEquals(route(20, 20, 0), native(20, 45))
        val idle = cap(idle = after)
        assertEquals(route(idle, idle, 0), native(0, idle))
        // Input lifts the idle cap and only the player's own limit stays.
        assertEquals(route(60, 60, 0), native(60, cap(idle = 0)))
    }

    @Test
    fun legacyGenerationStillBypassesPresent() {
        assertEquals(route(0, 20, 0), legacy(20, 0))
        assertEquals(route(0, 15, 0), legacy(0, 15, multiplier = 3))
    }

    @Test
    fun midSessionChangesRouteEachStep() {
        // Cap on, generation switched 1x -> 2x -> 1x, cap removed.
        val steps = listOf(20 to 1, 20 to 2, 20 to 1, 0 to 1)
        assertEquals(listOf(20, 20, 20, 0), steps.map { (user, mult) -> native(user, 0, mult).present })
        assertEquals(listOf(20, 0, 20, 0), steps.map { (user, mult) -> native(user, 0, mult).hint })
        assertEquals(listOf(20, 0, 20, 0), steps.map { (user, mult) -> legacy(user, 0, mult).present })
        assertEquals(listOf(20, 20, 20, 0), steps.map { (user, mult) -> legacy(user, 0, mult).shm })
    }

    @Test
    fun automaticCapsNeverReachTheHint() {
        val idle = cap(idle = after)
        assertEquals(route(idle, idle, 0), BatterySaver.route(0, idle, fgAvailable = false, multiplier = 0, native = true))
        assertEquals(route(20, 20, 60), BatterySaver.route(60, 20, fgAvailable = false, multiplier = 0, native = true))
    }

    @Test
    fun thermalHoldReachesPresentWithNativeGenerationOnly() {
        val tracker = ThermalCapTracker(holdHotMs = 1_000L, cooldownMs = 10_000L)
        val thermalAt = { now: Long -> tracker.update(BatterySaver.thermalCapForStatus(PowerManager.THERMAL_STATUS_SEVERE), now) }
        thermalAt(0L)
        val held = thermalAt(1_000L)
        assertEquals(BatterySaver.THERMAL_SEVERE_FPS, held)
        val auto = BatterySaver.combinedCap(false, true, 0, after, false, thermalEnabled = true, thermalCap = held)
        assertEquals(route(30, 30, 0), native(0, auto))
        assertEquals(route(0, 30, 0), legacy(0, auto))
        // With the protection off, the same heat caps nothing.
        val off = BatterySaver.combinedCap(false, true, 0, after, false, thermalEnabled = false, thermalCap = held)
        assertEquals(route(0, 0, 0), native(0, off))
    }
}

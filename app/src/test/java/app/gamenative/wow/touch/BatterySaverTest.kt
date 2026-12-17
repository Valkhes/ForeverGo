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
}

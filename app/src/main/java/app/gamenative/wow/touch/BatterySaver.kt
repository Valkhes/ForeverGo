package app.gamenative.wow.touch

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.abs
import timber.log.Timber

/**
 * Hysteresis filter for thermal FPS caps: tightening requires [holdHotMs] so a single noisy
 * sensor spike does not dip FPS, while relaxing requires [cooldownMs] so the device cools
 * down instead of oscillating across a thermal threshold. It moves to the cap nearest the active one that was asked for
 * during the wait, so one reading at the end can't skip a step. Pure, unit tested.
 */
internal class ThermalCapTracker(
    private val holdHotMs: Long = HOLD_HOT_MS,
    private val cooldownMs: Long = COOLDOWN_MS,
) {
    var activeCap: Int = 0
        private set

    private var pendingCap: Int = -1
    private var pendingSince: Long = -1L

    fun update(targetCap: Int, nowMs: Long): Int {
        if (targetCap == activeCap) {
            pendingCap = -1
            pendingSince = -1L
            return activeCap
        }
        val stricter = isStricter(targetCap, activeCap)
        if (pendingCap < 0 || isStricter(pendingCap, activeCap) != stricter) {
            pendingSince = nowMs
            pendingCap = targetCap
        } else if (isStricter(pendingCap, targetCap) == stricter) {
            pendingCap = targetCap
        }
        val waitMs = if (stricter) holdHotMs else cooldownMs
        if (nowMs - pendingSince >= waitMs) {
            activeCap = pendingCap
            pendingCap = -1
            pendingSince = -1L
        }
        return activeCap
    }

    fun reset(): Int {
        activeCap = 0
        pendingCap = -1
        pendingSince = -1L
        return 0
    }

    private fun isStricter(candidate: Int, current: Int): Boolean = when {
        candidate == current -> false
        current == 0 -> candidate > 0
        candidate == 0 -> false
        else -> candidate < current
    }

    companion object {
        const val HOLD_HOT_MS = 1_000L
        const val COOLDOWN_MS = 10_000L
    }
}

/**
 * Automatic frame cap on top of the player's own limiter: low while the app isn't visible, while nobody is playing
 * (no input, or a loading / login screen), and stepped down smoothly when the device enters Android thermal
 * throttling. The cap is never written to the limiter's settings. Main thread only.
 */
object BatterySaver {
    const val BACKGROUND_FPS = 8   // the game's own maxFPSBk, which never fires here: the game isn't told it lost focus
    const val IDLE_FPS = 30
    const val DEEP_IDLE_FPS = 15
    const val THERMAL_MODERATE_FPS = 45
    const val THERMAL_SEVERE_FPS = 30
    const val THERMAL_CRITICAL_FPS = 20
    private const val DEEP_FACTOR = 5
    private const val LOADING_GRACE_MS = 3000L
    private const val POLL_MS = 500L
    private const val STICK_REST = 0.3f
    private val AXES = intArrayOf(
        MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_HAT_X,
        MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER,
    )

    /** The automatic cap in FPS; 0 = none. */
    var cap = 0
        private set

    /** Current thermal component of [cap]; 0 = not thermally throttled. */
    var thermalCap = 0
        private set

    private var visible = true
    private var touching = false
    private var stickHeld = false
    private var inputAt = 0L
    private var startedAt = 0L
    private var context: Context? = null
    private var powerManager: PowerManager? = null
    private var onCap: (() -> Unit)? = null
    private val thermalTracker = ThermalCapTracker()

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val ticker = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, POLL_MS)
        }
    }

    /** Maps [PowerManager.getCurrentThermalStatus] to a protective FPS cap (0 = uncapped). Pure, unit tested. */
    fun thermalCapForStatus(status: Int): Int = when {
        status >= PowerManager.THERMAL_STATUS_CRITICAL -> THERMAL_CRITICAL_FPS
        status == PowerManager.THERMAL_STATUS_SEVERE -> THERMAL_SEVERE_FPS
        status == PowerManager.THERMAL_STATUS_MODERATE -> THERMAL_MODERATE_FPS
        else -> 0
    }

    /** Pure, unit tested. [idleMs] is 0 while a finger or a pad stick is held. */
    fun autoCap(enabled: Boolean, visible: Boolean, idleMs: Long, idleAfterMs: Long, loading: Boolean) = when {
        !enabled -> 0
        !visible -> BACKGROUND_FPS
        idleMs >= idleAfterMs * DEEP_FACTOR -> DEEP_IDLE_FPS
        idleMs >= idleAfterMs -> IDLE_FPS
        // A recent input keeps full speed: a stale beacon also means a hidden UI, and the login screen takes taps.
        loading && idleMs >= LOADING_GRACE_MS -> IDLE_FPS
        else -> 0
    }

    /** Combines the idle/background cap with the opt-in thermal cap, keeping whichever is stricter. Pure, unit tested. */
    fun combinedCap(
        idleEnabled: Boolean,
        visible: Boolean,
        idleMs: Long,
        idleAfterMs: Long,
        loading: Boolean,
        thermalEnabled: Boolean,
        thermalCap: Int,
    ): Int {
        val idleCap = autoCap(idleEnabled, visible, idleMs, idleAfterMs, loading)
        return lower(idleCap, if (thermalEnabled) thermalCap else 0)
    }

    /** The lower of two caps, where 0 means uncapped. Pure, unit tested. */
    fun lower(user: Int, auto: Int) = if (user <= 0) auto else if (auto <= 0) user else minOf(user, auto)

    /** What each engine gets for a player limit and an automatic cap. */
    data class CapRoute(val present: Int, val shm: Int, val hint: Int)

    /**
     * The caps count game frames, before any are generated. At 2x or more the legacy layer presents the multiplied frames
     * through the X server and paces them itself, so the Present pacer stays off there; native generates after it, so the
     * pacer holds the game to the cap, and keeps doing so when interpolation fails. The display hint would clamp the
     * multiplied output, so it is 0 on both, and it never takes the automatic cap. Pure, unit tested.
     */
    fun route(user: Int, auto: Int, fgAvailable: Boolean, multiplier: Int, native: Boolean): CapRoute {
        val paced = lower(user, auto)
        val multiplied = fgAvailable && multiplier >= 2
        return CapRoute(present = if (multiplied && !native) 0 else paced, shm = paced, hint = if (multiplied) 0 else user)
    }

    /** [changed] runs whenever [cap] changes. */
    fun start(context: Context, changed: () -> Unit) {
        val appContext = context.applicationContext
        this.context = appContext
        powerManager = appContext.getSystemService(PowerManager::class.java)
        onCap = changed
        startedAt = SystemClock.uptimeMillis()
        inputAt = startedAt
        touching = false
        stickHeld = false
        thermalCap = thermalTracker.reset()
        handler.removeCallbacks(ticker)
        ticker.run()
    }

    fun stop() {
        handler.removeCallbacks(ticker)
        context = null
        powerManager = null
        onCap = null
        cap = 0
        thermalCap = thermalTracker.reset()
    }

    fun onVisible(on: Boolean) {
        visible = on
        if (on) inputAt = SystemClock.uptimeMillis()
        // A finger or stick released while hidden never reports it.
        touching = false
        stickHeld = false
        update()
    }

    fun onTouch(event: MotionEvent) {
        touching = event.actionMasked != MotionEvent.ACTION_UP && event.actionMasked != MotionEvent.ACTION_CANCEL
        onInput()
    }

    /** Pad sticks rest off-centre and keep reporting, so only a real deflection counts; every other source does. */
    fun onMotion(event: MotionEvent) {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val was = stickHeld
            stickHeld = AXES.any { abs(event.getAxisValue(it)) > STICK_REST }
            if (!was && !stickHeld) return
        }
        onInput()
    }

    fun onInput() {
        inputAt = SystemClock.uptimeMillis()
        // Input can't lift a thermal cap, and reading the heat for every touch event is a call to the system each time.
        if (cap != thermalCap) update()
    }

    private fun readThermalStatus(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return PowerManager.THERMAL_STATUS_NONE
        return runCatching { powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }
            .getOrDefault(PowerManager.THERMAL_STATUS_NONE)
    }

    private fun update() {
        val context = context ?: return
        val now = SystemClock.uptimeMillis()
        // Chat typed on the soft keyboard never reaches the activity's input events.
        if (touching || stickHeld || TouchSession.beacon?.typing == true) inputAt = now
        // Only a beacon that was there can go missing: with the addon or beacon off, nothing here means "loading".
        val loading = TouchSession.beaconAt > startedAt && TouchSession.beacon == null && TouchSession.ui?.movie != true
        val idleEnabled = TouchSettings.batterySaver(context)
        val thermalEnabled = TouchSettings.thermalProtection(context)
        val idleAfterMs = TouchSettings.idleSeconds(context) * 1000L
        val nextThermal = if (thermalEnabled) {
            thermalTracker.update(thermalCapForStatus(readThermalStatus()), now)
        } else {
            thermalTracker.reset()
        }
        if (nextThermal != thermalCap) {
            Timber.i("BatterySaver thermal cap: %d -> %d fps", thermalCap, nextThermal)
            thermalCap = nextThermal
        }
        val next = combinedCap(idleEnabled, visible, now - inputAt, idleAfterMs, loading, thermalEnabled, nextThermal)
        if (next == cap) return

        cap = next
        onCap?.invoke()
    }
}

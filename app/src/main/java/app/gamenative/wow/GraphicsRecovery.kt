package app.gamenative.wow

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Process
import app.gamenative.PluviaApp
import app.gamenative.events.AndroidEvent
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.product.RenderSize
import app.gamenative.wow.product.RenderSizes
import com.winlator.container.ContainerManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject
import timber.log.Timber

/** [restore] is the last working setup as it would be applied, or null when there's none that can be. */
internal data class RecoveryPrompt(val failed: GraphicsSetup, val exits: Int, val restore: GraphicsSetup?)

internal enum class RecoveryChoice { RESTORE, AUTOMATIC, SYSTEM, KEEP }

/**
 * Offers a way back when the app or the game keeps dying soon after the game starts with the same graphics choices. It never
 * changes a setting by itself.
 *
 * A launch is written down when the game starts ([begin]) and struck out again by any exit the app lives to see ([ended], or
 * [guestExited] for a fault, which counts) or by enough time in the game ([onWorking]). One still there at the next app start
 * means the process died with the game open; [review] then asks Android why, once, and counts only faults. A launch that ends
 * any other way ends the streak too.
 */
@SuppressLint("ApplySharedPref") // A crash can follow within milliseconds, so these small writes can't wait for apply().
internal object GraphicsRecovery {
    private const val PREFS = "graphics_recovery"
    private const val ATTEMPT = "attempt"
    private const val STREAK = "streak"
    private const val WORKING = "working"
    private const val GUEST_STATUS = "guest_status"
    private const val REPORTED_EXITS = 5

    private var pending: GraphicsSetup? = null

    /** The application context while this process has a launch written down. Tests clear it to stand in for a new process. */
    @SuppressLint("StaticFieldLeak")
    internal var live: Context? = null

    /** Every exit the app hears about before it tears the game down. Its own toString, because off() matches on that. */
    private object ExitListener : (AndroidEvent<Unit>) -> Unit {
        override fun invoke(event: AndroidEvent<Unit>) = ended()
        override fun toString() = "GraphicsRecovery.ExitListener"
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun updatedAt(context: Context) =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    internal fun current(context: Context, effectiveDriver: String) = GraphicsSetup(
        WrapperSettings.chosen(context),
        GraphicsDrivers.chosen(context),
        effectiveDriver,
        GraphicsTuning.snapshot(context),
        RenderSizes.selected.key,
    )

    private fun automaticDriver(context: Context, gpu: GpuProfile) =
        GraphicsDrivers.applyTo(GraphicsDrivers.driversDir(context), gpu, null).driver

    /** The setup [containerId] was just prepared with. Reads the container, which holds the driver left after any fallback. */
    fun capture(context: Context, gpu: GpuProfile, containerId: String): GraphicsSetup? = runCatching {
        val driver = ContainerManager(context).getContainerById(containerId)?.graphicsDriverVersion?.takeIf { it.isNotBlank() }
            ?: GraphicsDrivers.applyTo(GraphicsDrivers.driversDir(context), gpu, GraphicsDrivers.chosen(context)).driver
        current(context, driver)
    }.onFailure { Timber.w(it, "Graphics recovery can't follow this launch") }.getOrNull()

    /**
     * The launcher passed the game on. Nothing is saved yet: the steps before the game starts can still be canceled or fail.
     * Main thread, like the other event listeners.
     */
    @Synchronized
    fun handOff(setup: GraphicsSetup?) {
        pending = setup
        if (setup == null) return
        PluviaApp.events.off<AndroidEvent.ForceCloseApp, Unit>(ExitListener)
        PluviaApp.events.off<AndroidEvent.ActivityDestroyed, Unit>(ExitListener)
        PluviaApp.events.off<AndroidEvent.GuestProgramTerminated, Unit>(ExitListener)
        PluviaApp.events.on<AndroidEvent.ForceCloseApp, Unit>(ExitListener)
        PluviaApp.events.on<AndroidEvent.ActivityDestroyed, Unit>(ExitListener)
        PluviaApp.events.on<AndroidEvent.GuestProgramTerminated, Unit>(ExitListener)
    }

    /** The game itself starts. Only the first call after a [handOff] counts, so it's safe to call for every game window. */
    @Synchronized
    fun begin(context: Context, now: Long = System.currentTimeMillis()) {
        val setup = pending ?: return
        pending = null
        val app = context.applicationContext
        prefs(app).edit().putString(ATTEMPT, encode(LaunchAttempt(setup, Process.myPid(), now))).remove(GUEST_STATUS).commit()
        live = app
    }

    /**
     * The game's outer process ended with [status], which is kept for the report. An early fault in a launch that's still
     * followed counts here and settles it, so neither the closing that comes next nor [review] sees it again.
     */
    @Synchronized
    fun guestExited(context: Context, status: Int, now: Long = System.currentTimeMillis()) {
        val prefs = prefs(context.applicationContext)
        val attempt = if (live != null) decodeAttempt(prefs.getString(ATTEMPT, null)) else null
        prefs.edit().apply {
            putInt(GUEST_STATUS, status)
            if (attempt != null && isEarlyGuestFault(attempt, status, now)) {
                live = null
                remove(ATTEMPT)
                putString(STREAK, encode(nextStreak(decodeStreak(prefs.getString(STREAK, null)), attempt.setup, now, updatedAt(context))))
            }
        }.commit()
    }

    /**
     * The launch is over while the app lives: canceled, closed by the player, or the game ended without a clear fault. It's
     * dropped uncounted, and one that had started ends the streak.
     */
    @Synchronized
    fun ended() {
        pending = null
        val app = live ?: return
        live = null
        prefs(app).edit().remove(ATTEMPT).remove(STREAK).commit()
    }

    /** The launch lasted: its setup is the one to go back to, and a later crash isn't an early one. */
    @Synchronized
    fun onWorking() {
        val app = live ?: return
        val attempt = decodeAttempt(prefs(app).getString(ATTEMPT, null))
        live = null
        prefs(app).edit().apply {
            if (attempt != null) putString(WORKING, encode(attempt.setup).toString())
            remove(ATTEMPT)
            remove(STREAK)
        }.commit()
    }

    /** Whether the graphics chosen now are the ones that last lasted in the game world. The resolution can differ: it isn't what fails. */
    fun hasWorked(context: Context): Boolean {
        val now = current(context, "")
        return decodeSetup(prefs(context).getString(WORKING, null))?.copy(resolution = now.resolution)?.sameChoices(now) == true
    }

    /** Settles the launch an earlier process left behind, then says whether to offer recovery. [gpu] is only asked for then. */
    @Synchronized
    fun review(
        context: Context,
        exits: (Int) -> List<ProcessExit> = { pid -> processExits(context, pid) },
        now: Long = System.currentTimeMillis(),
        gpu: () -> GpuProfile,
    ): RecoveryPrompt? {
        // The launcher can come back before the closing game screen has gone; that launch is this process's own.
        if (live != null) return null
        val prefs = prefs(context)
        val updatedAt = updatedAt(context)
        if (prefs.contains(ATTEMPT)) settle(context, prefs, updatedAt, exits)

        val streak = decodeStreak(prefs.getString(STREAK, null)) ?: return null
        if (!isCurrent(streak, now, updatedAt)) {
            prefs.edit().remove(STREAK).commit()
            return null
        }
        if (!needsRecovery(streak, current(context, ""))) return null
        return RecoveryPrompt(streak.setup, streak.count, restorable(context, gpu()))
    }

    private fun settle(context: Context, prefs: SharedPreferences, updatedAt: Long, exits: (Int) -> List<ProcessExit>) {
        val attempt = decodeAttempt(prefs.getString(ATTEMPT, null))
        val exit = attempt?.let { abnormalEarlyExit(it, exits(it.pid), context.applicationInfo.processName, updatedAt) }
        // One commit, so a launch is counted once at most.
        prefs.edit().apply {
            remove(ATTEMPT)
            if (attempt != null && exit != null) {
                Timber.w("The app ended early in the last game: ${exitReasonName(exit.reason)}, status ${exit.status}")
                putString(STREAK, encode(nextStreak(decodeStreak(prefs.getString(STREAK, null)), attempt.setup, exit.at, updatedAt)))
            } else {
                // Closed on purpose, late, updated since or no clear reason: the early exits aren't in a row any more.
                remove(STREAK)
            }
        }.commit()
    }

    /** The last working setup as today's choices, or null when it's gone, needs consent again or is what's already chosen. */
    private fun restorable(context: Context, gpu: GpuProfile): GraphicsSetup? {
        val working = decodeSetup(prefs(context).getString(WORKING, null)) ?: return null
        val driver = driverToRestore(working, automaticDriver(context, gpu))
        val installed = GraphicsDrivers.list(context, gpu).map { it.name }
        if (!canRestoreDriver(driver, GraphicsDrivers.chosen(context), installed, WrapperSettings.needsWarning(gpu, driver))) return null
        return working.copy(driver = driver).takeUnless { it.sameChoices(current(context, "")) }
    }

    /** Applies the player's answer. False when the last working setup can't be restored after all; nothing is changed then. */
    @Synchronized
    fun apply(context: Context, gpu: GpuProfile, choice: RecoveryChoice): Boolean {
        WrapperSettings.clearUnconfirmedDriver(context, gpu)
        when (choice) {
            RecoveryChoice.RESTORE -> {
                val setup = restorable(context, gpu) ?: return false
                // An unchanged choice keeps its confirmation; chooseDriver refuses a new one that would need it.
                if (setup.driver != GraphicsDrivers.chosen(context) && !WrapperSettings.chooseDriver(context, gpu, setup.driver)) return false
                WrapperSettings.choose(context, setup.wrapper)
                GraphicsTuning.restore(context, setup.tuning)
                RenderSizes.save(context, RenderSize.fromKey(setup.resolution))
            }
            RecoveryChoice.AUTOMATIC, RecoveryChoice.SYSTEM -> {
                WrapperSettings.reset(context, gpu)
                GraphicsTuning.reset(context)
                if (choice == RecoveryChoice.SYSTEM) WrapperSettings.chooseDriver(context, gpu, GraphicsDrivers.SYSTEM)
            }
            RecoveryChoice.KEEP -> Unit
        }
        // Answered: the next offer takes a new streak.
        prefs(context).edit().remove(STREAK).commit()
        return true
    }

    /**
     * Android's reasons for the app's last exits, whatever caused them, and the last game's own exit status, for the debug
     * report and Copy diagnostics.
     */
    fun exitReport(context: Context): String {
        val app = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            "App exits\nneeds Android 11\n"
        } else {
            exitReport(processExits(context).filter { it.process == context.applicationInfo.processName })
        }
        return "$app\nLast game launch, Wine exit status: ${guestStatus(context) ?: "none recorded"}\n"
    }

    /** The status [guestExited] kept, or null when the last launch hasn't ended by itself. */
    internal fun guestStatus(context: Context): Int? = prefs(context).run { if (contains(GUEST_STATUS)) getInt(GUEST_STATUS, 0) else null }

    internal fun exitReport(exits: List<ProcessExit>): String = buildString {
        appendLine("App exits (latest first)")
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        exits.sortedByDescending { it.at }.take(REPORTED_EXITS).forEach {
            val reason = "${exitReasonName(it.reason)} (reason ${it.reason}, status ${it.status})"
            appendLine("${time.format(Date(it.at))} $reason${exitDetails(it)}")
        }
        if (exits.isEmpty()) appendLine("none recorded")
    }

    internal fun processExits(context: Context, pid: Int = 0): List<ProcessExit> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, pid, 0)
                .map { ProcessExit(it.pid, it.processName, it.reason, it.status, it.timestamp, it.importance, it.pss, it.rss) }
        }.onFailure { Timber.w(it, "Couldn't read the app's exit reasons") }.getOrDefault(emptyList())
    }

    private fun encode(setup: GraphicsSetup): JSONObject = JSONObject()
        .put("wrapper", setup.wrapper.name)
        .put("driver", setup.driver ?: JSONObject.NULL)
        .put("effective", setup.effectiveDriver)
        .put("tuning", setup.tuning)
        .put("resolution", setup.resolution)

    private fun encode(attempt: LaunchAttempt): String =
        JSONObject().put("setup", encode(attempt.setup)).put("pid", attempt.pid).put("at", attempt.startedAt).toString()

    private fun encode(streak: ExitStreak): String =
        JSONObject().put("setup", encode(streak.setup)).put("count", streak.count).put("at", streak.lastAt).toString()

    private fun setup(json: JSONObject) = GraphicsSetup(
        GraphicsWrapper.valueOf(json.getString("wrapper")),
        if (json.isNull("driver")) null else json.getString("driver"),
        json.getString("effective"),
        json.getString("tuning"),
        json.getString("resolution"),
    )

    // Anything unreadable counts as not there.
    private fun <T> decode(text: String?, read: (JSONObject) -> T): T? = text?.let { runCatching { read(JSONObject(it)) }.getOrNull() }

    private fun decodeSetup(text: String?) = decode(text) { setup(it) }

    private fun decodeAttempt(text: String?) =
        decode(text) { LaunchAttempt(setup(it.getJSONObject("setup")), it.getInt("pid"), it.getLong("at")) }

    private fun decodeStreak(text: String?) =
        decode(text) { ExitStreak(setup(it.getJSONObject("setup")), it.getInt("count"), it.getLong("at")) }
}

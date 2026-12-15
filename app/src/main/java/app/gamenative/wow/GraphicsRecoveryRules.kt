package app.gamenative.wow

import android.app.ActivityManager.RunningAppProcessInfo
import android.app.ApplicationExitInfo

/** An exit later than this after the game started isn't a start-up problem. */
internal const val EARLY_EXIT_MS = 5 * 60_000L

/** Time in the game world after which a graphics setup counts as working. */
internal const val SUSTAINED_PLAY_MS = 3 * 60_000L

/** Unexpected early exits in a row, with one setup, before recovery is offered. */
internal const val EXITS_BEFORE_RECOVERY = 2

/** Exits further apart than this aren't a streak. */
internal const val STREAK_WINDOW_MS = 24 * 60 * 60_000L

/**
 * The graphics choices of one launch. [driver] is the saved choice (null for Automatic), [effectiveDriver] the one the
 * game really got, e.g. System when the PanVK check fell back.
 */
internal data class GraphicsSetup(
    val wrapper: GraphicsWrapper,
    val driver: String?,
    val effectiveDriver: String,
    val tuning: String,
    val resolution: String,
) {
    /** Whether Settings shows the same for both, whatever driver each launch ended up with. */
    fun sameChoices(other: GraphicsSetup) = copy(effectiveDriver = "") == other.copy(effectiveDriver = "")
}

/** A launch that reached the game: the app process it ran in and the wall-clock time. */
internal data class LaunchAttempt(val setup: GraphicsSetup, val pid: Int, val startedAt: Long)

/**
 * The parts of Android's ApplicationExitInfo the app keeps. Its description and traces can hold paths, so they're never read.
 * [importance], [pssKb] and [rssKb] are only for reports, and 0 when Android didn't say.
 */
internal data class ProcessExit(
    val pid: Int,
    val process: String,
    val reason: Int,
    val status: Int,
    val at: Long,
    val importance: Int = 0,
    val pssKb: Long = 0,
    val rssKb: Long = 0,
)

internal data class ExitStreak(val setup: GraphicsSetup, val count: Int, val lastAt: Long)

// SIGILL, SIGTRAP, SIGABRT, SIGBUS, SIGFPE, SIGSEGV, SIGSYS. SIGKILL stays out: Android and vendor task killers use it too.
private val FAULT_SIGNALS = setOf(4, 5, 6, 7, 8, 11, 31)

/** Only exits Android itself reports as a fault. Low memory, the user, updates and unknown reasons prove nothing about graphics. */
internal fun isAbnormal(reason: Int, status: Int) = when (reason) {
    ApplicationExitInfo.REASON_CRASH,
    ApplicationExitInfo.REASON_CRASH_NATIVE,
    ApplicationExitInfo.REASON_ANR,
    -> true
    ApplicationExitInfo.REASON_SIGNALED -> status in FAULT_SIGNALS
    else -> false
}

/**
 * The abnormal early exit that ended [attempt], or null when its process ended any other way, has no record, or the app was
 * updated since. Process ids are reused, so the record must also be for the main [process] and the first one after the start.
 */
internal fun abnormalEarlyExit(attempt: LaunchAttempt, exits: List<ProcessExit>, process: String, updatedAt: Long): ProcessExit? {
    if (updatedAt > attempt.startedAt) return null
    return exits.filter { it.pid == attempt.pid && it.process == process && it.at >= attempt.startedAt }
        .minByOrNull { it.at }
        ?.takeIf { isAbnormal(it.reason, it.status) && it.at - attempt.startedAt <= EARLY_EXIT_MS }
}

/**
 * Whether the game's exit [status] says its outer process died of a fault. Process.waitFor() reports a signal as 128 + its number.
 * That process is Wine's, so a crash Wine handles itself ends with some other status, which proves nothing and isn't counted.
 */
internal fun isGuestFault(status: Int) = status - 128 in FAULT_SIGNALS

/** A guest fault soon enough after the start to count against the setup. */
internal fun isEarlyGuestFault(attempt: LaunchAttempt, status: Int, at: Long) =
    isGuestFault(status) && at - attempt.startedAt in 0..EARLY_EXIT_MS

/** Whether [streak] still says something at [now]: recent enough, and from the installed version of the app. */
internal fun isCurrent(streak: ExitStreak, now: Long, updatedAt: Long) =
    now - streak.lastAt in 0..STREAK_WINDOW_MS && updatedAt <= streak.lastAt

internal fun nextStreak(previous: ExitStreak?, setup: GraphicsSetup, at: Long, updatedAt: Long): ExitStreak {
    val before = previous?.takeIf { it.setup == setup && isCurrent(it, at, updatedAt) }?.count ?: 0
    return ExitStreak(setup, before + 1, at)
}

/** Whether to offer recovery for a [streak] that [isCurrent]: enough exits, and the failing choices are still the [current] ones. */
internal fun needsRecovery(streak: ExitStreak, current: GraphicsSetup) =
    streak.count >= EXITS_BEFORE_RECOVERY && streak.setup.sameChoices(current)

/** The driver choice that brings back what [working] ran on: Automatic only while it still picks the same driver. */
internal fun driverToRestore(working: GraphicsSetup, automatic: String): String? =
    if (working.driver == null && working.effectiveDriver == automatic) null else working.effectiveDriver

/**
 * Whether [driver] may be put back without asking: it must be [installed], and one that needs the experimental warning only
 * counts while it's still the confirmed choice. Choosing anything else withdrew that consent.
 */
internal fun canRestoreDriver(driver: String?, chosen: String?, installed: Collection<String>, experimental: Boolean) =
    driver == null || (driver in installed && (!experimental || driver == chosen))

/**
 * Adds up the time the addon's beacon is on screen, so login, loading and a frozen or backgrounded game don't count.
 * Ticked by the touch session, so it ends with the game. [tick] is true once, when [SUSTAINED_PLAY_MS] is reached.
 */
internal class SustainedPlay {
    private var last = -1L
    private var played = 0L
    private var done = false

    fun tick(now: Long, inGame: Boolean): Boolean {
        val step = if (last < 0) 0L else (now - last).coerceIn(0L, MAX_STEP_MS)
        last = if (inGame) now else -1L
        if (!inGame || done) return false
        played += step
        done = played >= SUSTAINED_PLAY_MS
        return done
    }

    private companion object {
        /** A longer gap between ticks means the app was suspended. */
        const val MAX_STEP_MS = 1000L
    }
}

/** A short name for an ApplicationExitInfo reason, for reports. */
internal fun exitReasonName(reason: Int) = when (reason) {
    ApplicationExitInfo.REASON_EXIT_SELF -> "exited by itself"
    ApplicationExitInfo.REASON_SIGNALED -> "ended by a signal"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_CRASH -> "app crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_ANR -> "not responding"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user profile stopped"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency ended"
    ApplicationExitInfo.REASON_OTHER -> "ended by Android"
    ApplicationExitInfo.REASON_FREEZER -> "ended while frozen"
    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "app state changed"
    ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "app updated"
    else -> "unknown"
}

/** What the app was to Android when it ended and the memory it last used, e.g. ", foreground, PSS 812 MB, RSS 1024 MB". */
internal fun exitDetails(exit: ProcessExit): String = listOfNotNull(
    importanceName(exit.importance),
    exit.pssKb.takeIf { it > 0 }?.let { "PSS ${it / 1024} MB" },
    exit.rssKb.takeIf { it > 0 }?.let { "RSS ${it / 1024} MB" },
).joinToString("") { ", $it" }

private fun importanceName(importance: Int) = when {
    importance <= 0 -> null
    importance <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground"
    importance <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service"
    importance <= RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "visible"
    importance < RunningAppProcessInfo.IMPORTANCE_CACHED -> "service"
    else -> "cached"
}

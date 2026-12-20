package app.gamenative.wow

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gamenative.GameSessionService
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.ui.screen.wow.BattleNetSignIn
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.screen.xserver.exitWithoutScreen
import app.gamenative.ui.util.SnackbarManager
import app.gamenative.wow.debug.DebugReport
import app.gamenative.wow.touch.TouchSession
import com.winlator.xenvironment.components.BionicProgramLauncherComponent
import com.winlator.xenvironment.components.XServerComponent
import com.winlator.xserver.XKeycode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

enum class CloseStep { WAIT, TASKKILL, FINISHED, KILL }

/**
 * How long to wait for a game that was asked to close, no Android. Times measured on an S26 Ultra with client 1.60.1 (2026-12-16):
 * first save file after 1 s, last after 5 to 6 s, the process gone after 15 to 17 s.
 */
class CloseRules(private val startedAt: Long) {
    private var savedAt: Long? = null
    private var taskkillAt: Long? = null

    /**
     * [saved]: a save file changed since the last call. TASKKILL comes once, and only when nothing has been saved by then. KILL never
     * comes while the save files change, only once they have been still for [STALL_MS], or at [LONG_LIMIT_MS] whatever happens.
     */
    fun step(now: Long, running: Boolean, saved: Boolean): CloseStep {
        if (saved) savedAt = now

        return when {
            !running -> CloseStep.FINISHED
            now - startedAt >= LIMIT_MS && now - (savedAt ?: startedAt) >= STALL_MS -> CloseStep.KILL
            now - startedAt >= LONG_LIMIT_MS -> CloseStep.KILL
            savedAt == null && taskkillAt == null && now - startedAt >= TASKKILL_MS -> CloseStep.TASKKILL.also { taskkillAt = now }
            else -> CloseStep.WAIT
        }
    }

    /** "Close now" loses nothing more: the save files have been quiet for a while, or neither request made the game save. */
    fun canSkip(now: Long) = (savedAt ?: taskkillAt)?.let { now - it >= QUIET_MS } == true

    companion object {
        const val TASKKILL_MS = 3_000L
        const val QUIET_MS = 2_000L
        const val LIMIT_MS = 30_000L
        const val STALL_MS = 10_000L
        const val LONG_LIMIT_MS = 300_000L
    }
}

/**
 * Every player exit. WoW writes SavedVariables only on a reload, logout or normal quit, so the game is asked to close (Alt+F4,
 * then taskkill) and is killed only when it doesn't. Works through PluviaApp.xEnvironment, so it goes on without the activity.
 * Main thread only.
 */
object GameCloser {
    private const val POLL_MS = 250L
    private const val KEY_HOLD_MS = 150L
    private const val TASKKILL_TIMEOUT_SECONDS = 10

    // A plain taskkill doesn't find the game: it has to run on the game's own desktop.
    private const val TASKKILL = "wine explorer.exe /desktop=shell taskkill.exe /im Wow-arm64.exe"

    var closing by mutableStateOf(false)
        private set
    var canSkip by mutableStateOf(false)
        private set

    private var job: Job? = null
    private var stop: () -> Unit = {}
    private var screenGone = false

    /**
     * Closes the game and runs [stop] if it has to be killed. A game that closes by itself is cleaned up by its screen, unless the
     * activity went away ([screenGone], a swipe from recents): then [stop] runs either way. A second exit while closing is dropped.
     */
    fun close(screenGone: Boolean = false, stop: () -> Unit) {
        if (closing && !screenGone) return
        // The player is leaving: whatever happens during the shutdown isn't a failed launch.
        GraphicsRecovery.ended()
        this.stop = stop
        this.screenGone = screenGone
        val nothingToSave = !closing && (!PluviaApp.keepAlive || PluviaApp.isBootingSplashShowing)
        if (nothingToSave) return stopNow()
        // Without the service Android can end a swiped-away app before the game has saved, but the game still gets its chance.
        if (screenGone && !GameSessionService.running) warn(R.string.fw_closing_unprotected)
        if (closing) return

        closing = true
        GameSessionService.showClosing()
        TouchSession.releaseAll()
        // A suspended game can't save. Without the audio: resuming that right before a stop has caused an ANR.
        PluviaApp.xEnvironment?.resumeGameProcesses()
        job = CoroutineScope(Dispatchers.IO).launch { closeGame() }
    }

    /** The activity went away for good, a swipe from recents: its game still gets to save, and the cleanup is done without a screen. */
    fun onScreenGone() {
        if (closing || PluviaApp.keepAlive || PluviaApp.isBootingSplashShowing) return close(screenGone = true, stop = ::exitWithoutScreen)
        // Swiped away while Play was still preparing: there is no game yet, but its login file can be there.
        BattleNetSignIn.removeLoginFile(File(GamePath.load(PluviaApp.instance)))
    }

    /** "Close now", and the end of every close the game didn't finish itself. */
    fun stopNow() {
        val end = stop
        reset()
        end()
    }

    private fun reset() {
        job?.cancel()
        job = null
        stop = {}
        screenGone = false
        closing = false
        canSkip = false
    }

    private suspend fun closeGame() {
        val startedAt = SystemClock.uptimeMillis()
        val rules = CloseRules(startedAt)
        var state = saveState(DebugReport.gameFolder)
        pressAltF4()
        while (true) {
            delay(POLL_MS)
            val now = SystemClock.uptimeMillis()
            val latest = saveState(DebugReport.gameFolder)
            val step = rules.step(now, PluviaApp.keepAlive, latest != state)
            state = latest
            canSkip = rules.canSkip(now)
            if (step == CloseStep.WAIT) continue

            Timber.i("Closing the game: $step after ${now - startedAt} ms")
            if (step == CloseStep.KILL) return withContext(Dispatchers.Main) { warn(R.string.fw_closing_forced); stopNow() }
            if (step != CloseStep.TASKKILL) return withContext(Dispatchers.Main) { if (screenGone) stopNow() else reset() }
            CoroutineScope(Dispatchers.IO).launch { taskkill() }
        }
    }

    /**
     * Account/<account>[/<realm>/<character>]/SavedVariables, read again on every poll so a folder the save creates counts. The client
     * writes a .tmp file and renames it, which moves the folder's time; a long write only changes the .tmp file's size and time.
     */
    private fun saveState(game: File?): Map<String, Pair<Long, Long>> {
        game ?: return emptyMap()
        val folders = File(game, "WTF/Account").walkTopDown().maxDepth(4).filter { it.name == "SavedVariables" }.toList()
        val temps = folders.flatMap { it.listFiles { file -> file.name.endsWith(".tmp") }.orEmpty().asList() }
        return (folders + temps).associate { it.path to (it.lastModified() to it.length()) }
    }

    private fun warn(message: Int) = SnackbarManager.show(PluviaApp.instance.getString(message))

    private fun pressAltF4() {
        PluviaApp.xEnvironment?.getComponent(XServerComponent::class.java)?.xServer?.injectKeyChord(KEY_HOLD_MS, XKeycode.KEY_ALT_L, XKeycode.KEY_F4)
    }

    private fun taskkill() {
        val launcher = PluviaApp.xEnvironment?.getComponent(BionicProgramLauncherComponent::class.java) ?: return
        runCatching { launcher.execShellCommand(TASKKILL, true, null, null, TASKKILL_TIMEOUT_SECONDS) }.onFailure { Timber.w(it, "taskkill failed") }
    }
}

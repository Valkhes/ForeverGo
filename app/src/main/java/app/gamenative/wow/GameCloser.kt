package app.gamenative.wow

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.gamenative.GameSessionService
import app.gamenative.PluviaApp
import app.gamenative.ui.screen.wow.BattleNetSignIn
import app.gamenative.ui.screen.wow.GamePath
import app.gamenative.ui.screen.xserver.exitWithoutScreen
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

    /** [saved]: a save file changed since the last call. TASKKILL comes once, and only when nothing has been saved by then. */
    fun step(now: Long, running: Boolean, saved: Boolean): CloseStep {
        if (saved) savedAt = now

        return when {
            !running -> CloseStep.FINISHED
            now - startedAt >= LIMIT_MS -> CloseStep.KILL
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
        // Without the service Android ends a swiped-away app before the game could save.
        if (nothingToSave || (screenGone && !GameSessionService.running)) return stopNow()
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
        val folders = saveFolders()
        var times = folders.map(File::lastModified)
        pressAltF4()
        while (true) {
            delay(POLL_MS)
            val now = SystemClock.uptimeMillis()
            val latest = folders.map(File::lastModified)
            val step = rules.step(now, PluviaApp.keepAlive, latest != times)
            times = latest
            canSkip = rules.canSkip(now)
            if (step == CloseStep.WAIT) continue

            Timber.i("Closing the game: $step after ${now - startedAt} ms")
            if (step != CloseStep.TASKKILL) return withContext(Dispatchers.Main) { if (step == CloseStep.KILL || screenGone) stopNow() else reset() }
            CoroutineScope(Dispatchers.IO).launch { taskkill() }
        }
    }

    // Account/<account>[/<realm>/<character>]/SavedVariables. The client writes a .tmp file and renames it, so every save moves
    // its folder's time.
    private fun saveFolders(): List<File> {
        val game = DebugReport.gameFolder ?: return emptyList()
        return File(game, "WTF/Account").walkTopDown().maxDepth(4).filter { it.name == "SavedVariables" }.toList()
    }

    private fun pressAltF4() {
        PluviaApp.xEnvironment?.getComponent(XServerComponent::class.java)?.xServer?.injectKeyChord(KEY_HOLD_MS, XKeycode.KEY_ALT_L, XKeycode.KEY_F4)
    }

    private fun taskkill() {
        val launcher = PluviaApp.xEnvironment?.getComponent(BionicProgramLauncherComponent::class.java) ?: return
        runCatching { launcher.execShellCommand(TASKKILL, true, null, null, TASKKILL_TIMEOUT_SECONDS) }.onFailure { Timber.w(it, "taskkill failed") }
    }
}

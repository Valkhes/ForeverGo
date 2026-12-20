package app.gamenative.wow

import android.util.Log
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.debug.DebugLevel
import app.gamenative.wow.debug.DebugParts

/**
 * Everything frame generation has to say: the renderer's lines (engine on, off or failed and why, and its measurements every
 * few seconds) and the app's own, such as an engine the phone's driver refused. Each line is a word and `key=value` pairs. It
 * goes to logcat under [TAG] and, while Debug Log is on, into its timeline.
 */
object FrameGenReport {
    private const val TAG = "FrameGen"

    fun note(line: String) {
        Log.i(TAG, line)
        DebugParts.framegen.log(levelOf(line)) { line }
    }

    /** Fetches the running game's lines since the last call. The renderer has sent them to logcat already. */
    fun collect() = LsfgVkManager.takeRendererReport().lines().filter { it.isNotEmpty() }.forEach { line -> DebugParts.framegen.log(levelOf(line)) { line } }

    private fun levelOf(line: String) = when (line.substringBefore(' ')) {
        "failed" -> DebugLevel.ERROR
        "refused" -> DebugLevel.WARN
        else -> DebugLevel.INFO
    }
}

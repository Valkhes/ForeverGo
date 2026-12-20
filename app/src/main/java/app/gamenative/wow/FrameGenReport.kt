package app.gamenative.wow

import android.util.Log
import app.gamenative.utils.LsfgVkManager

/**
 * Everything frame generation has to say, for a log to collect: the renderer's lines (engine on, off or failed and why,
 * and its measurements every few seconds) and the app's own, such as an engine the phone's driver refused. Each line is a
 * word and `key=value` pairs, and also goes to logcat under [TAG].
 */
object FrameGenReport {
    private const val TAG = "FrameGen"
    private const val KEEP = 64
    private val own = ArrayDeque<String>()

    @Synchronized
    fun note(line: String) {
        Log.i(TAG, line)
        own.addLast(line)
        if (own.size > KEEP) own.removeFirst()
    }

    /** The lines since the last call: the app's, then the running game's. */
    @Synchronized
    fun take(): List<String> {
        val lines = own + LsfgVkManager.takeRendererReport().lines().filter { it.isNotEmpty() }
        own.clear()
        return lines
    }
}

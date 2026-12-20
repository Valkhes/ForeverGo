package app.gamenative.wow.debug

import android.content.Context
import android.util.Log
import app.gamenative.PluviaApp
import app.gamenative.wow.touch.TouchSession
import java.io.File
import timber.log.Timber

/**
 * Settings, Debug Log: the one switch for everything in [DebugTimeline]. While it's off none of it runs; what the app always
 * records (the Wine flight recorder, session telemetry, launch history) doesn't depend on it.
 */
object DebugLog {
    private const val PREFS = "wow_settings"
    private const val KEY_ENABLED = "debug_logging"

    private var tree: Timber.Tree? = null

    fun dir(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, "debug")

    fun isEnabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
        apply(context)
        TouchSession.debug(enabled)
    }

    /** Starts or stops the recording to match the setting. Called at start-up and on every change. */
    @Synchronized
    fun apply(context: Context) {
        val app = context.applicationContext
        val enabled = isEnabled(app)
        if (enabled && tree == null) {
            val playing = PluviaApp.xEnvironment != null
            DebugSessions.begin(app, if (playing) "switched on during a game" else "app start")
            tree = TimelineTree().also { Timber.plant(it) }
            LogcatCapture.start(app)
            PhoneLog.start(app)
            if (playing) {
                DebugSessions.gameStarts(app)
                PlaySampler.start(app)
            }
        } else if (!enabled) {
            if (PluviaApp.xEnvironment != null) GameLog.ended(SWITCHED_OFF)
            tree?.let { Timber.uproot(it) }
            tree = null
            PhoneLog.stop(app)
            LogcatCapture.stop()
            DebugTimeline.stop()
        }
    }

    /** The end of a recorded game that goes on without the recording. */
    internal const val SWITCHED_OFF = "Debug Log was switched off"

    private class TimelineTree : Timber.Tree() {
        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            val level = when {
                priority >= Log.ERROR -> DebugLevel.ERROR
                priority == Log.WARN -> DebugLevel.WARN
                priority == Log.INFO -> DebugLevel.INFO
                else -> DebugLevel.DEBUG
            }
            // Timber already put the stack trace at the end of the message.
            DebugParts.app.log(level) { tag?.let { "$it: $message" } ?: message }
        }
    }
}

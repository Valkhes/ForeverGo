package app.gamenative.wow.debug

import android.content.Context
import android.os.SystemClock
import app.gamenative.utils.LsfgVkManager
import com.winlator.container.Container
import com.winlator.core.envvars.EnvVars
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/** The game's start and end, while Debug Log is on: what it was started with, its graphics settings and how fast its storage is. */
object GameLog {
    private const val READ_BYTES = 16 * 1024 * 1024
    private const val BIG_FILE = 64L * 1024 * 1024

    private var config = emptyList<String>()

    /** The exact command and environment, with credential-like values masked. */
    @JvmStatic
    fun launch(command: String, env: EnvVars) = DebugParts.game.log { "command: $command\nenvironment:\n${DevLog.masked(env)}" }

    internal fun starting(context: Context, game: File, details: Map<String, String>) {
        if (!DebugTimeline.on) return
        details.forEach { (name, value) -> DebugParts.graphics.log { "$name: $value" } }
        runCatching {
            config = graphicsConfig(game)
            DebugParts.game.log { "Config.wtf graphics before the start: ${config.joinToString()}" }
            DebugParts.game.log { "storage: ${GameConfigSnapshot.storageSummary(context, game)}, reads ${speed(File(game.parentFile, "Data/data"))}" }
        }.onFailure { DebugParts.game.warn { "the game's folder could not be read: $it" } }
    }

    internal fun ended(reason: String) {
        if (!DebugTimeline.on) return
        val game = DebugReport.gameFolder
        val now = game?.let { runCatching { graphicsConfig(it) }.getOrNull() }.orEmpty()
        val changed = now - config.toSet()
        DebugParts.game.log { "Config.wtf graphics changed by this game: ${changed.joinToString().ifEmpty { "nothing" }}" }
        DebugParts.session.error { "game ended: $reason" }
    }

    private fun graphicsConfig(game: File) = File(game, "WTF/Config.wtf").takeIf { it.isFile }?.let { GameConfigSnapshot.parseConfigWtf(it.readLines()) }.orEmpty()

    /** A part of a big game file that is unlikely to be in memory already. */
    private fun speed(data: File): String {
        val file = data.listFiles().orEmpty().filter { it.length() > BIG_FILE }.randomOrNull() ?: return "not measured"
        val buffer = ByteArray(1024 * 1024)
        var read = 0
        val from = SystemClock.elapsedRealtimeNanos()
        RandomAccessFile(file, "r").use { input ->
            input.seek((file.length() - READ_BYTES) / 2)
            while (read < READ_BYTES) read += input.read(buffer).also { if (it <= 0) return "not measured" }
        }
        val seconds = (SystemClock.elapsedRealtimeNanos() - from) / 1e9
        return String.format(Locale.US, "%.0f MB/s", read / 1048576.0 / seconds)
    }

    /** What frame generation runs with, at the start and on each change. */
    @JvmStatic
    fun frameGeneration(container: Container, enabled: Boolean, refreshRate: Float) = DebugParts.framegen.log {
        with(LsfgVkManager) {
            "${engine(container).fullName}, backend ${backend(container)}, ${if (enabled) "on" else "off in the app's renderer"}, armed ${isArmed(container)}, ${multiplier(container)}x, flow scale ${flowScale(container)}, " +
                "performance mode ${performanceMode(container)}, present mode ${presentMode(container)}, FPS limit ${fpsLimit(container)}, screen $refreshRate Hz"
        }
    }
}

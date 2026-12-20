package app.gamenative.wow.debug

import android.annotation.SuppressLint
import android.content.Context
import app.gamenative.BuildConfig
import app.gamenative.PluviaApp
import app.gamenative.wow.GraphicsRecovery
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The last [KEEP] launches, for the reports. A launch is written down before the game's processes start and completed by
 * the game screen's exit. One that was never completed stays in the list: the app died with the game open.
 */
@SuppressLint("ApplySharedPref") // A crash can follow within milliseconds, so these small writes can't wait for apply().
internal object LaunchHistory {
    /**
     * [observed] is only stored once a newer launch exists; until then [DriverEvidence] has it. [engine] is the frame
     * generator with its version, the last one picked when it was changed in the game.
     */
    @Serializable
    internal data class Launch(
        val at: Long,
        val app: String,
        val wrapper: String,
        val chosen: String,
        val planned: String,
        val dxvk: String,
        val resolution: String,
        val options: String,
        val frameGeneration: Boolean,
        val engine: String? = null,
        val observed: String? = null,
        val avgFps: Int? = null,
        val seconds: Int? = null,
        val ended: String? = null,
        /** [GamePlace] as text, and missing in launches from before Beta 4.3. */
        val place: String? = null,
    )

    const val KEEP = 5

    /** How [line] reads, for the heading above the launches. */
    const val LEGEND = "newest first; driver is chosen > planned > observed; FPS is the average of the whole session, menus included"

    private const val PREFS = "launch_history"
    private const val KEY_LAUNCHES = "launches"
    private const val GUEST_TERMINATED = "guest_terminated"
    private val json = Json { ignoreUnknownKeys = true }

    /** The application context while this process has a launch open. Tests clear it to stand in for a new process. */
    @SuppressLint("StaticFieldLeak")
    internal var live: Context? = null

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun save(context: Context, launches: List<Launch>) {
        prefs(context).edit().putString(KEY_LAUNCHES, json.encodeToString(launches)).commit()
    }

    /** Oldest first. Anything unreadable counts as not there. */
    fun list(context: Context): List<Launch> {
        val stored = prefs(context).getString(KEY_LAUNCHES, null) ?: return emptyList()
        val launches = runCatching { json.decodeFromString<List<Launch>>(stored) }.getOrDefault(emptyList())
        val newest = launches.lastOrNull() ?: return emptyList()
        return launches.dropLast(1) + newest.copy(observed = DriverEvidence.observed(context))
    }

    /** Call before [DriverEvidence.start], which clears what the previous launch's driver was. */
    @Synchronized
    fun start(context: Context, launch: Launch) {
        save(context, (list(context) + launch).takeLast(KEEP))
        live = context.applicationContext
    }

    /** The player changed the frame generator in the running game, so a crash from here on is this one's. */
    @Synchronized
    fun engineChanged(engine: String) {
        val context = live ?: return
        val launches = list(context)
        val launch = launches.lastOrNull() ?: return
        save(context, launches.dropLast(1) + launch.copy(engine = engine))
    }

    /** The game screen closed for [reason]. Only the first call after a [start] counts. [avgFps] is 0 without a reading. */
    @Synchronized
    fun complete(reason: String, avgFps: Float?, seconds: Float?) {
        val context = live ?: return
        live = null
        val launches = list(context)
        val launch = launches.lastOrNull() ?: return
        // Any other exit comes before the game is stopped, so a status then is an older launch's.
        val status = if (reason == GUEST_TERMINATED) GraphicsRecovery.guestStatus(context) else null
        val ended = status?.let { "Wine status $it" } ?: "closed (${reason.replace('_', ' ')})"
        save(
            context,
            launches.dropLast(1) + launch.copy(
                avgFps = avgFps?.roundToInt()?.takeIf { it > 0 },
                seconds = seconds?.roundToInt()?.takeIf { it > 0 },
                ended = ended,
            ),
        )
    }

    /** One line per launch, newest first, not redacted: an added driver can have any name. */
    fun lines(context: Context, running: Boolean = live != null && PluviaApp.xEnvironment != null): List<String> =
        list(context).asReversed().mapIndexed { index, launch -> line(launch, running && index == 0) }

    fun report(context: Context): String =
        "Launches ($LEGEND)\n" + lines(context).ifEmpty { listOf("none recorded") }.joinToString("\n") + "\n"

    private fun line(launch: Launch, running: Boolean) = listOfNotNull(
        SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(launch.at)),
        launch.app,
        "${launch.wrapper}, ${launch.chosen} > ${launch.planned} > ${launch.observed ?: "unverified"}",
        "DXVK ${launch.dxvk}",
        launch.resolution,
        launch.place,
        "options ${launch.options}",
        "frame generation " + if (launch.frameGeneration) listOfNotNull("on", launch.engine?.let { "($it)" }).joinToString(" ") else "off",
        launch.avgFps?.let { "$it FPS average" },
        launch.seconds?.let { if (it < 60) "$it s" else "${it / 60} min" },
        launch.ended ?: if (running) "still running" else "no exit recorded",
    ).joinToString(", ")

    val appVersion get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
}

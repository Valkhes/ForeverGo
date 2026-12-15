package app.gamenative.wow.debug

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.GraphicsDrivers
import app.gamenative.wow.WrapperSettings
import app.gamenative.wow.allowsFrameGeneration
import app.gamenative.wow.product.BuildInfo
import app.gamenative.wow.product.RenderSizes
import app.gamenative.wow.product.detectProduct
import app.gamenative.wow.resolveGraphics
import app.gamenative.wow.touch.TouchOption
import app.gamenative.wow.touch.TouchSettings
import com.winlator.core.GPUInformation
import com.winlator.inputcontrols.ExternalController
import java.util.Locale

/**
 * The short report a player copies in Settings, Troubleshooting, or that Report issue puts in GitHub's form: what the app
 * knows about the device, the settings and the last [launches], around the player's own answers. In the order of the
 * template on site/testing.html, and English like it, because the maintainers read it.
 */
internal class DeviceTestReport(
    private val device: String,
    private val versions: String,
    private val controls: String,
    private val graphics: String,
    private val display: String,
    val launches: List<String>,
    private val redactor: Redactor,
) {
    /** The report with the newest [launches]. An answer that wasn't given has no line. */
    fun text(result: String? = null, heat: String? = null, notes: String = "", launches: Int = this.launches.size): String = redactor.clean(
        listOfNotNull(
            result?.let { "Result — $it" },
            "Phone, chip or GPU, Android — $device",
            "ForeverGo version, game build — $versions",
            "Touch or controller — $controls",
            "Wrapper and driver — $graphics",
            "Resolution and frame generation — $display",
            notes.trim().takeIf { it.isNotEmpty() }?.let { "What went well or wrong — $it" },
            "Launches (${LaunchHistory.LEGEND}) —" + if (this.launches.isEmpty()) " none recorded" else "",
            *this.launches.take(launches).map { "- $it" }.toTypedArray(),
            "- older launches left out".takeIf { launches < this.launches.size },
            heat?.let { "Heat — $it" },
        ).joinToString("\n"),
    )

    /** Short enough for one Discord message: the oldest launches are left out first. */
    fun forDiscord(result: String?, heat: String?, notes: String): String {
        val texts = (launches.size downTo 0).map { text(result, heat, notes, it) }
        return texts.firstOrNull { it.length <= DISCORD_LIMIT } ?: texts.last().take(DISCORD_LIMIT)
    }

    companion object {
        const val DISCORD_LIMIT = 1999
        const val NOTES_LIMIT = 600

        /** The message from .github/discord-device-testing.md. */
        const val ASSISTANT_PROMPT =
            "Read https://raw.githubusercontent.com/racha/ForeverGo/main/DEVICE-AGENT.md and guide me through testing ForeverGo " +
                "on my device. Get it working first, then compare compatible drivers and optimize sustained FPS. Ask before using ADB " +
                "or making changes. I'll handle sign-in and gameplay. Give me a redacted report to review and share."

        /** Reads files, so not for the main thread. */
        fun of(context: Context): DeviceTestReport {
            val gpu = GpuProfile.detect(context)
            val driver = GraphicsDrivers.chosen(context)
            val wrapper = WrapperSettings.chosen(context)
            val plan = resolveGraphics(context, gpu, driver, wrapper)
            val options = plan.overrides.entries.joinToString("+") { "${it.key.key}:${it.value}" }.ifEmpty { "none" }
            val renderer = runCatching { GPUInformation.getRenderer(context) }.getOrNull().orEmpty().ifBlank { gpu.label }
            val memory = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val root = DebugReport.gameFolder(context)?.parentFile
            val product = root?.let(::detectProduct)
            val build = root?.let(BuildInfo::read)?.active(product)?.get("Version").orEmpty()
            val game = product?.let { "${it.displayName} $build".trim() } ?: "no game found"
            val addon = onOff(TouchSettings.bool(context, TouchOption.ADDON_UI))
            val frameGeneration = onOff(allowsFrameGeneration(gpu) && FrameGeneration.isArmed(context))
            val controller = InputRouting.devices().any(ExternalController::isGameController)
            return DeviceTestReport(
                device = listOf(
                    "${Build.MANUFACTURER} ${Build.MODEL}",
                    DebugReport.soc,
                    renderer,
                    "%.1f GB RAM".format(Locale.US, memory.totalMem / 1e9),
                    "Android ${Build.VERSION.RELEASE}",
                ).filter { it.isNotBlank() }.joinToString(", "),
                versions = "${LaunchHistory.appVersion}, $game",
                controls = "controls ${TouchSettings.uiMode(context).key}, touch add-on $addon, " +
                    "controller ${if (controller) "connected" else "not connected"}",
                graphics = "$wrapper (${plan.wrapper}), ${driver ?: "Automatic"} (${plan.driver}), options $options",
                display = "${RenderSizes.selected.label}, frame generation $frameGeneration",
                launches = LaunchHistory.lines(context),
                redactor = DebugReport.redactor(context),
            )
        }

        private fun onOff(on: Boolean) = if (on) "on" else "off"
    }
}

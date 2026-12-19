package app.gamenative.wow.debug

import android.content.Context
import com.winlator.xenvironment.components.GuestProgramLauncherComponent
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONObject

/**
 * What both Vulkan drivers say about themselves, once per game while Debug Log is on: the phone's own, which shows the picture,
 * and the one the game gets. Each is asked by a program of its own (vkdump/vkdump.c), because some drivers crash on it.
 */
internal object VulkanDump {
    private const val PROGRAM = "libvkdump.so"
    private const val WAIT_S = 20
    const val PHONE = "vulkan_phone.json"
    const val GAME = "vulkan_game.json"

    fun start(context: Context, launcher: GuestProgramLauncherComponent) {
        val dir = DebugTimeline.session ?: return
        val program = File(context.applicationInfo.nativeLibraryDir, PROGRAM).takeIf { it.isFile } ?: return
        thread(isDaemon = true, name = "debug-vulkan", priority = Thread.MIN_PRIORITY) {
            keep(dir, PHONE, "the phone's driver") { phone(program) }
            keep(dir, GAME, "the game's driver") { launcher.runInGameEnvironment("${program.path} libvulkan.so.1 libvulkan.so", WAIT_S) }
        }
    }

    private fun phone(program: File): String {
        val process = ProcessBuilder("/system/bin/linker64", program.path, "libvulkan.so").start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(WAIT_S.toLong(), TimeUnit.SECONDS)) process.destroyForcibly()
        return text.ifEmpty { "ended with ${process.exitValue()} and said nothing" }
    }

    private fun keep(dir: File, name: String, what: String, ask: () -> String) {
        // A driver can print lines of its own first.
        val answer = runCatching(ask).getOrElse { "$it" }
        val json = runCatching { JSONObject(answer.substring(answer.indexOf("{\"loader\""))) }.getOrNull()
        if (json == null) return DebugParts.graphics.warn { "$what could not be read: ${answer.takeLast(600)}" }

        runCatching { File(dir, name).writeText(json.toString()) }
        DebugParts.graphics.log { "$what: ${summary(json)}" }
    }

    internal fun summary(json: JSONObject): String {
        val devices = json.getJSONArray("devices")
        return (0 until devices.length()).map(devices::getJSONObject).joinToString("; ") { device ->
            val driver = listOf("driver", "driverInfo").map { device.optString(it) }.filter { it.isNotEmpty() }.joinToString(" ")
            "${device.getString("name")}, Vulkan ${device.getString("api")}, $driver ${device.getString("driverVersion")}, " +
                "${device.optJSONObject("extensions")?.length() ?: 0} extensions, ${device.optJSONObject("formats")?.length() ?: 0} formats"
        }.ifEmpty { "no device" }
    }
}

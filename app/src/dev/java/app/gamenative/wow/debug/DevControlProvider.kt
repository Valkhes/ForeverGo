package app.gamenative.wow.debug

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import app.gamenative.PluviaApp
import app.gamenative.ui.screen.wow.CONTAINER_ID
import app.gamenative.utils.LsfgQuickMenuHelper
import app.gamenative.utils.LsfgVkManager
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import com.winlator.container.ContainerManager
import com.winlator.renderer.VulkanRenderer
import com.winlator.renderer.lsfg.LosslessScaling
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import timber.log.Timber

/**
 * Dev builds only: `adb shell content call --uri content://<package>.control --method get|set [--arg name=value,...]` with
 * fg_engine=lsfg|zerofg|wfg, fg_multiplier=off|2|3|4, fg_spacing=even|off and frame_generation=on|off. The answer is one JSON object under the
 * key `json`, always with `ok` and, when that is false, `error`. The values are applied by the functions the screens use.
 *
 * `--method status --arg 'red|Comparing ZeroFG|3/8'` shows the owner what is going on ([DevStatusBox]): red, yellow or green,
 * a text without `|`, and how far it is if that is known. `--arg off` hides it.
 */
class DevControlProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        DevStatusBox.install(context!!.applicationContext as Application)
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        requireAdb()
        val error = try {
            when (method) {
                "get" -> {}
                "set" -> set(parse(arg))
                "status" -> showStatus(arg.orEmpty())
                else -> refuse("unknown method '$method', use get, set or status")
            }
            null
        } catch (e: Refused) {
            e.message
        } catch (e: Exception) {
            Timber.e(e, "ADB control failed")
            "failed, the settings may have changed: $e"
        }
        DevLog.session("adb control $method ${arg.orEmpty()}: ${error ?: "ok"}")
        return Bundle().apply { putString("json", state().put("ok", error == null).putOpt("error", error).toString()) }
    }

    // The manifest permission can also be granted to an app with `pm grant`, so the UID has to be ADB's as well.
    private fun requireAdb() {
        if (Binder.getCallingUid() != Process.SHELL_UID && Binder.getCallingUid() != Process.ROOT_UID) throw SecurityException("ADB only")
        context!!.enforceCallingOrSelfPermission(Manifest.permission.DUMP, "ADB only")
    }

    private val container get() = DevScreens.quickMenu?.container ?: ContainerManager(context).getContainerById(CONTAINER_ID)

    private fun state(): JSONObject {
        val context = context!!
        val container = container
        return JSONObject()
            .put("game", if (PluviaApp.xEnvironment != null) "running" else "stopped")
            .put(FRAME_GENERATION, if (FrameGeneration.isEnabled(context)) "on" else "off")
            .put(FG_ENGINE, FrameGeneration.engine(context).key)
            .put("fg_engine_running", container?.takeIf { DevScreens.quickMenu?.lsfg?.isAvailable == true }?.let { LsfgVkManager.engine(it).key } ?: "none")
            .put(FG_SPACING, if (VulkanRenderer.isEvenFrameSpacing()) "even" else "off")
            .put("status", DevStatus.load(context)?.json(System.currentTimeMillis()) ?: "off")
            .put(FG_MULTIPLIER, container?.let(LsfgVkManager::multiplier)?.let { if (it < 2) "off" else "$it" } ?: "none")
    }

    private fun showStatus(arg: String) {
        val context = context!!
        val status = try {
            DevStatus.parse(arg, System.currentTimeMillis(), DevStatus.load(context))
        } catch (e: IllegalArgumentException) {
            refuse(e.message.orEmpty())
        }
        DevStatus.save(context, status)
        onMain(DevStatusBox::refreshAll)
    }

    private fun parse(arg: String?): Map<String, String> {
        val wanted = arg.orEmpty().split(',').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        wanted.forEach { (name, value) ->
            val allowed = ALLOWED[name] ?: refuse("unknown setting '$name', use ${ALLOWED.keys.joinToString()}")
            if (value !in allowed) refuse("$name=$value is not offered, allowed: ${allowed.joinToString()}")
        }
        return wanted
    }

    /** Checks everything first, then applies. */
    private fun set(wanted: Map<String, String>) {
        val context = context!!
        val running = PluviaApp.xEnvironment != null
        val menu = DevScreens.quickMenu
        val engine = wanted[FG_ENGINE]?.let(FrameGenEngine::of)
        val multiplier = wanted[FG_MULTIPLIER]?.let { it.toIntOrNull() ?: 0 }
        val container = container
        if (running && FRAME_GENERATION in wanted) refuse("$FRAME_GENERATION is only read when the game starts, use $FG_MULTIPLIER=off")
        if (running && menu?.lsfg?.isAvailable != true && wanted.keys != setOf(FG_SPACING)) refuse("the game runs without frame generation")
        if (multiplier != null && container == null) refuse("$FG_MULTIPLIER needs the game's container, start the game once")
        if (engine == FrameGenEngine.LSFG && !FrameGeneration.hasDll(context)) refuse("LSFG needs Lossless.dll, add it in Settings")
        if (engine != null && engine != FrameGenEngine.LSFG && !LosslessScaling.supportsFrameGeneration(context, engine.id)) refuse("this phone's driver doesn't support ${engine.label}")

        onMain {
            wanted[FG_SPACING]?.let { VulkanRenderer.setEvenFrameSpacing(it == "even") }
            wanted[FRAME_GENERATION]?.let { FrameGeneration.setEnabled(context, it == "on") }
            if (running && menu != null) {
                engine?.let {
                    val now = LsfgQuickMenuHelper.readSettings(menu.container)
                    LsfgQuickMenuHelper.applyEngine(context, menu.container, it, now.copy(multiplier = multiplier ?: now.multiplier))
                    menu.lsfg.onBackendApplied()
                }
                // After an engine this only brings the menu up to date.
                multiplier?.let(menu.lsfg.onMultiplierChanged)
            } else {
                engine?.let { FrameGeneration.setEngine(context, it) }
                multiplier?.let { LsfgQuickMenuHelper.applySettings(container!!, LsfgQuickMenuHelper.readSettings(container).copy(multiplier = it)) }
            }
        }
    }

    /** The screens' own functions expect the main thread. */
    private fun onMain(block: () -> Unit) {
        val task = FutureTask(block, Unit)
        Handler(Looper.getMainLooper()).post(task)
        task.get(10, TimeUnit.SECONDS)
    }

    private class Refused(reason: String) : Exception(reason)

    private fun refuse(reason: String): Nothing = throw Refused(reason)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) =
        throw UnsupportedOperationException()

    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = throw UnsupportedOperationException()

    override fun getType(uri: Uri): String? = null

    private companion object {
        const val FRAME_GENERATION = "frame_generation"
        const val FG_ENGINE = "fg_engine"
        const val FG_MULTIPLIER = "fg_multiplier"
        const val FG_SPACING = "fg_spacing"
        val ALLOWED = mapOf(
            FRAME_GENERATION to listOf("on", "off"),
            FG_ENGINE to FrameGenEngine.entries.map { it.key },
            FG_MULTIPLIER to listOf("off", "2", "3", "4"),
            FG_SPACING to listOf("even", "off"),
        )
    }
}

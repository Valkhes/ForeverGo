package app.gamenative.wow

import android.content.Context
import android.os.Build
import androidx.compose.runtime.mutableIntStateOf
import app.gamenative.ui.screen.wow.GpuProfile

/** The saved Advanced graphics overrides. No entry means Automatic, so a device without changes stores nothing. */
internal object GraphicsTuning {
    private const val KEY = "graphics_tuning"

    // Read by load(), so Settings redraws when a reset or a recovery changes the saved values.
    private val revision = mutableIntStateOf(0)

    private fun prefs(context: Context) = context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE)

    fun load(context: Context): Map<GraphicsOption, String> {
        revision.intValue
        return decode(prefs(context).getString(KEY, null))
    }

    /** Null goes back to Automatic. */
    fun choose(context: Context, option: GraphicsOption, value: String?) {
        val current = load(context)
        save(context, if (value == null) current - option else current + (option to value))
    }

    fun reset(context: Context) = save(context, emptyMap())

    /** Opaque and stable: equal settings give equal strings. Empty when everything is Automatic. */
    fun snapshot(context: Context): String = encode(load(context))

    fun restore(context: Context, value: String) = save(context, decode(value))

    private fun save(context: Context, options: Map<GraphicsOption, String>) {
        val value = encode(options)
        prefs(context).edit().apply { if (value.isEmpty()) remove(KEY) else putString(KEY, value) }.apply()
        revision.intValue++
    }

    internal fun encode(options: Map<GraphicsOption, String>): String =
        GraphicsOption.entries.mapNotNull { option ->
            options[option]?.takeIf { it in option.overrides }?.let { "${option.key}=$it" }
        }.joinToString(";")

    /** Ignores anything this version doesn't know, so a damaged or newer value can't reach the game. */
    internal fun decode(value: String?): Map<GraphicsOption, String> {
        val pairs = value.orEmpty().split(";").associate { it.substringBefore("=") to it.substringAfter("=", "") }
        return GraphicsOption.entries.mapNotNull { option ->
            pairs[option.key]?.takeIf { it in option.overrides }?.let { option to it }
        }.toMap()
    }
}

/** The graphics setup for the next launch from the detected [gpu], the picked [driver] (null is Automatic) and [wrapper]. */
internal fun resolveGraphics(context: Context, gpu: GpuProfile, driver: String?, wrapper: GraphicsWrapper): GraphicsPlan =
    planGraphics(GraphicsDrivers.driversDir(context), gpu, driver, wrapper, GraphicsTuning.load(context), Build.MANUFACTURER, GpuProfile.ramMemoryCapMb(context))

/**
 * The plan to launch after the PanVK probe reported [renderer]. A failed probe resolves everything again on the
 * device's own driver, so neither the manual pick nor a PanVK-only override survives it.
 */
internal fun GraphicsPlan.afterPanVkProbe(context: Context, gpu: GpuProfile, wrapper: GraphicsWrapper, renderer: String?): GraphicsPlan {
    if (driver != GraphicsDrivers.PANVK) return this
    val verified = PanVk.verifiedDriver(renderer)
    return if (verified == driver) this else resolveGraphics(context, gpu, verified, wrapper)
}

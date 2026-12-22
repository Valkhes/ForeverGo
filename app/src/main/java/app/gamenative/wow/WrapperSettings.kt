package app.gamenative.wow

import android.content.Context
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.utils.LsfgVkManager

internal object WrapperSettings {
    private const val WRAPPER = "graphics_wrapper"
    private const val CONFIRMED_DRIVER = "confirmed_experimental_driver"

    private fun prefs(context: Context) = context.getSharedPreferences("wow_settings", Context.MODE_PRIVATE)

    fun chosen(context: Context): GraphicsWrapper = decode(prefs(context).getString(WRAPPER, null))

    private fun decode(value: String?): GraphicsWrapper =
        GraphicsWrapper.entries.firstOrNull { it.name == value } ?: GraphicsWrapper.AUTO

    fun choose(context: Context, wrapper: GraphicsWrapper) {
        prefs(context).edit().apply {
            if (wrapper == GraphicsWrapper.AUTO) remove(WRAPPER) else putString(WRAPPER, wrapper.name)
        }.apply()
    }

    // A driver zip can supply PanVK under a different display name on Mali.
    fun needsWarning(gpu: GpuProfile, driver: String?): Boolean =
        driver == GraphicsDrivers.PANVK || (gpu.isMali && driver != null && driver != GraphicsDrivers.SYSTEM)

    /** A false result leaves the current choice intact until the user accepts the warning. */
    fun chooseDriver(context: Context, gpu: GpuProfile, driver: String?, confirmed: Boolean = false): Boolean {
        val experimental = needsWarning(gpu, driver)
        if (experimental && !confirmed) return false
        prefs(context).edit().putString(CONFIRMED_DRIVER, if (experimental) driver else null).apply()
        GraphicsDrivers.choose(context, driver)
        return true
    }

    fun reset(context: Context, gpu: GpuProfile) {
        chooseDriver(context, gpu, null)
        choose(context, GraphicsWrapper.AUTO)
        // The way back when the game doesn't start with LSFG's layer inside it.
        FrameGeneration.setBackend(context, LsfgVkManager.BACKEND_NATIVE)
    }

    /** Older versions saved PanVK without asking. Restore Automatic before any launch or settings read. */
    fun clearUnconfirmedDriver(context: Context, gpu: GpuProfile) {
        val driver = GraphicsDrivers.chosen(context) ?: return
        val unconfirmed = needsWarning(gpu, driver) && prefs(context).getString(CONFIRMED_DRIVER, null) != driver
        if (unconfirmed || GraphicsDrivers.list(context, gpu).none { it.name == driver }) {
            chooseDriver(context, gpu, null)
        }
    }
}

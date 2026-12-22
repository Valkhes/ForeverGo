package app.gamenative.utils

import android.content.Context
import app.gamenative.wow.FrameGenEngine
import app.gamenative.wow.FrameGeneration
import app.gamenative.wow.debug.LaunchHistory
import com.winlator.container.Container
import java.util.Locale

/** Helpers for Quick Menu LSFG state persistence and runtime hot-reload. */
object LsfgQuickMenuHelper {
    data class Settings(
        val multiplier: Int,
        val flowScale: Float,
        val performanceMode: Boolean,
    )

    fun isAvailable(container: Container): Boolean =
        LsfgVkManager.isSupported(container) && LsfgVkManager.isArmed(container)

    fun readSettings(container: Container): Settings = Settings(
        multiplier = LsfgVkManager.multiplier(container),
        flowScale = LsfgVkManager.flowScale(container),
        performanceMode = LsfgVkManager.performanceMode(container),
    )

    fun presentMode(container: Container): String = LsfgVkManager.presentMode(container)

    /**
     * Hot-apply a new backend or present mode, then save it. Main thread, like [applySettings]. If the config can't be
     * written nothing changes, so the caller shows what the container still holds.
     */
    fun applyMode(
        container: Container,
        backend: String = LsfgVkManager.backend(container),
        presentMode: String = LsfgVkManager.presentMode(container),
    ) {
        val (multiplier, flowScale, performanceMode) = readSettings(container)
        val native = backend == LsfgVkManager.BACKEND_NATIVE
        if (!LsfgVkManager.updateConfigAtRuntime(
                container, multiplier >= 2, multiplier, flowScale, performanceMode, native = native, presentMode = presentMode,
            )
        ) return

        container.putExtra(LsfgVkManager.EXTRA_BACKEND, backend)
        container.putExtra(LsfgVkManager.EXTRA_PRESENT_MODE, presentMode)
        container.saveData()
        LsfgVkManager.refreshNativeRuntime(container)
    }

    /**
     * Saves [backend] as the player's choice for LSFG and changes the running game to it. Legacy needs the layer, which only
     * loads as the game starts, so without it the game stays on what it runs. Main thread, like [applySettings].
     */
    fun applyBackend(context: Context, container: Container, backend: String) {
        FrameGeneration.setBackend(context, backend)
        if (backend == LsfgVkManager.BACKEND_LEGACY && !LsfgVkManager.layerLoaded) return

        applyMode(container, backend = backend)
        // LSFG on legacy was waiting for the next start; on native it can run now.
        if (FrameGeneration.engine(context) == FrameGenEngine.LSFG && LsfgVkManager.engine(container) != FrameGenEngine.LSFG) applyEngine(context, container, FrameGenEngine.LSFG)
    }

    /**
     * Saves [engine] as the player's choice and changes the running game to it, unless only the next start can
     * ([LsfgVkManager.runsLive]). [settings] go in with the same change. Main thread, like [applySettings].
     */
    fun applyEngine(context: Context, container: Container, engine: FrameGenEngine, settings: Settings = readSettings(container)) {
        FrameGeneration.setEngine(context, engine)
        if (!LsfgVkManager.runsLive(container, engine)) return

        container.putExtra(LsfgVkManager.EXTRA_ENGINE, engine.key)
        LaunchHistory.engineChanged(engine.fullName)
        applySettings(container, settings)
    }

    fun sanitizeMultiplier(multiplier: Int): Int =
        if (multiplier < 2) 0 else multiplier.coerceIn(2, 4)

    fun sanitizeFlowScale(flowScale: Float): Float =
        flowScale.coerceIn(0.25f, 1.0f)

    fun applySettings(container: Container, settings: Settings) {
        val multiplier = sanitizeMultiplier(settings.multiplier)
        val flowScale = sanitizeFlowScale(settings.flowScale)

        container.putExtra(LsfgVkManager.EXTRA_MULTIPLIER, multiplier.toString())
        container.putExtra(LsfgVkManager.EXTRA_FLOW_SCALE, String.format(Locale.US, "%.2f", flowScale))
        container.putExtra(LsfgVkManager.EXTRA_PERFORMANCE_MODE, settings.performanceMode.toString())
        container.saveData()

        val effectiveEnabled = multiplier >= 2
        val effectiveMultiplier = if (effectiveEnabled) multiplier else 2
        LsfgVkManager.updateConfigAtRuntime(
            container,
            effectiveEnabled,
            effectiveMultiplier,
            flowScale,
            settings.performanceMode,
        )
        LsfgVkManager.refreshNativeRuntime(container)
    }
}

package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile

/** The Vulkan wrapper the game's DXVK talks to. Automatic picks per GPU, see [resolveWrapper]. */
enum class GraphicsWrapper { AUTO, STANDARD, GAMENATIVE }

internal const val STANDARD_WRAPPER = "Wrapper"
internal const val GAMENATIVE_WRAPPER = "wrapper-gamenative"

// Labels of non-Adreno, non-Mali profiles are the GL renderer string, see GpuProfile.forRenderer.
private val GAMENATIVE_VENDORS = Regex("""\b(Xclipse|PowerVR)\b""", RegexOption.IGNORE_CASE)

/** Adreno keeps the standard wrapper; Mali, Immortalis, Xclipse and PowerVR get GameNative's; anything unknown stays standard. */
internal fun resolveWrapper(gpu: GpuProfile, choice: GraphicsWrapper): String = when (choice) {
    GraphicsWrapper.STANDARD -> STANDARD_WRAPPER
    GraphicsWrapper.GAMENATIVE -> GAMENATIVE_WRAPPER
    GraphicsWrapper.AUTO -> if (!gpu.isAdreno && (gpu.isMali || GAMENATIVE_VENDORS.containsMatchIn(gpu.label))) GAMENATIVE_WRAPPER else STANDARD_WRAPPER
}

/** PanVK r10 only for the Mali models [PanVk.profile] marked supported on Android 12+. */
internal fun canUsePanVk(gpu: GpuProfile): Boolean = gpu.isMali && gpu.supported

/** Turnip, its TU_DEBUG and Samsung's freedreno hint only exist for Adreno. */
internal fun canUseTurnip(gpu: GpuProfile): Boolean = gpu.isAdreno

/** The frame-generation layer has only been run on Adreno. */
internal fun allowsFrameGeneration(gpu: GpuProfile): Boolean = gpu.isAdreno

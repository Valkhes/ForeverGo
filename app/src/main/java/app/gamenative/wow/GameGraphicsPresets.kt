package app.gamenative.wow

import android.content.Context
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.wow.product.WowProduct
import java.io.File
import timber.log.Timber

/**
 * One-shot in-game graphics presets applied to WTF/Config.wtf.
 * Leaves ForeverGo's Resolution setting alone and is never re-applied automatically on later launches,
 * so changes the player makes inside WoW or in Settings → Graphics stay intact.
 */
enum class GraphicsPreset(
    val key: String,
    val cvars: Map<String, String>,
) {
    MINIMUM(
        key = "minimum",
        cvars = linkedMapOf(
            "hwDetect" to "\"0\"",
            "graphicsQuality" to "\"0\"",
            "RAIDgraphicsQuality" to "\"0\"",
            "ResampleQuality" to "\"0\"",
            "RenderScale" to "\"0.75\"",
            "farclip" to "\"600\"",
            "horizonClip" to "\"600\"",
            "RAIDfarclip" to "\"600\"",
            "RAIDhorizonClip" to "\"600\"",
            "graphicsViewDistance" to "\"0\"",
            "raidGraphicsViewDistance" to "\"0\"",
            "graphicsEnvironmentDetail" to "\"0\"",
            "raidGraphicsEnvironmentDetail" to "\"0\"",
            "graphicsGroundClutter" to "\"0\"",
            "raidGraphicsGroundClutter" to "\"0\"",
            "shadowMode" to "\"0\"",
            "RAIDshadowMode" to "\"0\"",
            "graphicsShadowQuality" to "\"0\"",
            "raidGraphicsShadowQuality" to "\"0\"",
            "entityShadowFadeScale" to "\"0\"",
            "worldBaseMip" to "\"2\"",
            "RAIDworldBaseMip" to "\"2\"",
            "graphicsTextureResolution" to "\"0\"",
            "raidGraphicsTextureResolution" to "\"0\"",
            "componentTextureLevel" to "\"1\"",
            "RAIDcomponentTextureLevel" to "\"1\"",
            "graphicsParticleDensity" to "\"0\"",
            "graphicsSpellDensity" to "\"0\"",
            "graphicsSSAO" to "\"0\"",
            "graphicsLiquidDetail" to "\"0\"",
            "raidGraphicsLiquidDetail" to "\"0\"",
            "graphicsDepthEffects" to "\"0\"",
            "graphicsComputeEffects" to "\"0\"",
            "raidGraphicsComputeEffects" to "\"0\"",
            "graphicsOutlineMode" to "\"0\"",
            "refraction" to "\"0\"",
            "groundEffectDensity" to "\"16\"",
        ),
    ),
    LOW(
        key = "low",
        cvars = linkedMapOf(
            "hwDetect" to "\"0\"",
            "graphicsQuality" to "\"0\"",
            "ResampleQuality" to "\"0\"",
            "RenderScale" to "\"1\"",
            "farclip" to "\"1200\"",
            "horizonClip" to "\"1200\"",
            "RAIDfarclip" to "\"1200\"",
            "RAIDhorizonClip" to "\"1200\"",
            "shadowMode" to "\"0\"",
            "RAIDshadowMode" to "\"0\"",
            "graphicsShadowQuality" to "\"0\"",
            "raidGraphicsShadowQuality" to "\"0\"",
            "entityShadowFadeScale" to "\"0\"",
            "worldBaseMip" to "\"0\"",
            "RAIDworldBaseMip" to "\"0\"",
            "graphicsTextureResolution" to "\"2\"",
            "raidGraphicsTextureResolution" to "\"2\"",
            "componentTextureLevel" to "\"0\"",
            "RAIDcomponentTextureLevel" to "\"0\"",
            "refraction" to "\"0\"",
            "groundEffectDensity" to "\"16\"",
        ),
    ),
    MEDIUM(
        key = "medium",
        cvars = linkedMapOf(
            "hwDetect" to "\"0\"",
            "graphicsQuality" to "\"3\"",
            "RAIDgraphicsQuality" to "\"2\"",
            "ResampleQuality" to "\"0\"",
            "RenderScale" to "\"1\"",
            "farclip" to "\"1800\"",
            "horizonClip" to "\"1800\"",
            "RAIDfarclip" to "\"1400\"",
            "RAIDhorizonClip" to "\"1400\"",
            "shadowMode" to "\"1\"",
            "RAIDshadowMode" to "\"0\"",
            "graphicsShadowQuality" to "\"1\"",
            "raidGraphicsShadowQuality" to "\"0\"",
            "entityShadowFadeScale" to "\"0.5\"",
            "worldBaseMip" to "\"0\"",
            "RAIDworldBaseMip" to "\"0\"",
            "graphicsTextureResolution" to "\"2\"",
            "raidGraphicsTextureResolution" to "\"2\"",
            "componentTextureLevel" to "\"0\"",
            "RAIDcomponentTextureLevel" to "\"0\"",
            "refraction" to "\"1\"",
            "groundEffectDensity" to "\"48\"",
        ),
    ),
}

object GameGraphicsPresets {
    private const val SMART_GRAPHICS = "ForeverSmartGraphics"
    private const val PREFS = "wow_settings"
    private const val KEY_PROMPT_SEEN = "graphics_preset_prompt_seen"
    private const val KEY_LAST_PRESET = "graphics_preset_last"
    private const val KEY_PENDING_PRESET = "graphics_preset_pending"
    private const val KEY_PENDING_ROOT = "graphics_preset_pending_root"

    /** [QUEUED] is a success too: the next start of the game writes the preset. */
    enum class Result { APPLIED, QUEUED, FAILED }

    /** 8.5 GiB: covers 4, 6, and 8 GB devices after kernel/modem carveout; 12 GB+ devices report ~10.8+ GiB. */
    private const val EIGHT_GB_THRESHOLD_BYTES = 9_126_805_504L

    /** All CVar keys managed by any preset, lowercased so switching Minimum -> Low/Medium clears lower-tier overrides. */
    private val ALL_MANAGED_KEYS: Set<String> =
        GraphicsPreset.entries.flatMap { it.cvars.keys }.mapTo(HashSet()) { it.lowercase() }

    /**
     * Recommends [GraphicsPreset.MINIMUM] on <= 8 GB devices or non-Adreno/experimental GPUs,
     * and leaves 12 GB+ Adreno devices on [GraphicsPreset.LOW] (ForeverGo's standard handheld defaults).
     */
    internal fun recommended(gpu: GpuProfile, totalMemBytes: Long): GraphicsPreset {
        val limitedRam = totalMemBytes in 1L..EIGHT_GB_THRESHOLD_BYTES
        return if (limitedRam || !gpu.isAdreno || !gpu.supported) {
            GraphicsPreset.MINIMUM
        } else {
            GraphicsPreset.LOW
        }
    }

    fun promptSeen(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PROMPT_SEEN, false)

    /**
     * Prompts only on a true first launch when `WTF/Config.wtf` does not exist yet, so existing
     * installs with player-tuned settings are never nagged or overwritten on update. Retail is left out:
     * it only gets the few defaults its own settings can't do without.
     */
    fun shouldPromptOnLaunch(context: Context, gameRoot: File?, product: WowProduct?): Boolean {
        if (promptSeen(context) || product == WowProduct.RETAIL) return false
        if (gameRoot != null && product != null && File(gameRoot, "${product.flavorDir}/WTF/Config.wtf").isFile) {
            return false
        }
        return true
    }

    fun markPromptSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PROMPT_SEEN, true).apply()
    }

    fun lastApplied(context: Context): GraphicsPreset? {
        val key = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_PRESET, null) ?: return null
        return GraphicsPreset.entries.firstOrNull { it.key == key }
    }

    /**
     * Merges [preset]'s CVars into [existing] Config.wtf lines while keeping all unrelated settings
     * (portal, locale, account list, audio, gxApi, keybinds, etc.) untouched.
     * Drops any CVar managed by another preset so switching Minimum -> Low/Medium clears stale overrides.
     */
    internal fun applyToConfigLines(existing: List<String>, preset: GraphicsPreset): List<String> {
        val kept = existing.filterNot { line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("SET ", ignoreCase = true)) return@filterNot false
            val key = trimmed.substring(4).trimStart().substringBefore(' ').lowercase()
            key in ALL_MANAGED_KEYS
        }
        return kept + preset.cvars.entries.map { (key, value) -> "SET $key $value" }
    }

    /**
     * Writes [preset]'s CVars into WTF/Config.wtf without touching ForeverGo's Resolution setting.
     * Queues it for [applyPendingIfAny] instead when Config.wtf doesn't exist yet (a partial file would skip the
     * portal/locale/gamepad defaults), or with [gameRunning]: WoW rewrites the file when it closes.
     */
    fun apply(context: Context, gameRoot: File?, product: WowProduct?, preset: GraphicsPreset, gameRunning: Boolean = false): Result {
        val configWtf = if (gameRoot != null && product != null) File(gameRoot, "${product.flavorDir}/WTF/Config.wtf") else null
        val queue = gameRunning || configWtf?.isFile != true
        if (!queue && !writePresetToFile(configWtf!!, preset)) return Result.FAILED

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_PROMPT_SEEN, true)
            .putString(KEY_LAST_PRESET, preset.key)
            .putString(KEY_PENDING_PRESET, preset.key.takeIf { queue })
            .putString(KEY_PENDING_ROOT, gameRoot?.path?.takeIf { queue })
            .apply()
        return if (queue) Result.QUEUED else Result.APPLIED
    }

    /**
     * Applies a queued preset once `WTF/Config.wtf` is there during launch, then forgets it, so in-game edits stay.
     * Only for the install it was queued for, and kept for the next start when the write fails. Null means nothing to write.
     */
    fun applyPendingIfAny(context: Context, gameRoot: File, product: WowProduct): Result? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val preset = prefs.getString(KEY_PENDING_PRESET, null)?.let { key -> GraphicsPreset.entries.firstOrNull { it.key == key } } ?: return null
        if (product == WowProduct.RETAIL || prefs.getString(KEY_PENDING_ROOT, null).let { it != null && it != gameRoot.path }) return null
        val configWtf = File(gameRoot, "${product.flavorDir}/WTF/Config.wtf")
        if (!configWtf.isFile || !writePresetToFile(configWtf, preset)) return Result.FAILED

        prefs.edit().remove(KEY_PENDING_PRESET).remove(KEY_PENDING_ROOT).apply()
        return Result.APPLIED
    }

    /**
     * Whether Forever Smart Graphics undoes a preset: it writes its stored graphics values back when a character enters the world.
     * WoW keeps addons on or off per character, one "Name: disabled" line in AddOns.txt; no line or no readable file means on.
     */
    fun overriddenByAddon(gameFolder: File?): Boolean {
        if (gameFolder == null || !File(gameFolder, "Interface/AddOns/$SMART_GRAPHICS").isDirectory) return false
        var folders = listOf(File(gameFolder, "WTF/Account"))
        // Account, realm, character.
        repeat(3) { folders = folders.flatMap { it.listFiles().orEmpty().filter(File::isDirectory) } }
        return folders.isEmpty() || folders.any { character ->
            runCatching { File(character, "AddOns.txt").readLines().none { it.trim().equals("$SMART_GRAPHICS: disabled", ignoreCase = true) } }.getOrDefault(true)
        }
    }

    /** Through a second file, so a full disk can't leave the player with half a Config.wtf. */
    private fun writePresetToFile(configWtf: File, preset: GraphicsPreset): Boolean {
        val temp = File(configWtf.parentFile, "Config.wtf.preset")
        return runCatching {
            temp.writeText(applyToConfigLines(configWtf.readLines(), preset).joinToString("\n") + "\n")
            check(temp.renameTo(configWtf)) { "Couldn't replace ${configWtf.path}" }
        }.onFailure {
            Timber.w(it, "Graphics preset not written")
            temp.delete()
        }.isSuccess
    }
}

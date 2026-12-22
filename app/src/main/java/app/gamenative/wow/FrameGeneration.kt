package app.gamenative.wow

import android.content.Context
import androidx.annotation.StringRes
import app.gamenative.R
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.utils.LsfgVkManager
import com.winlator.renderer.lsfg.LosslessScaling
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import timber.log.Timber

/**
 * Frame generation by one of three engines ([FrameGenEngine]). LSFG is Lossless Scaling's: its shaders live in
 * Lossless.dll, which can't ship with the app, so the player picks their own copy in Settings and it's kept in the app's
 * private storage. [LsfgVkManager] copies it into the game's container at launch. ZeroFG and WFG need no file.
 */
object FrameGeneration {
    enum class ImportResult { OK, NOT_A_DLL, NO_SHADERS, FAILED }

    private const val PREFS = "wow_settings"
    private const val KEY_ENABLED = "frame_generation"
    private const val KEY_ENGINE = "frame_generation_engine"
    private const val KEY_BACKEND = "frame_generation_backend"

    /** Windows DLLs start with "MZ"; anything this small isn't Lossless Scaling's. */
    private const val MIN_DLL_BYTES = 100_000L

    fun dllFile(context: Context) = File(context.filesDir, "lsfg/Lossless.dll")

    fun hasDll(context: Context) = dllFile(context).isFile

    /** Never touched means on with a Lossless.dll, as before there was a choice of engine, and off without one. */
    fun isEnabled(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, hasDll(context))

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun engine(context: Context) = FrameGenEngine.of(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ENGINE, null))

    fun setEngine(context: Context, engine: FrameGenEngine) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ENGINE, engine.key).apply()
    }

    /** LSFG's backend for the next start, or null when none was picked since it can be on every phone. [LsfgVkManager.backend] is the running game's. */
    fun backend(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BACKEND, null)

    fun setBackend(context: Context, backend: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BACKEND, backend).apply()
    }

    /**
     * The backend this start uses. [saved] is the container's, from before the choice was kept here. It only counts on Adreno:
     * elsewhere Legacy was never offered and a saved one was ignored, so it has to be picked again.
     */
    internal fun backendForStart(context: Context, gpu: GpuProfile, saved: String): String {
        val backend = backend(context) ?: if (gpu.isAdreno) saved else LsfgVkManager.BACKEND_NATIVE
        setBackend(context, backend)
        return backend
    }

    /** Why a start with frame generation turned on goes without it, and what the player is told. */
    enum class Blocker(@StringRes val message: Int) {
        MISSING_SHADERS(R.string.fw_frame_generation_session_missing_shaders),
        AFTER_CRASH(R.string.fw_frame_generation_after_crash),
        UNSUPPORTED(R.string.fw_frame_generation_session_unsupported),
    }

    /**
     * What keeps an [isArmed] frame generation from running, or null. The phone's own driver, which the host renderer always
     * runs on, is asked first whether it can do it; not for LSFG on Adreno. Loads that driver, so not for the main thread.
     */
    internal fun blocker(
        context: Context,
        gpu: GpuProfile,
        gxLog: File?,
        supported: (FrameGenEngine) -> Boolean = { LosslessScaling.supportsFrameGeneration(context, it.id) },
    ): Blocker? = when {
        engine(context) != FrameGenEngine.LSFG -> if (supported(engine(context))) null else Blocker.UNSUPPORTED
        !hasShaders(context) -> Blocker.MISSING_SHADERS
        gxLog != null && sitsOutAfterRebuildCrash(context, gxLog) -> Blocker.AFTER_CRASH
        !gpu.isAdreno && !supported(FrameGenEngine.LSFG) -> Blocker.UNSUPPORTED
        else -> null
    }

    /** Whether the next start gets frame generation. [gameFolder] is the product folder. Not for the main thread. */
    internal fun runs(context: Context, gpu: GpuProfile, gameFolder: File?): Boolean =
        isArmed(context) && blocker(context, gpu, gameFolder?.let(::gxLog)) == null

    fun gxLog(gameFolder: File) = File(gameFolder, "Logs/gx.log")

    /** True when frame generation should run at the next launch: the switch is on, and LSFG has its DLL. */
    fun isArmed(context: Context) = isEnabled(context) && (engine(context) != FrameGenEngine.LSFG || hasDll(context))

    /** Settings and the reports: "on (ZeroFG 1.3.0)" or "off". Not for the main thread. */
    internal fun summary(context: Context, gpu: GpuProfile, gameFolder: File?): String =
        if (runs(context, gpu, gameFolder)) "on (${engine(context).fullName}${if (picksLegacy(context)) ", Legacy" else ""})" else "off"

    private fun picksLegacy(context: Context) = engine(context) == FrameGenEngine.LSFG && backend(context) == LsfgVkManager.BACKEND_LEGACY

    private const val KEY_LAST_LAUNCH = "frame_generation_last_launch"

    /** Records whether the game was just started with LSFG, for [sitsOutAfterRebuildCrash]. */
    fun setUsedLastLaunch(context: Context, used: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_LAST_LAUNCH, used).apply()
    }

    private fun usedLastLaunch(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LAST_LAUNCH, false)

    /**
     * Whether this start should run without frame generation: the last one had it on and the game died partway
     * through rebuilding its graphics device, as it does when the server sends a new client setting (#46). Without
     * the layer the game gets through the rebuild and saves the setting, so frame generation is back on the start
     * after. Only one start is sat out: that start isn't recorded as using frame generation.
     */
    fun sitsOutAfterRebuildCrash(context: Context, gxLog: File) =
        usedLastLaunch(context) && endedInDeviceRebuild(runCatching { gxLog.readLines() }.getOrDefault(emptyList()))

    /** True when the game's graphics log [lines] stop after a device rebuild began and before it finished. */
    internal fun endedInDeviceRebuild(lines: List<String>): Boolean {
        val rebuild = lines.indexOfLast { "Doing GxRestart" in it }
        return rebuild >= 0 && lines.drop(rebuild + 1).none { "Device Create Successful" in it }
    }

    /**
     * Whether the added DLL has the shaders frame generation loads. Without them the frame-generation layer
     * closes the game as it starts, so the game is started without frame generation instead.
     */
    fun hasShaders(context: Context) = hasShaders(dllFile(context))

    /** Copies the picked file in, after checking it's a Windows DLL of a plausible size. */
    fun import(context: Context, input: InputStream): ImportResult {
        val target = dllFile(context)
        val temp = File(target.parentFile, "Lossless.dll.part")
        return try {
            target.parentFile?.mkdirs()
            input.use { src -> temp.outputStream().use { src.copyTo(it) } }
            val header = temp.inputStream().use { ByteArray(2).also { b -> it.read(b) } }
            if (header[0] != 'M'.code.toByte() || header[1] != 'Z'.code.toByte() || temp.length() < MIN_DLL_BYTES) {
                temp.delete()
                return ImportResult.NOT_A_DLL
            }
            if (!hasShaders(temp)) {
                temp.delete()
                return ImportResult.NO_SHADERS
            }
            target.delete()
            if (!temp.renameTo(target)) return ImportResult.FAILED
            setEnabled(context, true)
            ImportResult.OK
        } catch (e: Exception) {
            temp.delete()
            ImportResult.FAILED
        }
    }

    fun remove(context: Context) {
        dllFile(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_ENABLED).apply()
    }

    /**
     * The shader resources lsfg-vk extracts from Lossless.dll (RCDATA ids: mipmaps, generate, and the
     * performance-mode chain), the same list as cpp/lsfg/lsfg_dll.c. A DLL missing any of them makes the layer
     * quit with "Shader not found".
     */
    private val SHADER_IDS = listOf(255, 256) + (280..302)
    private const val RT_RCDATA = 10

    /** Reads [dll]'s resource table and checks every shader in [SHADER_IDS] is there. */
    fun hasShaders(dll: File): Boolean = try {
        val ids = rcdataIds(ByteBuffer.wrap(dll.readBytes()).order(ByteOrder.LITTLE_ENDIAN))
        val missing = SHADER_IDS.filterNot(ids::contains)
        if (missing.isNotEmpty()) Timber.w("Lossless.dll is missing shaders $missing")
        missing.isEmpty()
    } catch (e: Exception) {
        Timber.w(e, "Couldn't read Lossless.dll's resources")
        false
    }

    /** The numeric ids of the RCDATA resources in a PE file, or an empty set when it has none. */
    private fun rcdataIds(pe: ByteBuffer): Set<Int> {
        val peOffset = pe.getInt(0x3C)
        check(pe.getInt(peOffset) == 0x00004550) { "not a PE file" }
        val sectionCount = pe.getShort(peOffset + 6).toInt() and 0xFFFF
        val optionalSize = pe.getShort(peOffset + 20).toInt() and 0xFFFF
        val optional = peOffset + 24
        val dataDirectory = optional + when (pe.getShort(optional).toInt() and 0xFFFF) {
            0x10B -> 96
            0x20B -> 112
            else -> error("unknown optional header")
        }
        val resourceRva = pe.getInt(dataDirectory + 2 * 8)
        if (resourceRva == 0) return emptySet()
        val sections = optional + optionalSize
        val base = (0 until sectionCount).firstNotNullOfOrNull { i ->
            val s = sections + i * 40
            val va = pe.getInt(s + 12)
            val size = maxOf(pe.getInt(s + 8), pe.getInt(s + 16))
            if (resourceRva - va in 0 until size) pe.getInt(s + 20) + (resourceRva - va) else null
        } ?: return emptySet()

        fun entries(dir: Int) = (0 until (pe.getShort(dir + 12).toInt() and 0xFFFF) + (pe.getShort(dir + 14).toInt() and 0xFFFF))
            .map { i -> pe.getInt(dir + 16 + i * 8) to pe.getInt(dir + 16 + i * 8 + 4) }
        val subdir = 0x80000000.toInt()
        val rcdata = entries(base).firstOrNull { (name, data) -> name == RT_RCDATA && data and subdir != 0 } ?: return emptySet()
        return entries(base + (rcdata.second and subdir.inv()))
            .filter { (name, data) -> name and subdir == 0 && data and subdir != 0 }
            .map { it.first }
            .toSet()
    }

    /** Lets [LsfgVkManager] find the player's DLL; called once at app start. */
    fun init(context: Context) {
        LsfgVkManager.userDll = dllFile(context)
    }
}

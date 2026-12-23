package app.gamenative.wow

import android.content.Context
import app.gamenative.ui.screen.wow.ADRENO_8XX_DRIVER
import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.ui.screen.wow.GpuProfile
import com.winlator.core.FileUtils
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONObject
import timber.log.Timber

/**
 * Settings, Graphics driver (#68): the Vulkan driver the game runs on. Automatic keeps the device profile's pick
 * ([GpuProfile.driver]), except on Mali where it is the device's own driver; the player can also pick one of the drivers that ship with the app, the device's own
 * ("System"), or an adrenotools driver zip they added. Added drivers live next to the bundled ones in
 * contents/adrenotools/<name>, where the graphics wrapper loads them from.
 */
object GraphicsDrivers {
    const val SYSTEM = "System"
    const val PANVK = "PanVK-r10"

    /** The bundled Adreno 8xx V32 driver plus memory fixes. Only a choice: Automatic stays on V32. */
    const val V32_FGFIX = "Turnip-V32-FGfix"

    /** The drivers the app ships or the device has, in the order Settings lists them. */
    val BUILT_IN = listOf(DEFAULT_DRIVER, ADRENO_8XX_DRIVER, V32_FGFIX, PANVK, SYSTEM)

    enum class ImportResult {
        OK, INCOMPATIBLE, NEEDS_NEWER_ANDROID, WRONG_ARCHITECTURE, WRONG_PAGE_SIZE, NOT_A_DRIVER, NAME_TAKEN, TOO_LARGE, FAILED
    }

    data class Driver(val name: String, val version: String, val added: Boolean)

    private const val PREFS = "wow_settings"
    private const val KEY = "graphics_driver"

    /** Real driver zips are 10 to 60 MB unpacked; anything far bigger isn't one. */
    internal const val MAX_UNPACKED_BYTES = 512L * 1024 * 1024
    private const val MAX_ENTRIES = 256

    /** Real meta.json files are under 1 KB; checked when unpacking and before every parse. */
    private const val MAX_META_BYTES = 64L * 1024

    /** Folders above a file. Real zips use at most three. */
    private const val MAX_DEPTH = 8
    private val SAFE_NAME = Regex("""[A-Za-z0-9][A-Za-z0-9._+()\- ]{0,79}""")

    fun driversDir(context: Context) = File(context.filesDir, "contents/adrenotools")

    /** The picked driver, or null for Automatic. */
    fun chosen(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun choose(context: Context, name: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (name == null) remove(KEY) else putString(KEY, name)
        }.apply()
    }

    /** Use the same compatibility rules for Settings and for saved choices from earlier releases. */
    private fun available(name: String, gpu: GpuProfile, metadata: JSONObject?): Boolean {
        val library = metadata?.optString("libraryName").orEmpty()
        // A second build with the same name is installed under a longer ID, so go by the name it declares.
        val declared = metadata?.optString("name") ?: name
        return when {
            name == SYSTEM -> true
            name == PANVK -> canUsePanVk(gpu)
            name == DEFAULT_DRIVER -> gpu.driver == DEFAULT_DRIVER
            name == ADRENO_8XX_DRIVER || name == V32_FGFIX -> gpu.driver == ADRENO_8XX_DRIVER
            !TurnipCatalog.matchesProfile(declared, gpu) -> false
            library == PanVk.LIBRARY -> canUsePanVk(gpu)
            // PanVK's Wayland build, made for another launcher, names its library like Turnip's.
            library.contains("freedreno", true) || name.contains("turnip", true) -> canUseTurnip(gpu) && !declared.contains("panvk", true)
            else -> true
        }
    }

    /** [available], plus whether an added driver's library is intact and fits this Android version and memory page size. */
    private fun usable(dir: File, name: String, gpu: GpuProfile): Boolean {
        val driver = File(dir, name)
        val metadata = meta(driver)
        if (!available(name, gpu, metadata)) return false
        if (name in BUILT_IN) return true // Installed and repaired at launch, so it may not be there yet.
        if (metadata == null) return false
        val library = libraryFile(driver, metadata) ?: return false
        return driverProblem(library, metadata.optInt("minApi"), DriverDevice.current()) == null
    }

    internal fun applyTo(dir: File, gpu: GpuProfile, name: String?): GpuProfile {
        // Automatic on Mali is the vendor driver; PanVK is only used when picked.
        val automatic = if (gpu.isMali) gpu.copy(driver = SYSTEM) else gpu
        if (name == null || !SAFE_NAME.matches(name) || !usable(dir, name, gpu)) return automatic
        return gpu.copy(driver = name)
    }

    internal fun list(context: Context, gpu: GpuProfile): List<Driver> {
        val dir = driversDir(context)
        return list(dir).filter { usable(dir, it.name, gpu) }
    }

    /** Added drivers this device can't use, e.g. after moving to another phone. They stay installed until removed. */
    internal fun unusable(dir: File, gpu: GpuProfile): List<Driver> = list(dir).filter { it.added && !usable(dir, it.name, gpu) }

    internal fun list(dir: File): List<Driver> {
        val builtIn = BUILT_IN.map { Driver(it, if (it == SYSTEM) "" else meta(File(dir, it))?.optString("driverVersion").orEmpty(), added = false) }
        val added = dir.listFiles().orEmpty()
            .filter { it.isDirectory && it.name !in BUILT_IN && SAFE_NAME.matches(it.name) && isInstalled(dir, it.name) }
            .sortedBy { it.name.lowercase() }
            .map { Driver(it.name, meta(it)?.optString("driverVersion").orEmpty(), added = true) }
        return builtIn + added
    }

    // Match both the payload and its declared version. Vendors sometimes reuse both the name
    // and version for different binaries. Directory IDs are also used by AdrenotoolsManager.
    private fun fingerprint(root: File, metadata: JSONObject): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (key in listOf("name", "driverVersion", "packageVersion", "libraryName")) {
            digest.update(metadata.optString(key).toByteArray())
            digest.update(0.toByte())
        }
        File(root, metadata.getString("libraryName")).inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Stage each ZIP and keep older builds selectable. Never overwrite a working install. Every ZIP must hold a real
     * library that fits [device], which is the current one when null.
     */
    @Synchronized
    internal fun import(dir: File, input: InputStream, gpu: GpuProfile? = null, device: DriverDevice? = null): Pair<ImportResult, String?> {
        val temp = File(dir, ".import")
        FileUtils.delete(temp)
        try {
            temp.mkdirs()
            val unpacked = unpack(input, temp) ?: return ImportResult.TOO_LARGE to null
            if (!unpacked) return ImportResult.NOT_A_DRIVER to null
            // Some zips put everything in one folder.
            val root = if (File(temp, "meta.json").isFile) temp else
                temp.listFiles().orEmpty().singleOrNull { it.isDirectory && File(it, "meta.json").isFile } ?: return ImportResult.NOT_A_DRIVER to null
            val meta = meta(root) ?: return ImportResult.NOT_A_DRIVER to null
            // An imported archive cannot supply its own catalog receipt.
            if (File(root, ".forevergo-archive-sha256").exists()) return ImportResult.NOT_A_DRIVER to null
            val name = meta.optString("name").trim()
            val library = meta.optString("libraryName")
            // Map the upstream r10 ZIP to our built-in ID without treating its display name as a path.
            if (library == PanVk.LIBRARY && PanVk.valid(root)) {
                if (gpu != null && !canUsePanVk(gpu)) return ImportResult.INCOMPATIBLE to null
                return ImportResult.OK to PANVK
            }
            val libraryFile = libraryFile(root, meta)
            if (!SAFE_NAME.matches(name) || libraryFile == null) return ImportResult.NOT_A_DRIVER to null
            if (name in BUILT_IN) return ImportResult.NAME_TAKEN to name
            if (gpu != null && !available(name, gpu, meta)) return ImportResult.INCOMPATIBLE to null
            when (driverProblem(libraryFile, meta.optInt("minApi"), device ?: DriverDevice.current())) {
                DriverProblem.MIN_API -> return ImportResult.NEEDS_NEWER_ANDROID to null
                DriverProblem.ARCHITECTURE -> return ImportResult.WRONG_ARCHITECTURE to null
                DriverProblem.PAGE_SIZE -> return ImportResult.WRONG_PAGE_SIZE to null
                DriverProblem.NOT_A_LIBRARY -> return ImportResult.NOT_A_DRIVER to null
                null -> Unit
            }
            val hash = fingerprint(root, meta)
            val alternate = name.take(67).trimEnd() + "-" + hash.take(12)
            for (id in listOf(name, alternate)) {
                val installed = File(dir, id)
                if (!installed.exists()) continue
                val prior = meta(installed) ?: continue
                if (prior.optString("libraryName") == library && libraryFile(installed, prior) != null &&
                    fingerprint(installed, prior) == hash) return ImportResult.OK to id
            }
            val id = if (File(dir, name).exists()) alternate else name
            val target = File(dir, id)
            if (target.exists() || id in BUILT_IN) return ImportResult.NAME_TAKEN to name
            if (!root.renameTo(target)) return ImportResult.FAILED to null
            return ImportResult.OK to id
        } catch (e: Exception) {
            Timber.w(e, "Couldn't add the graphics driver")
            return ImportResult.FAILED to null
        } finally {
            FileUtils.delete(temp)
        }
    }

    internal fun import(context: Context, input: InputStream, gpu: GpuProfile) = import(driversDir(context), input, gpu, DriverDevice.current())

    /** Removes an added driver; a built-in one can't be. Picking it falls back to Automatic. */
    fun remove(context: Context, name: String): Boolean {
        if (!remove(driversDir(context), name)) return false
        if (chosen(context) == name) choose(context, null)
        return true
    }

    @Synchronized
    internal fun remove(dir: File, name: String): Boolean {
        if (name in BUILT_IN || !SAFE_NAME.matches(name)) return false
        val target = File(dir, name)
        if (target.parentFile?.canonicalFile != dir.canonicalFile || !target.isDirectory) return false
        return FileUtils.delete(target)
    }

    private fun isInstalled(dir: File, name: String): Boolean {
        val driver = File(dir, name)
        return meta(driver)?.let { libraryFile(driver, it) } != null
    }

    /** The library [metadata] names, or null unless it is a file directly inside [driver]. The loader trims the name. */
    private fun libraryFile(driver: File, metadata: JSONObject): File? {
        val library = metadata.optString("libraryName")
        if (library.isEmpty() || library != library.trim() || '/' in library) return null
        val file = File(driver, library)
        return file.takeIf { it.isFile && runCatching { it.canonicalFile.parentFile == driver.canonicalFile }.getOrDefault(false) }
    }

    internal fun meta(driver: File): JSONObject? = runCatching {
        val file = File(driver, "meta.json")
        if (file.length() > MAX_META_BYTES) return null
        JSONObject(file.readText())
    }.getOrNull()

    /**
     * True when unpacked, false when an entry escapes [into], repeats a path, nests too deep or is a folder with data,
     * null when it's too big.
     */
    internal fun unpack(input: InputStream, into: File): Boolean? {
        val base = into.canonicalPath + File.separator
        val deepest = base.count { it == File.separatorChar } + MAX_DEPTH
        val seen = HashSet<String>()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (seen.size >= MAX_ENTRIES) return null
                val out = File(into, entry.name)
                val path = out.canonicalPath
                if (!path.startsWith(base) || !seen.add(path) || path.count { it == File.separatorChar } > deepest) return false
                // Reading a folder's data here keeps ZipInputStream from inflating it uncounted on the next entry.
                if (entry.isDirectory) {
                    if (zip.read(buffer) >= 0) return false
                    out.mkdirs()
                    continue
                }
                val limit = if (out.name == "meta.json") MAX_META_BYTES else MAX_UNPACKED_BYTES
                var size = 0L
                out.parentFile?.mkdirs()
                out.outputStream().use { sink ->
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        size += read
                        total += read
                        if (size > limit || total > MAX_UNPACKED_BYTES) return null
                        sink.write(buffer, 0, read)
                    }
                }
            }
        }
        return seen.isNotEmpty()
    }
}

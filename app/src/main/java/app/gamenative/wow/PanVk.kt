package app.gamenative.wow

import app.gamenative.ui.screen.wow.GpuProfile
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import org.json.JSONObject
import timber.log.Timber

internal object PanVk {
    const val ASSET = "mali-panvk-27.0.0-devel-r10.zip"
    const val LIBRARY = "libvulkan_panfrost.so"
    private const val LIBRARY_SHA256 = "80acd461bdf07f5fb99af5c7f516e272103340b6775c22dcd347a6d418c7ac0d"
    private const val MIN_API = 31

    // Only target the models listed by JimVulkan for r10. Never infer the GPU from the phone brand.
    private val supported = setOf(
        "31", "51", "52", "71", "72", "76", "57", "68", "77", "78",
        "610", "710", "615", "715", "720", "925", "1-ULTRA",
    )
    private val family = Regex("""\b(Mali|Immortalis)(?=\b|[GT]\d|_)""", RegexOption.IGNORE_CASE)
    private val model = Regex("""^[\s_-]*G[\s_-]*(1[\s_-]+Ultra|\d+)(?=\b|_|MC\d|MP\d)""", RegexOption.IGNORE_CASE)

    fun profile(renderer: String, api: Int): GpuProfile? {
        val match = family.find(renderer) ?: return null
        val chip = model.find(renderer.substring(match.range.last + 1))?.groupValues?.get(1)
            ?.uppercase()?.replace(Regex("""[\s_]+"""), "-")
        val driver = if (api >= MIN_API && chip in supported) GraphicsDrivers.PANVK else GraphicsDrivers.SYSTEM
        val name = renderer.trim()
        return GpuProfile(driver, "", "1280x720", name, name, isMali = true, supported = driver == GraphicsDrivers.PANVK)
    }

    // r10 reports "PanVK-..." instead of "Mali-...". A successful system-driver fallback
    // inside AdrenoTools must not count as successful PanVK initialization.
    fun verifiedDriver(renderer: String?): String =
        if (renderer?.startsWith("PanVK-") == true) GraphicsDrivers.PANVK else GraphicsDrivers.SYSTEM

    fun install(dir: File, openAsset: () -> InputStream): Boolean {
        val target = File(dir, GraphicsDrivers.PANVK)
        if (valid(target)) return true
        val staging = File(dir, ".panvk-install")
        return try {
            staging.deleteRecursively()
            if (!staging.mkdirs()) return false
            if (openAsset().use { GraphicsDrivers.unpack(it, staging) } != true || !valid(staging)) return false
            // Preserve any pre-Beta 3 import that already used this name.
            val backup = File(dir, ".panvk-backup-${System.nanoTime()}")
            if (target.exists() && !target.renameTo(backup)) return false
            if (staging.renameTo(target)) return true
            if (backup.exists()) backup.renameTo(target)
            false
        } catch (e: Exception) {
            Timber.w(e, "Could not install bundled PanVK")
            false
        } finally {
            staging.deleteRecursively()
        }
    }

    fun valid(dir: File): Boolean = runCatching {
        val meta = JSONObject(File(dir, "meta.json").readText())
        if (meta.getString("libraryName") != LIBRARY || meta.getInt("minApi") != MIN_API ||
            meta.getInt("schemaVersion") != 1 || !File(dir, "NOTICE.txt").isFile) return false
        val digest = MessageDigest.getInstance("SHA-256")
        File(dir, LIBRARY).inputStream().use { src ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = src.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) } == LIBRARY_SHA256
    }.getOrDefault(false)
}

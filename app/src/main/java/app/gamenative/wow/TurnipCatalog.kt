package app.gamenative.wow

import app.gamenative.ui.screen.wow.DEFAULT_DRIVER
import app.gamenative.ui.screen.wow.GpuProfile
import app.gamenative.utils.Net
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import okhttp3.Request

/** Only explicit downloads. Automatic never reads a remote manifest or selects a downloaded driver. */
internal object TurnipCatalog {
    data class Build(val name: String, val url: String, val sha256: String) {
        val source: String get() = java.net.URI(url).path.split("/")[1]
    }

    private const val RELEASE = "https://github.com/StevenMXZ/Adreno-Tools-Drivers/releases/download"
    const val PREVIOUS_NAME = "Turnip-V32-RP6sched"

    // GraphicsDrivers.import adds part of the fingerprint to a second build with the same name.
    private val ALTERNATE_ID = Regex("""-[0-9a-f]{12}$""")
    private val adreno8xx = setOf(GpuProfile.ADRENO_8XX, GpuProfile.ADRENO_830, GpuProfile.ADRENO_840)
    private val previous = Build(
        PREVIOUS_NAME,
        "https://raw.githubusercontent.com/arusiasotto/wow-forever-a840/de6788c99708071465523d3b3b2ad95bea0efde6/driver/turnip-V32-RP6sched.zip",
        "05434d3c102563a4577f514410cc713494bcf900f52c2b935391adf87a76b77a",
    )
    private val gen8 = listOf(
        Build("Turnip Gen8 V38", "$RELEASE/v27.0.0-R1/Turnip_Gen8_V38.zip",
            "642cb514534dc6b712ce0fb16aa76db566359b6c8542f0577f8ba6dd3aff8674"),
        Build("Turnip Gen8 V41", "$RELEASE/v27-r4/Turnip_Gen8_V41.zip",
            "7de273e2f306beaa3134d64e922f15ddd0a4a841a062e81b1d8a4877b4ae6906"),
    )
    private val older = listOf(
        Build("Turnip v27.0.0-R1", "$RELEASE/v27.0.0-R1/Turnip_v27.0.0-R1.zip",
            "07938ef843a73dd47ebb88ba9c2d3bca011667bd2b657e3b4a75d9ba8ed591a0"),
        Build("Turnip v27.0.0-R4", "$RELEASE/v27-r4/Turnip_v27.0.0-R4.zip",
            "d4405b137f5938ee5de11f70a718bd81786d1607420e205d62ad35d63ea4aed6"),
    )
    private val rutabaga = Build("Rutabaga-26.10.10", "$RELEASE/gamesir/Turnip-Rutabaga-v3.zip",
        "45b92cecfd9a862dd035b784bec94fe87799ef2869018fdeca62f8f7c8798205")

    // Use the original profile. Its driver can change after the player makes a selection.
    fun options(gpu: GpuProfile, pageSize: Long): List<Build> = when {
        gpu in adreno8xx -> if (pageSize == 4096L) listOf(previous) + gen8 else gen8
        gpu == GpuProfile.ADRENO_85X -> listOf(rutabaga)
        // The 740, the 750 and every Adreno that falls back to the 740's settings.
        gpu.isAdreno && gpu.driver == DEFAULT_DRIVER -> older
        else -> emptyList()
    }

    fun isKnown(name: String): Boolean = name == previous.name || name == rutabaga.name ||
        gen8.any { it.name == name } || older.any { it.name == name }

    // Recheck known builds on ZIP import and after preferences are restored on another phone.
    fun matchesProfile(name: String, gpu: GpuProfile): Boolean = !isKnown(name) || options(gpu, 4096).any { it.name == name }

    /**
     * Render modes can only be picked on a detected 740 or 750, with the bundled 7xx build or a 7xx one downloaded from
     * this catalog. Any ZIP can use a catalog name, so the receipt in [dir] has to match that build too.
     */
    fun supportsRenderModes(dir: File, gpu: GpuProfile, id: String): Boolean {
        if (gpu != GpuProfile.ADRENO_740 && gpu != GpuProfile.ADRENO_750) return false
        if (id == DEFAULT_DRIVER) return true
        val build = older.find { it.name == id.replace(ALTERNATE_ID, "") } ?: return false
        return installed(dir, id) == build.sha256
    }

    // Limit even a chunked response. No unverified bytes enter the ZIP importer.
    internal fun verified(input: InputStream, sha256: String): ByteArray? {
        val out = ByteArrayOutputStream()
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65536)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > 8 * 1024 * 1024) return null
            out.write(buf, 0, n)
            digest.update(buf, 0, n)
        }
        return if (digest.digest().joinToString("") { "%02x".format(it) } == sha256) out.toByteArray() else null
    }

    // Different vendors sometimes publish different builds under a shared display name.
    // Only a catalog download verified by this app receives an installation receipt.
    private fun receipt(dir: File, name: String) = File(dir, "$name/.forevergo-archive-sha256")

    fun installed(dir: File, name: String): String? =
        runCatching { receipt(dir, name).takeIf { it.length() == 64L }?.readText() }.getOrNull()

    fun download(dir: File, gpu: GpuProfile, build: Build, pageSize: Long): String? {
        if (build !in options(gpu, pageSize)) return null
        return try {
            val request = Request.Builder().url(build.url).build()
            val archive = Net.http.newCall(request).execute().use { response ->
                if (!response.isSuccessful || !response.request.url.isHttps) return null
                val body = response.body ?: return null
                verified(body.byteStream(), build.sha256) ?: return null
            }
            val (result, name) = GraphicsDrivers.import(dir, archive.inputStream(), gpu)
            if (result != GraphicsDrivers.ImportResult.OK || name == null) return null
            receipt(dir, name).writeText(build.sha256)
            name
        } catch (_: IOException) {
            null
        }
    }
}

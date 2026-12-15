package app.gamenative.wow

import java.io.File
import java.security.MessageDigest

/** Both wrappers install the same filenames in the shared Wine image. Identify the installed library by content. */
internal enum class WrapperArchive(val asset: String, private val librarySha256: String) {
    STANDARD("wrapper.tzst", "b598a54166790a6fc071f08495f141f92dc192f1eb339e029bfc7a303c7486ce"),
    GAMENATIVE("wrapper-gamenative-20261212.tzst", "ebd7a1e4d67c1735bc92322a8cfd378edce749e713a830ce01c924b5dc464618");

    val installId get() = "$asset:$librarySha256"

    fun installed(root: File): Boolean {
        val library = File(root, "usr/lib/libvulkan_wrapper.so")
        val icd = File(root, "usr/share/vulkan/icd.d/wrapper_icd.aarch64.json")
        if (!library.isFile || !icd.isFile) return false
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            library.inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) } == librarySha256 &&
                icd.readText().contains("libvulkan_wrapper.so")
        }.getOrDefault(false)
    }

    companion object {
        fun forSelection(selection: String): WrapperArchive? = when {
            selection.equals(STANDARD_WRAPPER, true) -> STANDARD
            selection.equals(GAMENATIVE_WRAPPER, true) -> GAMENATIVE
            else -> null
        }
    }
}

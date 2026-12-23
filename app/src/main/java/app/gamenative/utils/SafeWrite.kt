package app.gamenative.utils

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Marks the second file a write goes through. Left behind only by a kill. */
const val SAFE_WRITE_SUFFIX = ".fgtmp"

/** Replaces this file with [text]. A full disk, a kill or a pulled card leaves the old file whole. */
fun File.writeTextSafely(text: String) = writeSafely { it.write(text.toByteArray()) }

/** Replaces this file with a copy of [source], the same way. */
fun File.copySafelyFrom(source: File) = writeSafely { out -> source.inputStream().use { it.copyTo(out) } }

fun File.writeSafely(write: (FileOutputStream) -> Unit) {
    val temp = File.createTempFile("$name.", SAFE_WRITE_SUFFIX, parentFile)
    try {
        FileOutputStream(temp).use {
            write(it)
            it.fd.sync()
        }
        Files.move(temp.toPath(), toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (e: Exception) {
        temp.delete()
        throw e
    }
}

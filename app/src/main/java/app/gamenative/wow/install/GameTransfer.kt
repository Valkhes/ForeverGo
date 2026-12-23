package app.gamenative.wow.install

import android.content.Context
import androidx.annotation.StringRes
import app.gamenative.R
import app.gamenative.wow.product.BuildInfo
import app.gamenative.wow.product.WowProduct
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import kotlinx.coroutines.CancellationException

/** A copy that was refused or given up, with the reason to show. */
class TransferException(@StringRes val text: Int) : IOException("Game copy refused")

/**
 * Copies the game folder to another place on the device. The files go into a `.copying` folder that becomes the game
 * folder only once every file is there, and the source is never changed by [run]. Every `.copying` folder this app makes
 * is written to [ledger] first, and only those are ever cleaned up.
 */
class GameTransfer(
    private val storageRoots: List<File>,
    private val ledger: File,
    private val usableSpace: (File) -> Long = { generateSequence(it) { f -> f.parentFile }.first { f -> f.exists() }.usableSpace },
) {
    private val buffer by lazy { ByteArray(BUFFER_BYTES) }

    data class Stamp(val size: Long, val modified: Long)

    /** What a game folder holds, by path inside it. [other] is set when it has links or devices, which are never copied. */
    data class Listing(val files: Map<String, Stamp>, val folders: Set<String>, val other: Boolean) {
        val bytes get() = files.values.sumOf { it.size }
    }

    /** Returns what was copied, for [deleteSource]. With [deleteSource] every file is written through to the disk. */
    fun run(
        source: File,
        destination: File,
        deleteSource: Boolean,
        onProgress: (InstallProgress) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): Listing {
        if (!isGameFolder(source)) throw TransferException(R.string.fw_storage_error_not_a_game)
        if (isStorageRoot(source)) throw TransferException(R.string.fw_storage_error_root)
        if (overlaps(source, destination)) throw TransferException(R.string.fw_storage_error_nested)
        if (isTaken(destination)) throw TransferException(R.string.fw_storage_error_taken)

        var listing = list(source)
        val needed = (listing.bytes * SPACE_MARGIN).toLong()
        // 0 is also what some storage answers when it can't tell. A full disk then stops the first write instead.
        val available = usableSpace(destination)
        if (available in 1 until needed) throw InsufficientSpaceException(needed, available)

        val copying = stage(destination, ledger)
        var made = false
        try {
            Files.createDirectory(copying.toPath())
            made = true
            val copied = mutableMapOf<String, Stamp>()
            var folders = emptySet<String>()
            var done = 0L
            var total = 0L
            var pass = 0
            while (pass == 0 || listing.files != copied || listing.folders != folders) {
                // The game's files can change during a long copy, for example by an addon update. Each pass copies what did.
                if (pass++ == MAX_PASSES) throw TransferException(R.string.fw_storage_error_changing)
                (copied.keys - listing.files.keys).forEach {
                    Files.deleteIfExists(File(copying, it).toPath())
                    copied -= it
                }
                // The check comes per folder: a parent takes its subfolders along.
                (folders - listing.folders).map { File(copying, it) }.forEach { if (it.exists()) GameData.deleteNoFollow(it.toPath()) }
                folders = listing.folders
                folders.forEach { Files.createDirectories(File(copying, it).toPath()) }

                // .build.info goes last: without it, a partial copy is never mistaken for a game folder.
                val changed = listing.files.filter { (path, stamp) -> copied[path] != stamp }.entries.sortedBy { it.key == BuildInfo.FILE_NAME }
                total += changed.sumOf { it.value.size }
                for ((path, stamp) in changed) {
                    copied -= path
                    val exists = copyFile(File(source, path), File(copying, path), stamp, flush = deleteSource) { bytes ->
                        if (isCancelled()) throw CancellationException("Copy canceled")
                        done += bytes
                        onProgress(InstallProgress(InstallProgress.Phase.DOWNLOADING, done, total, path))
                    }
                    if (exists) copied[path] = stamp
                }
                if (isCancelled()) throw CancellationException("Copy canceled")
                onProgress(InstallProgress(InstallProgress.Phase.FINALIZING, total, total, null))
                listing = list(source)
            }

            val written = list(copying).files
            if (BuildInfo.FILE_NAME !in copied || copied.any { (path, stamp) -> written[path]?.size != stamp.size }) {
                throw TransferException(R.string.fw_storage_error_incomplete)
            }
            if (!sameContent(source, copying, copied, isCancelled)) throw TransferException(R.string.fw_storage_error_incomplete)
            if (isCancelled()) throw CancellationException("Copy canceled")
            // Only an empty folder can be there, and deleting one that isn't fails.
            Files.deleteIfExists(destination.toPath())
            Files.move(copying.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } finally {
            runCatching { drop(copying, ledger, made) }
        }
        if (deleteSource) runCatching { FileChannel.open(destination.parentFile!!.toPath(), StandardOpenOption.READ).use { it.force(true) } }
        return listing
    }

    /** Deletes the old copy after a [run] that returned [copied]. False keeps it, whenever the new one might not have everything. */
    fun deleteSource(source: File, destination: File, copied: Listing): Boolean {
        if (isStorageRoot(source) || overlaps(source, destination)) return false
        val complete = list(destination).files.let { new -> copied.files.all { (path, stamp) -> new[path]?.size == stamp.size } }
        if (!complete || copied.other || !isGameFolder(source) || list(source) != copied) return false

        discard(source, ledger)
        return true
    }

    private fun isStorageRoot(folder: File) = storageRoots.any { it.canonicalPath.equals(folder.canonicalPath, ignoreCase = true) }

    /** The same folder, or one inside the other. Android's shared storage ignores upper and lower case. */
    private fun overlaps(a: File, b: File): Boolean {
        val (first, second) = listOf(a, b).map { it.canonicalPath.lowercase() + File.separator }
        return first.startsWith(second) || second.startsWith(first)
    }

    /** Copies one file; false if it's gone by now. */
    private fun copyFile(from: File, to: File, stamp: Stamp, flush: Boolean, onBytes: (Int) -> Unit): Boolean {
        val input = try {
            FileChannel.open(from.toPath(), StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)
        } catch (_: NoSuchFileException) {
            return false
        }
        input.use {
            Files.deleteIfExists(to.toPath())
            FileChannel.open(to.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
                // No further than the listed size, or a file that keeps growing would never end. The next pass copies it again.
                var left = stamp.size
                val reader = Channels.newInputStream(input)
                val writer = Channels.newOutputStream(output)
                while (left > 0) {
                    val bytes = reader.read(buffer, 0, minOf(left, BUFFER_BYTES.toLong()).toInt())
                    if (bytes < 0) break
                    writer.write(buffer, 0, bytes)
                    left -= bytes
                    onBytes(bytes)
                }
                if (flush) output.force(true)
            }
        }
        // Some storage refuses this. It only keeps the dates the same.
        to.setLastModified(stamp.modified)
        return true
    }

    /** Reads the copy back and compares it with the source. A file that can't be read, or is shorter, is not the same. */
    private fun sameContent(source: File, copy: File, files: Map<String, Stamp>, isCancelled: () -> Boolean): Boolean {
        val copied = ByteArray(BUFFER_BYTES)
        return files.all { (path, stamp) ->
            if (isCancelled()) throw CancellationException("Copy canceled")
            try {
                RandomAccessFile(File(source, path), "r").use { a ->
                    RandomAccessFile(File(copy, path), "r").use { b ->
                        offsets(stamp.size).all { offset ->
                            val length = minOf(BUFFER_BYTES.toLong(), stamp.size - offset).toInt()
                            a.seek(offset)
                            a.readFully(buffer, 0, length)
                            b.seek(offset)
                            b.readFully(copied, 0, length)
                            ByteBuffer.wrap(buffer, 0, length) == ByteBuffer.wrap(copied, 0, length)
                        }
                    }
                }
            } catch (_: IOException) {
                false
            }
        }
    }

    companion object {
        /** Marks a folder that's still being copied, or being deleted. */
        const val SUFFIX = ".copying"
        private const val MAX_PASSES = 5
        private const val SPACE_MARGIN = 1.02
        private const val BUFFER_BYTES = 1024 * 1024
        private const val WHOLE_BYTES = 64L * 1024 * 1024
        private const val SAMPLES = 8

        private const val LEDGER = "transfer-staging.txt"

        /** A login.txt a failed start left behind holds the password in plain text, so it never goes along. */
        private val loginFiles = WowProduct.entries.map { File(it.flavorDir, "login.txt").path }.toSet()

        /** Staging folders of this process that a cleanup must leave alone. */
        private val inUse = mutableSetOf<String>()

        fun ledger(context: Context) = File(context.filesDir, LEDGER)

        fun isGameFolder(folder: File) =
            Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) && File(folder, BuildInfo.FILE_NAME).isFile

        /** Where a copy is read back: every block of a file up to [WHOLE_BYTES]; of a bigger one, [SAMPLES] blocks from the first to the last. */
        internal fun offsets(size: Long): List<Long> {
            val blocks = (size + BUFFER_BYTES - 1) / BUFFER_BYTES
            if (size <= WHOLE_BYTES) return (0 until blocks).map { it * BUFFER_BYTES }
            return (0 until SAMPLES).map { (blocks - 1) * it / (SAMPLES - 1) * BUFFER_BYTES }
        }

        /** Anything but an empty folder is in the way, also when it isn't a complete game. */
        fun isTaken(folder: File) = Files.exists(folder.toPath(), LinkOption.NOFOLLOW_LINKS) &&
            (!Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) || folder.list()?.isEmpty() != true)

        fun sizeOf(folder: File) = list(folder).bytes

        /** Renamed first, so a deletion that's cut short leaves a leftover and never half a game. */
        fun discard(folder: File, ledger: File) {
            val leftover = stage(folder, ledger)
            var moved = false
            try {
                Files.move(folder.toPath(), leftover.toPath(), StandardCopyOption.ATOMIC_MOVE)
                moved = true
            } finally {
                drop(leftover, ledger, moved)
            }
        }

        /** Deletes what an interrupted copy or deletion of an earlier run left behind. Only folders in [ledger]. */
        fun removeLeftovers(ledger: File) {
            val stale = synchronized(this) { (read(ledger) - inUse).also { inUse += it } }
            stale.forEach { runCatching { drop(File(it), ledger, owned = true) } }
        }

        /** A new staging folder name next to [folder], on the ledger before anything is made there. */
        @Synchronized
        private fun stage(folder: File, ledger: File): File {
            val staging = File(folder.parentFile, "${folder.name}.${UUID.randomUUID().toString().take(8)}$SUFFIX")
            write(ledger, read(ledger) + staging.path)
            inUse += staging.path
            return staging
        }

        /** Deletes [staging] if [owned], and takes it off the ledger once it's gone. One that won't go stays on it for later. */
        private fun drop(staging: File, ledger: File, owned: Boolean) {
            // A card that isn't in the phone right now still holds the folder, so it stays on the ledger for later.
            val away = staging.parentFile?.exists() != true
            val deleted = runCatching { if (owned && Files.exists(staging.toPath(), LinkOption.NOFOLLOW_LINKS)) GameData.deleteNoFollow(staging.toPath()) }
            synchronized(this) {
                inUse -= staging.path
                if (deleted.isSuccess && !away) write(ledger, read(ledger) - staging.path)
            }
            deleted.getOrThrow()
        }

        private fun read(ledger: File) = if (ledger.isFile) ledger.readLines().filter { it.isNotBlank() }.toSet() else emptySet()

        private fun write(ledger: File, paths: Set<String>) {
            ledger.parentFile?.mkdirs()
            val next = File(ledger.path + ".new")
            FileOutputStream(next).use { out ->
                out.write(paths.joinToString("") { "$it\n" }.toByteArray())
                out.fd.sync()
            }
            Files.move(next.toPath(), ledger.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }

        private fun list(root: File): Listing {
            val files = mutableMapOf<String, Stamp>()
            val folders = mutableSetOf<String>()
            var other = false
            val top = root.toPath()
            Files.walkFileTree(
                top,
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                        if (dir != top) folders += top.relativize(dir).toString()
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        if (top.relativize(file).toString() in loginFiles) return FileVisitResult.CONTINUE
                        if (attrs.isRegularFile) {
                            files[top.relativize(file).toString()] = Stamp(attrs.size(), attrs.lastModifiedTime().toMillis())
                        } else {
                            other = true
                        }
                        return FileVisitResult.CONTINUE
                    }

                    // Removed while the folder was being read.
                    override fun visitFileFailed(file: Path, e: IOException): FileVisitResult =
                        if (e is NoSuchFileException && file != top) FileVisitResult.CONTINUE else throw e
                },
            )
            return Listing(files, folders, other)
        }
    }
}

package app.gamenative.wow.install

import androidx.annotation.StringRes
import app.gamenative.R
import app.gamenative.wow.product.BuildInfo
import java.io.File
import java.io.IOException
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
import kotlinx.coroutines.CancellationException

/** A copy that was refused or given up, with the reason to show. */
class TransferException(@StringRes val text: Int) : IOException("Game copy refused")

/**
 * Copies the game folder to another place on the device. The files go into a `.copying` folder that becomes the game
 * folder only once every file is there, and the source is never changed by [run].
 */
class GameTransfer(
    private val storageRoots: List<File>,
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
        val copying = copyingFolder(destination)
        if (!isGameFolder(source)) throw TransferException(R.string.fw_storage_error_not_a_game)
        if (isStorageRoot(source)) throw TransferException(R.string.fw_storage_error_root)
        if (overlaps(source, destination) || overlaps(source, copying)) throw TransferException(R.string.fw_storage_error_nested)
        if (isTaken(destination)) throw TransferException(R.string.fw_storage_error_taken)
        removeLeftover(copying)

        var listing = list(source)
        val needed = (listing.bytes * SPACE_MARGIN).toLong()
        // 0 is also what some storage answers when it can't tell. A full disk then stops the first write instead.
        val available = usableSpace(destination)
        if (available in 1 until needed) throw InsufficientSpaceException(needed, available)

        Files.createDirectory(copying.toPath())
        try {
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
            if (isCancelled()) throw CancellationException("Copy canceled")
            // Only an empty folder can be there, and deleting one that isn't fails.
            Files.deleteIfExists(destination.toPath())
            Files.move(copying.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: Throwable) {
            runCatching { removeLeftover(copying) }
            throw e
        }
        if (deleteSource) runCatching { FileChannel.open(destination.parentFile!!.toPath(), StandardOpenOption.READ).use { it.force(true) } }
        return listing
    }

    /** Deletes the old copy after a [run] that returned [copied]. False keeps it, whenever the new one might not have everything. */
    fun deleteSource(source: File, destination: File, copied: Listing): Boolean {
        if (isStorageRoot(source) || overlaps(source, destination) || overlaps(copyingFolder(source), destination)) return false
        val complete = list(destination).files.let { new -> copied.files.all { (path, stamp) -> new[path]?.size == stamp.size } }
        if (!complete || copied.other || !isGameFolder(source) || list(source) != copied) return false

        discard(source)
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

    companion object {
        /** Marks a folder that's still being copied, or being deleted. */
        const val SUFFIX = ".copying"
        private const val MAX_PASSES = 5
        private const val SPACE_MARGIN = 1.02
        private const val BUFFER_BYTES = 1024 * 1024

        fun copyingFolder(folder: File) = File(folder.parentFile, folder.name + SUFFIX)

        fun isGameFolder(folder: File) =
            Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) && File(folder, BuildInfo.FILE_NAME).isFile

        /** Anything but an empty folder is in the way, also when it isn't a complete game. */
        fun isTaken(folder: File) = Files.exists(folder.toPath(), LinkOption.NOFOLLOW_LINKS) &&
            (!Files.isDirectory(folder.toPath(), LinkOption.NOFOLLOW_LINKS) || folder.list()?.isEmpty() != true)

        fun sizeOf(folder: File) = list(folder).bytes

        /** Renamed first, so a deletion that's cut short leaves a leftover and never half a game. */
        fun discard(folder: File) {
            val leftover = copyingFolder(folder)
            removeLeftover(leftover)
            Files.move(folder.toPath(), leftover.toPath(), StandardCopyOption.ATOMIC_MOVE)
            removeLeftover(leftover)
        }

        /** One at a time, so a cleanup that's still running can't reach into the next copy. */
        @Synchronized
        fun removeLeftover(copying: File, unless: () -> Boolean = { false }) {
            if (!unless() && Files.exists(copying.toPath(), LinkOption.NOFOLLOW_LINKS)) GameData.deleteNoFollow(copying.toPath())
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

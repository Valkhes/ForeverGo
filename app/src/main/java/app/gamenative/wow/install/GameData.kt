package app.gamenative.wow.install

import com.winlator.core.FileUtils
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Clears the game's world data so the game downloads it again when it next runs, the same state as a fresh install.
 * Only `Data/data` and our full download's working folders go. Settings, addons, the game program and
 * `Data/config` and `Data/indices`, which the game needs to download, all stay.
 */
object GameData {
    /** Where the folders wait to be deleted, so the game never sees half-deleted data. */
    const val CLEARING = "foreverywhere-cleared"

    private val CLEARED = listOf("data", FullDownloader.STAGING, FullDownloader.OLD)

    fun clear(root: File) {
        if (!File(root, ".build.info").isFile) throw IOException("${root.path} isn't a game folder")
        val data = realDataFolder(root) ?: throw IOException("The game's Data folder isn't a normal folder")
        finishClearing(root)
        File(root, FullDownloader.MARKER).delete()
        val clearing = Files.createDirectory(data.resolve(CLEARING))
        for (name in CLEARED) {
            val folder = data.resolve(name)
            if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) Files.move(folder, clearing.resolve(name))
        }
        deleteNoFollow(clearing)
    }

    /** Deletes what a clear left behind if the app was closed partway through. */
    fun finishClearing(root: File) {
        if (!File(root, ".build.info").isFile) return
        val clearing = realDataFolder(root)?.resolve(CLEARING) ?: return
        if (Files.exists(clearing, LinkOption.NOFOLLOW_LINKS)) deleteNoFollow(clearing)
    }

    private fun realDataFolder(root: File): Path? =
        root.toPath().resolve("Data").takeIf { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }

    /** Deletes [path] and what's under it. A link is removed without touching what it points to. */
    fun deleteNoFollow(path: Path) = FileUtils.deleteTree(path)
}

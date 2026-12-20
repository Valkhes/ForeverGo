package app.gamenative.wow.debug

import android.content.Context
import app.gamenative.wow.product.GameVersion
import app.gamenative.wow.product.InstallScanner
import java.io.File
import org.json.JSONObject

/** The kind of place the game is in. Reports hide the path, but App and Shared storage fail in different ways. */
internal data class GamePlace(val inApp: Boolean, val defaultFolder: Boolean, val sdCard: Boolean) {
    override fun toString() = listOfNotNull(
        when {
            inApp -> "App storage"
            defaultFolder -> "Shared storage (default folder)"
            else -> "Shared storage (custom folder)"
        },
        "on the SD card".takeIf { sdCard },
    ).joinToString(" ")

    fun json() = JSONObject().put("storage", if (inApp) "app" else "shared").put("folder", if (defaultFolder) "default" else "custom").put("sdCard", sdCard)

    companion object {
        fun of(context: Context, root: File) = runCatching { of(root, InstallScanner.storageRoots(context), InstallScanner.appRoots(context)) }.getOrNull()

        /** Pure. The first of [shared] is the phone's own storage. */
        fun of(root: File, shared: List<File>, app: List<File>): GamePlace {
            val folder = root.canonicalFile
            fun within(parents: List<File>) = parents.any { folder.startsWith(it.canonicalFile) }
            val default = (shared + app).any { File(it, GameVersion.FOREVER.defaultFolder).canonicalFile == folder }
            return GamePlace(within(app), default, sdCard = !within(shared.take(1)) && within(shared.drop(1) + app))
        }
    }
}

package app.gamenative.wow

import java.io.File
import java.io.RandomAccessFile
import timber.log.Timber

/**
 * Proton 11.0-3 ends SetCursorPos with XFixesShowCursor where older builds sent XNoOp. Our X server has no XFIXES, so libXfixes sends
 * nothing, and Wine then takes every mouse move for one from before the warp until its next X request, often 100 ms later: a camera
 * drag stands still and jumps. This puts the XNoOp call back in the unpacked winex11.so, also in one a released version unpacked.
 */
internal object ProtonMouseFix {
    const val DRIVER = "lib/wine/aarch64-unix/winex11.so"
    const val SIZE = 425_408L

    // In X11DRV_SetCursorPos: "blr x9" (XFixesShowCursor), the display already in x0, becomes "bl XNoOp@plt".
    const val OFFSET = 0x3c558L
    const val SHOW_CURSOR = 0x20013fd6
    const val NO_OP = 0xca990094.toInt()

    /** Whether the driver in [protonDir] has the fix now. Any other build of it is left alone. */
    fun apply(protonDir: File) = runCatching {
        RandomAccessFile(File(protonDir, DRIVER), "rw").use { driver ->
            if (driver.length() != SIZE) return@use false
            driver.seek(OFFSET)
            val call = driver.readInt()
            if (call == SHOW_CURSOR) {
                driver.seek(OFFSET)
                driver.writeInt(NO_OP)
            }
            call == SHOW_CURSOR || call == NO_OP
        }
    }.onFailure { Timber.e(it, "Proton mouse fix failed") }.getOrDefault(false).also { if (!it) Timber.w("Proton mouse fix: not the driver it was made for") }
}

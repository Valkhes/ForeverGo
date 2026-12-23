package com.winlator.core

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveLinksTest {
    private val core = listOf("src", "app/src").map { File(it, "main/java/com/winlator/core") }.first { it.isDirectory }

    @Test
    fun packedDrivesThatLeaveThePrefixAreSkipped() {
        assertTrue(TarCompressorUtils.isOutsideDrive(File("/p/.wine/dosdevices/d:"), "/storage/emulated/0/Download"))
        assertFalse(TarCompressorUtils.isOutsideDrive(File("/p/.wine/dosdevices/c:"), "../drive_c"))
        assertFalse(TarCompressorUtils.isOutsideDrive(File("/p/usr/lib/x.so"), "/system/lib64/x.so"))
    }

    // By source: making a link needs android.system.Os, which unit tests don't have.
    @Test
    fun nothingPutsDownloadBackIntoThePrefix() {
        assertFalse(File(core, "WineUtils.java").readText().contains("DIRECTORY_DOWNLOADS"))
        assertTrue(File(core, "TarCompressorUtils.java").readText().contains("if (isOutsideDrive("))
        assertTrue(File(core, "SharedComponents.java").readText().contains("TarCompressorUtils.isOutsideDrive("))
    }
}

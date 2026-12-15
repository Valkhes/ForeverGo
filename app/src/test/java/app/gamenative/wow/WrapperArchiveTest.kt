package app.gamenative.wow

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WrapperArchiveTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun archiveSelectionUsesTheResolvedName() {
        assertEquals(WrapperArchive.STANDARD, WrapperArchive.forSelection("Wrapper"))
        assertEquals(WrapperArchive.GAMENATIVE, WrapperArchive.forSelection("wrapper-gamenative"))
        assertNull(WrapperArchive.forSelection("wrapper-custom"))
        assertNotEquals(WrapperArchive.STANDARD.installId, WrapperArchive.GAMENATIVE.installId)
    }

    @Test fun missingOrTruncatedLibraryCannotCountAsInstalled() {
        val image = temp.root
        val icd = File(image, "usr/share/vulkan/icd.d/wrapper_icd.aarch64.json")
        icd.parentFile!!.mkdirs()
        icd.writeText("libvulkan_wrapper.so")
        val library = File(image, "usr/lib/libvulkan_wrapper.so")
        library.parentFile!!.mkdirs()
        for (archive in WrapperArchive.entries) {
            library.delete()
            assertFalse(archive.installed(image))
            library.writeBytes(byteArrayOf(0x7f, 69, 76, 70))
            assertFalse(archive.installed(image))
        }
    }
}

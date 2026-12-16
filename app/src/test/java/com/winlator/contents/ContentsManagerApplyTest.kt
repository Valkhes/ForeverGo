package com.winlator.contents

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ContentsManagerApplyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val system32 = File(context.filesDir, "imagefs/home/xuser/.wine/drive_c/windows/system32")
    private val profile = ContentProfile().apply {
        type = ContentProfile.ContentType.CONTENT_TYPE_DXVK
        verName = "9.9-test"
        fileList = listOf("d3d11.dll", "dxgi.dll").map { name ->
            ContentProfile.ContentFile().apply {
                source = "system32/$name"
                target = "\${system32}/$name"
            }
        }
    }

    private fun source(name: String) =
        File(ContentsManager.getInstallDir(context, profile), "system32/$name").apply { parentFile!!.mkdirs() }

    @Test
    fun tellsWhetherEveryFileWasCopied() {
        source("d3d11.dll").writeText("new d3d11")
        source("dxgi.dll").writeText("new dxgi")
        system32.mkdirs()
        File(system32, "dxgi.dll").writeText("old dxgi")
        assertTrue(ContentsManager(context).applyContent(profile))
        assertEquals("new dxgi", File(system32, "dxgi.dll").readText())

        source("d3d11.dll").delete()
        assertFalse("a missing file", ContentsManager(context).applyContent(profile))

        source("d3d11.dll").writeText("new d3d11")
        system32.deleteRecursively()
        system32.writeText("in the way")
        assertFalse("a target that can't be written", ContentsManager(context).applyContent(profile))
    }
}

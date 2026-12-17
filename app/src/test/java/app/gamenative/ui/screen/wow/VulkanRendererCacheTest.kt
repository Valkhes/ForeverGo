package app.gamenative.ui.screen.wow

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class VulkanRendererCacheTest {

    @Test
    fun cachesNonBlankRendererPerBuildFingerprint() {
        val context = RuntimeEnvironment.getApplication()
        var calls = 0
        val first = GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-1") {
            calls++
            "  PowerVR C-Series CXTP-48-1536 MC1  "
        }
        val second = GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-1") {
            calls++
            "should-not-run"
        }
        assertEquals("PowerVR C-Series CXTP-48-1536 MC1", first)
        assertEquals("PowerVR C-Series CXTP-48-1536 MC1", second)
        assertEquals(1, calls)

        // An OS/driver update changes Build.FINGERPRINT and forces a fresh probe.
        val afterOta = GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-2") {
            calls++
            "PowerVR C-Series Updated"
        }
        assertEquals("PowerVR C-Series Updated", afterOta)
        assertEquals(2, calls)
    }

    @Test
    fun failedProbeIsNotCached() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals("Unknown", GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-failed") { "Unknown" })
        assertEquals("Xclipse 940", GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-failed") { "Xclipse 940" })
    }

    @Test
    fun blankProbeResultIsNotCached() {
        val context = RuntimeEnvironment.getApplication()
        var calls = 0
        val first = GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-blank") {
            calls++
            ""
        }
        val second = GpuProfile.cachedVulkanRenderer(context, fingerprint = "build-blank") {
            calls++
            "Xclipse 940"
        }
        assertEquals("", first)
        assertEquals("Xclipse 940", second)
        assertEquals(2, calls)
    }
}

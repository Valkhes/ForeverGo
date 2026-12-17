package app.gamenative.ui.screen.wow

import app.gamenative.wow.driverKind
import app.gamenative.wow.resolveDxvk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuProfileTest {

    @Test
    fun questThreeAndThreeSAreDetected() {
        assertTrue(isMetaQuest3("Oculus", "Quest 3", "SXR2230P"))
        assertTrue(isMetaQuest3("Oculus", "Quest 3S", "SXR2230P"))
        assertTrue(isMetaQuest3("oculus", "Eureka", "SXR2230P"))
    }

    @Test
    fun otherDevicesAreNot() {
        assertFalse(isMetaQuest3("Oculus", "Quest 2", "SXR2130"))
        assertFalse(isMetaQuest3("AYN", "Odin2", "SM8550"))
        assertFalse(isMetaQuest3("samsung", "SM-S911B", "SM8550"))
    }

    @Test
    fun questUsesTheHeadsetsOwnDriverAndLighterDefaults() {
        assertEquals("System", GpuProfile.QUEST.driver)
        assertEquals("1280x720", GpuProfile.QUEST.screenSize)
        assertEquals(
            "version=System,adrenotoolsTurnip=1,resourceType=buffer,bcnEmulation=auto,quality=high,maxDeviceMemory=1536",
            graphicsDriverConfig(GpuProfile.QUEST),
        )
    }

    @Test
    fun otherDevicesKeepTheirGraphicsConfig() {
        assertEquals(
            "version=Turnip-WoW-26.3.2-kgsl,adrenotoolsTurnip=1,resourceType=buffer,bcnEmulation=auto,quality=high",
            graphicsDriverConfig(GpuProfile.ADRENO_740),
        )
    }

    @Test
    fun everyAdreno8xxGetsTheAdreno8xxProfile() {
        // Snapdragon 8s Gen 4 (SM8735, Adreno 825), issue #5.
        assertTrue(isAdreno8xx("Adreno (TM) 825", "SM8735", "qcom"))
        assertTrue(isAdreno8xx("", "SM8735", "qcom"))
        // Snapdragon 8 Elite and 8 Elite Gen 5, as before.
        assertTrue(isAdreno8xx("Adreno (TM) 830", "", "qcom"))
        assertTrue(isAdreno8xx("", "SM8850", "qcom"))
        // Snapdragon 8 Gen 5 (SM8845, Adreno 829), found by upstream.
        assertTrue(isAdreno8xx("", "SM8845", "qcom"))
        assertTrue(isAdreno8xx("", "", "sun"))
    }

    @Test
    fun adreno850AndNewerGetTheirOwnProfile() {
        // RedMagic 12 Pro, #76 and #78.
        assertTrue(isAdreno85x("Adreno (TM) 850"))
        assertTrue(isAdreno85x("Adreno (TM) 860"))
        assertFalse(isAdreno85x("Adreno (TM) 840"))
        assertFalse(isAdreno85x("Adreno (TM) 830"))
        assertFalse(isAdreno85x("Adreno (TM) 8500"))
        assertFalse(isAdreno85x(""))
    }

    @Test
    fun adreno7xxIsNot8xx() {
        assertFalse(isAdreno8xx("Adreno (TM) 740", "SM8550", "kalama"))
        assertFalse(isAdreno8xx("Adreno (TM) 750", "SM8650", "pineapple"))
        assertFalse(isAdreno8xx("Adreno (TM) 735", "SM7675", "qcom"))
    }

    @Test
    fun onlyTheAdreno722GetsTheDeviceDriverProfile() {
        // Retroid Pocket Duo, issue #65.
        assertTrue(isAdreno722("Adreno (TM) 722"))
        assertFalse(isAdreno722("Adreno (TM) 720"))
        assertFalse(isAdreno722("Adreno (TM) 740"))
        assertFalse(isAdreno722("Adreno (TM) 7220"))
        assertFalse(isAdreno722(""))
    }

    @Test
    fun socketPathFitsOnBuiltInStorageButNotAnAdoptedSdCard() {
        // #70: the Retroid Pocket Nova with the app on an SD card set up as internal storage.
        assertTrue(fitsSocketPath(xSocketPath(java.io.File("/data/user/0/app.wowforeverywhere/files/imagefs"))))
        assertFalse(fitsSocketPath(xSocketPath(java.io.File("/mnt/expand/daa02580-9885-4bde-b4ce-6073d0fc0351/user/0/app.wowforeverywhere/files/imagefs"))))
    }

    @Test
    fun powerVrDevicesGetSystemDriverAnd2GbMemoryCap() {
        val pixel11 = GpuProfile.forRenderer("PowerVR C-Series CXTP-48-1536 MC1", 37)
        assertEquals("System", pixel11.driver)
        assertEquals("1280x720", pixel11.screenSize)
        assertEquals(2048, pixel11.maxDeviceMemory)
        assertTrue(pixel11.isPowerVr)
        assertFalse(pixel11.isAdreno)
        assertFalse(pixel11.isMali)
        assertEquals(DXVK_PATCHED, resolveDxvk(pixel11, null, driverKind(pixel11)))
        assertEquals(DXVK_STANDARD, resolveDxvk(GpuProfile.ADRENO_740, null, driverKind(GpuProfile.ADRENO_740)))
    }

    @Test
    fun lowRamDevicesReceiveConservativeDeviceMemoryCap() {
        val gib = 1024L * 1024L * 1024L
        assertEquals(0, GpuProfile.ramMemoryCapMb(0L))
        assertEquals(1536, GpuProfile.ramMemoryCapMb((5.6 * gib).toLong()))
        assertEquals(2048, GpuProfile.ramMemoryCapMb((7.5 * gib).toLong()))
        assertEquals(0, GpuProfile.ramMemoryCapMb((11.2 * gib).toLong()))
        assertEquals(0, GpuProfile.ramMemoryCapMb((15.2 * gib).toLong()))

        // 8 GB Snapdragon gets a 2048 MB cap; 12+ GB stays uncapped.
        assertEquals(2048, GpuProfile.applyRamMemoryCap(GpuProfile.ADRENO_740, (7.5 * gib).toLong()).maxDeviceMemory)
        assertEquals(0, GpuProfile.applyRamMemoryCap(GpuProfile.ADRENO_740, (11.5 * gib).toLong()).maxDeviceMemory)
        // Lower profile caps (Quest 3 at 1536 MB) are never loosened on an 8 GB device.
        assertEquals(1536, GpuProfile.applyRamMemoryCap(GpuProfile.QUEST, (7.5 * gib).toLong()).maxDeviceMemory)
        // 6 GB device tightens even a 2048 MB profile down to 1536 MB.
        val powerVr = GpuProfile.forRenderer("PowerVR C-Series CXTP-48-1536 MC1", 37)
        assertEquals(1536, GpuProfile.applyRamMemoryCap(powerVr, (5.5 * gib).toLong()).maxDeviceMemory)
    }
}

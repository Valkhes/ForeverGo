package com.winlator.core

import com.winlator.core.envvars.EnvVars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DXVKHelperTest {

    @Test
    fun emptyOrZeroOptionsOnlyLimitTheFrameQueue() {
        assertEquals("dxgi.maxFrameLatency = 1;", DXVKHelper.buildConfig(KeyValueSet("")))
        assertEquals("dxgi.maxFrameLatency = 1;", DXVKHelper.buildConfig(KeyValueSet("version=2.4.1,framerate=0,maxDeviceMemory=0")))
    }

    @Test
    fun maxDeviceMemoryFormatsSemicolonSeparatedWithoutQuotesOrNewlines() {
        val config = DXVKHelper.buildConfig(KeyValueSet("version=2.4.1,maxDeviceMemory=2048"))
        assertEquals("dxgi.maxFrameLatency = 1; dxgi.maxDeviceMemory = 2048; dxgi.maxSharedMemory = 2048;", config)
        assertFalse(config.contains("\n"))
        assertFalse(config.startsWith("\""))

        val env = EnvVars().apply { put("DXVK_CONFIG", config) }
        assertEquals(config, EnvVars(env.toString()).get("DXVK_CONFIG"))
    }

    @Test
    fun multipleOptionsAreSemicolonSeparated() {
        val config = DXVKHelper.buildConfig(
            KeyValueSet("maxDeviceMemory=1536,maxFeatureLevel=11_1,constantBufferRangeCheck=1"),
        )
        assertEquals(
            "dxgi.maxFrameLatency = 1; dxgi.maxDeviceMemory = 1536; dxgi.maxSharedMemory = 1536; " +
                "d3d11.maxFeatureLevel = 11_1; d3d11.constantBufferRangeCheck = True;",
            config,
        )
    }
}

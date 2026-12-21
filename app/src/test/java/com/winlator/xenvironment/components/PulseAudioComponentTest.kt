package com.winlator.xenvironment.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PulseAudioComponentTest {
    private val binary = "/data/app/~~x==/app.forevergo.dev-y==/lib/arm64/libpulseaudio.so"

    private fun matches(vararg args: String) = PulseAudioComponent.isPulseAudioCmdline(args.joinToString("") { "$it\u0000" })

    @Test fun serverStartedThroughTheLinker() = assertTrue(matches("/system/bin/linker64", binary, "--system=false", "--daemonize=true"))

    @Test fun serverStartedByPath() = assertTrue(matches(binary, "--system=false"))

    @Test fun otherProcessesAreLeftAlone() {
        assertFalse(matches("/system/bin/linker64", "/data/data/app.forevergo.dev/files/imagefs/opt/proton/bin/wine", "explorer"))
        assertFalse(matches("C:\\windows\\system32\\services.exe"))
        assertFalse(matches("/system/bin/linker64", "/data/data/app.forevergo.dev/files/pulseaudio/pactl", "info"))
        assertFalse(matches("app.forevergo.dev"))
        assertFalse(matches("grep", "libpulseaudio.so"))
        assertFalse(PulseAudioComponent.isPulseAudioCmdline(""))
    }

    @Test fun performanceModeFollowsLowLatencyUnlessExplicitlySet() {
        assertEquals(PulseAudioComponent.PERFORMANCE_MODE_NONE, PulseAudioComponent.resolvePerformanceMode(false, null))
        assertEquals(PulseAudioComponent.PERFORMANCE_MODE_LOW_LATENCY, PulseAudioComponent.resolvePerformanceMode(true, null))
        assertEquals(2, PulseAudioComponent.resolvePerformanceMode(false, 2))
    }

    @Test fun nativeSampleRatePrefers48kOrValidDeviceRate() {
        assertEquals(48000, PulseAudioComponent.resolveSampleRate(null))
        assertEquals(48000, PulseAudioComponent.resolveSampleRate(""))
        assertEquals(48000, PulseAudioComponent.resolveSampleRate("48000"))
        assertEquals(44100, PulseAudioComponent.resolveSampleRate("44100"))
        assertEquals(48000, PulseAudioComponent.resolveSampleRate("96000"))
    }

    @Test fun sinkModuleLineAndDaemonConfUseResolvedModeAndRate() {
        assertEquals(
            "load-module module-aaudio-sink volume=1.0 performance_mode=0 rate=48000",
            PulseAudioComponent.buildSinkModuleLine(1.0f, 0, false, 48000),
        )
        assertEquals(
            "load-module module-aaudio-sink volume=1.0 performance_mode=1 rate=44100 low_latency=true",
            PulseAudioComponent.buildSinkModuleLine(1.0f, 1, true, 44100),
        )
        assertEquals(
            "default-sample-rate = 48000\nalternate-sample-rate = 44100\n",
            PulseAudioComponent.buildDaemonConf(48000),
        )
    }
}

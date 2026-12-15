package com.winlator.xenvironment.components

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
}

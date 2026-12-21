package com.winlator.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Signals do nothing here, so every process in the fake /proc is one that SIGKILL can't end. */
@RunWith(RobolectricTestRunner::class)
class ProcessHelperLeftoverTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var proc: File

    @Before
    fun setUp() {
        proc = folder.newFolder("proc")
        File(proc, "self").mkdirs()
    }

    private fun process(pid: Int, name: String, cmdline: String = "", state: String = "Z (zombie)", threads: Int = 6, uid: Int = MY_UID) {
        val dir = File(proc, "$pid").apply { mkdirs() }
        File(dir, "status").writeText("Name:\t$name\nState:\t$state\nPid:\t$pid\nPPid:\t1\nUid:\t$uid\t$uid\t$uid\t$uid\nThreads:\t$threads\n")
        File(dir, "cmdline").writeText(cmdline.replace(' ', '\u0000'))
    }

    private fun leftovers() = ProcessHelper.listWineProcesses(proc, MY_UID, MY_PID, ProcessHelper.LEFTOVER).sorted()

    private fun running() = ProcessHelper.listWineProcesses(proc, MY_UID, MY_PID, ProcessHelper.LIVE).sorted()

    /** What a stop, pause and resume signal. */
    private fun all() = ProcessHelper.listWineProcesses(proc, MY_UID, MY_PID, ProcessHelper.LIVE or ProcessHelper.LEFTOVER).sorted()

    private fun hardKill() = ProcessHelper.hardKillStaleWineProcesses(proc, MY_UID, MY_PID)

    @Test
    fun findsAWineProcessWhoseMainThreadHasExited() {
        process(201, "tabtip.exe")
        process(202, "winedevice.exe", state = "S (sleeping)")
        process(203, "WowVoiceProxy.e")
        process(204, "wow-session-bri")

        assertEquals(listOf("201", "202", "203", "204"), leftovers())
        assertEquals(emptyList<String>(), running())
    }

    @Test
    fun leavesEverythingElseAlone() {
        process(MY_PID, "tabtip.exe")
        process(301, "tabtip.exe", uid = MY_UID + 1)
        process(302, "plugplay.exe", threads = 1)
        process(303, "logcat")
        process(304, "linker64")
        process(305, "reverytouch.dev")
        process(306, "erytouch:panvk")
        process(307, "linker64", cmdline = "linker64 libpulseaudio.so --system=false", state = "S (sleeping)")

        assertEquals(emptyList<String>(), leftovers())
        assertEquals(emptyList<String>(), running())
    }

    @Test
    fun listsARunningProcessOnceAndNotAsALeftover() {
        process(401, "services.exe", cmdline = "wine C:\\windows\\system32\\services.exe", state = "S (sleeping)")

        assertEquals(listOf("401"), running())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test
    fun recognisesOnlyNamesThatWereCutInsideTheExtension() {
        assertTrue(ProcessHelper.isWineProcessName("Wow-arm64.exe"))
        assertTrue(ProcessHelper.isWineProcessName("BlizzardErro.ex"))
        assertTrue(ProcessHelper.isWineProcessName("BlizzardErrors."))
        assertFalse(ProcessHelper.isWineProcessName("some.e"))
        assertFalse(ProcessHelper.isWineProcessName("executor"))
    }

    @Test
    fun aLeftoverThatSurvivesNeverStopsALaunch() {
        process(501, "plugplay.exe")

        val start = System.currentTimeMillis()
        hardKill()

        assertTrue(System.currentTimeMillis() - start < 3_000)
    }

    @Test
    fun aRunningProcessThatSurvivesStillStopsTheLaunch() {
        process(601, "Wow-arm64.exe", cmdline = "wine G:\\Wow-arm64.exe", state = "S (sleeping)")
        process(602, "tabtip.exe")

        val error = assertThrows(IllegalStateException::class.java) { hardKill() }
        assertTrue(error.message, error.message!!.endsWith(": 601"))
    }

    @Test
    fun aProcessThatIsNotOursOrNotWineIsNeverSignalled() {
        process(777, "other", cmdline = "other --execute", state = "S (sleeping)", uid = MY_UID + 1)
        process(778, "other", cmdline = "other --execute", state = "S (sleeping)")
        process(779, "logcat", cmdline = "logcat -v threadtime", state = "S (sleeping)")
        process(780, "erytouch:panvk", cmdline = "app.wowforeverytouch.dev:panvk", state = "S (sleeping)")
        process(781, "Wow-arm64.exe", cmdline = "wine G:\\Wow-arm64.exe", state = "S (sleeping)", uid = MY_UID + 1)
        process(MY_PID, "erytouch.dev", cmdline = "wine.exe", state = "S (sleeping)")

        assertEquals(emptyList<String>(), all())
    }

    @Test
    fun aStopEndsEveryWineProcessOfThisApp() {
        process(801, "services.exe", cmdline = "C:\\windows\\system32\\services.exe", state = "S (sleeping)")
        process(802, "wineserver", cmdline = "/data/imagefs/opt/wine/bin/wineserver", state = "S (sleeping)")
        process(803, "linker64", cmdline = "/system/bin/linker64 /data/imagefs/opt/wine/bin/wine explorer /desktop=shell", state = "S (sleeping)")
        process(804, "tabtip.exe")

        assertEquals(listOf("801", "802", "803", "804"), all())
    }

    @Test
    fun anotherAppsWineProcessNeverHoldsUpALaunch() {
        process(777, "Wow-arm64.exe", cmdline = "wine G:\\Wow-arm64.exe", state = "S (sleeping)", uid = MY_UID + 1)

        val start = System.nanoTime()
        hardKill()

        assertTrue(System.nanoTime() - start < 1_000_000_000)
    }

    private companion object {
        const val MY_UID = 10240
        const val MY_PID = 100
    }
}

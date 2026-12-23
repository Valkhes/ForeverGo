package app.gamenative.wow.install

import android.app.Application
import android.content.Context
import app.gamenative.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DownloadSpeedTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun speedIsMeasuredOverRecentSamples() {
        val meter = DownloadSpeed(windowMs = 3_000)
        assertNull(meter.add(0, 0))
        assertEquals(1_000_000L, meter.add(10_000_000, 10_000))
        meter.add(14_000_000, 12_000)
        // Only the last three seconds count: 16 MB - 10 MB over 3 s.
        assertEquals(2_000_000L, meter.add(16_000_000, 13_000))
    }

    @Test
    fun timeLeftFollowsTheSpeed() {
        assertEquals(30L, DownloadSpeed.secondsLeft(done = 40_000_000, total = 100_000_000, bytesPerSecond = 2_000_000))
        assertNull(DownloadSpeed.secondsLeft(done = 0, total = 100, bytesPerSecond = 0))
    }

    @Test
    fun textIsReadable() {
        assertEquals("8.4 MB/s", DownloadSpeed.speedText(8_400_000))
        assertEquals("640 KB/s", DownloadSpeed.speedText(640_000))
        assertEquals("about 45 s left", DownloadSpeed.timeLeftText(context, 45))
        assertEquals("about 3 min left", DownloadSpeed.timeLeftText(context, 170))
        assertEquals("about 1 h 5 min left", DownloadSpeed.timeLeftText(context, 3_900))
    }

    @Test
    fun progressTextIsReadable() {
        val p = InstallProgress(InstallProgress.Phase.DOWNLOADING, 48_000_000, 472_000_000, "Data/indices/abc.index")
        assertEquals("48 MB of 472 MB", p.sizeText(context))
        assertEquals("Archive indexes", p.stepText(context))
        assertEquals("Wow-arm64.exe", p.copy(currentFile = "_forever_/Wow-arm64.exe").stepText(context))
        assertEquals("25.4 GB of 67.2 GB", p.copy(doneBytes = 25_400_000_000, totalBytes = 67_200_000_000).sizeText(context))
        assertEquals("Game data · 1,200 of 61,000 files", p.copy(detail = InstallProgress.Step(R.string.fw_dl_data, 1_200, 61_000)).stepText(context))
    }

    @Test
    @Config(qualifiers = "de")
    fun aGermanPhoneReadsGerman() {
        val fresh = InstallProgress(InstallProgress.Phase.DOWNLOADING, 40_000_000, 100_000_000, "x", fetchedBytes = 40_000_000)
        assertEquals("40 MB von 100 MB", fresh.sizeText(context))
        assertEquals("noch etwa 30 s", DownloadSpeed.timeLeftText(context, 30))
        assertEquals("Zu wenig Speicher: 5 GB nötig, 2 GB frei", context.installError(InsufficientSpaceException(4_100_000_000, 2_900_000_000)))
    }

    @Test
    fun summaryOnlyPromisesWhatItKnows() {
        val fresh = InstallProgress(InstallProgress.Phase.DOWNLOADING, 40_000_000, 100_000_000, "x", fetchedBytes = 40_000_000)
        assertEquals("40 MB of 100 MB  ·  2.0 MB/s  ·  about 30 s left", DownloadSpeed.summary(context, fresh, 2_000_000))
        // A switch reuses most files: the speed is real, but there's no honest estimate of time left.
        val reusing = fresh.copy(doneBytes = 60_000_000, fetchedBytes = 5_000_000)
        assertEquals("60 MB of 100 MB  ·  2.0 MB/s", DownloadSpeed.summary(context, reusing, 2_000_000))
        assertEquals("60 MB of 100 MB  ·  checking files already here", DownloadSpeed.summary(context, reusing, 0))
        assertEquals("100 MB of 100 MB", DownloadSpeed.summary(context, fresh.copy(phase = InstallProgress.Phase.FINALIZING, doneBytes = 100_000_000), 2_000_000))
    }
}

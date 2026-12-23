package app.gamenative.wow.install

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.gamenative.R
import app.gamenative.wow.product.GameInstall
import app.gamenative.wow.product.InstallRegistry
import app.gamenative.wow.product.InstallScanner
import app.gamenative.wow.product.WowProduct
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GameTransferTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var base: File
    private lateinit var source: File
    private lateinit var destination: File
    private lateinit var before: Map<String, String>
    private val ledger by lazy { File(base, "ledger.txt") }
    private val transfer by lazy { GameTransfer(listOf(base), ledger) }

    @Before
    fun setUp() {
        // Inside the app's own data folder, which needs no file access.
        base = Files.createTempDirectory(context.dataDir.apply { mkdirs() }.toPath(), "transfer").toFile()
        source = File(base, "shared/WoW Forever")
        destination = File(base, "app/WoW Forever")
        destination.parentFile!!.mkdirs()
        write(".build.info", "Active!DEC:1|Version!STRING:0|Product!STRING:0\n1|1.60.1.1|wowf\n")
        write("Data/data/data.000", "x".repeat(3_000_000))
        write("Data/config/ab/abcd", "config")
        write("_forever_/WTF/Config.wtf", "SET portal \"EU\"")
        write("_forever_/Interface/AddOns/Details/Details.toc", "v1")
        File(source, "_forever_/Screenshots").mkdirs()
        before = contents(source)
        GameTransferController.update(TransferState.Idle)
    }

    @After
    fun tearDown() {
        GameTransferController.update(TransferState.Idle)
        GameData.deleteNoFollow(base.toPath())
    }

    private fun write(path: String, text: String) = File(source, path).run {
        parentFile!!.mkdirs()
        writeText(text)
    }

    private fun contents(root: File) = root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).path to it.readText() }

    private fun assertRefused(text: Int, to: File = destination, transfer: GameTransfer = this.transfer, from: File = source) =
        assertEquals(text, assertThrows(TransferException::class.java) { transfer.run(from, to, false) }.text)

    private fun assertNothingHappened() {
        assertEquals(before, contents(source))
        assertNoLeftovers()
        assertFalse(destination.exists())
    }

    private fun assertNoLeftovers() {
        val staging = listOf("app", "shared").flatMap { File(base, it).list().orEmpty().filter { name -> name.endsWith(GameTransfer.SUFFIX) } }
        assertEquals(emptyList<String>(), staging)
        assertEquals("", ledger.takeIf { it.exists() }?.readText().orEmpty())
    }

    @Test
    fun copiesEverythingAndLeavesTheSource() {
        File(source, "Data/data/data.000").setLastModified(1_700_000_000_000)
        destination.mkdirs()
        val seen = mutableListOf<InstallProgress>()

        transfer.run(source, destination, deleteSource = true, seen::add)

        assertEquals(before, contents(source))
        assertEquals(before, contents(destination))
        assertTrue(File(destination, "_forever_/Screenshots").isDirectory)
        assertEquals(1_700_000_000_000, File(destination, "Data/data/data.000").lastModified())
        assertNoLeftovers()
        assertEquals(seen.last().totalBytes, seen.last().doneBytes)
    }

    @Test
    fun copiesWhatChangesMeanwhile() {
        var changed = false
        val copied = transfer.run(source, destination, deleteSource = true, {
            // .build.info goes last, so everything else is already copied.
            if (!changed && it.currentFile == ".build.info") {
                changed = true
                write("_forever_/Interface/AddOns/Details/Details.toc", "version 2")
                write("_forever_/Interface/AddOns/New/New.toc", "new")
                GameData.deleteNoFollow(File(source, "Data/config").toPath())
            }
        })

        assertTrue(changed)
        assertEquals(contents(source), contents(destination))
        assertEquals("version 2", File(destination, "_forever_/Interface/AddOns/Details/Details.toc").readText())
        assertTrue(File(destination, "_forever_/Interface/AddOns/New/New.toc").isFile)
        assertFalse(File(destination, "Data/config").exists())
        assertTrue(transfer.deleteSource(source, destination, copied))
    }

    @Test
    fun givesUpWhenTheFilesKeepChanging() {
        var text = "v"
        assertEquals(
            R.string.fw_storage_error_changing,
            assertThrows(TransferException::class.java) {
                transfer.run(source, destination, false, { text += "!"; write("_forever_/WTF/Config.wtf", text) })
            }.text,
        )
        assertNoLeftovers()
        assertFalse(destination.exists())
    }

    @Test
    fun cancelStopsInTheMiddleOfAFile() {
        var bytes = 0L
        assertThrows(CancellationException::class.java) {
            transfer.run(source, destination, true, { if (it.currentFile == "Data/data/data.000") bytes = it.doneBytes }, { bytes > 0 })
        }
        assertTrue("$bytes", bytes < 3_000_000)
        assertNothingHappened()
    }

    @Test
    fun failureLeavesNothingBehind() {
        assertThrows(IOException::class.java) { transfer.run(source, destination, true, { throw IOException("disk full") }) }
        assertNothingHappened()
    }

    @Test
    fun aCopyThatDiffersIsNotUsed() {
        var damaged = false
        val thrown = assertThrows(TransferException::class.java) {
            transfer.run(source, destination, true, {
                if (!damaged && it.phase == InstallProgress.Phase.FINALIZING) {
                    damaged = true
                    val copying = destination.parentFile!!.listFiles()!!.single { file -> file.name.endsWith(GameTransfer.SUFFIX) }
                    RandomAccessFile(File(copying, "Data/data/data.000"), "rw").use { file ->
                        file.seek(2_500_000)
                        file.write(0)
                    }
                }
            })
        }
        assertTrue(damaged)
        assertEquals(R.string.fw_storage_error_incomplete, thrown.text)
        assertNothingHappened()
    }

    @Test
    fun bigFilesAreCheckedInBlocksFromStartToEnd() {
        val mb = 1024L * 1024
        assertEquals(emptyList<Long>(), GameTransfer.offsets(0))
        assertEquals(listOf(0L), GameTransfer.offsets(1))
        assertEquals(listOf(0, mb, 2 * mb), GameTransfer.offsets(3 * mb))
        assertEquals(64, GameTransfer.offsets(64 * mb).size)

        val big = GameTransfer.offsets(1024 * mb)
        assertEquals(8, big.toSet().size)
        assertEquals(0L, big.first())
        assertEquals(1023 * mb, big.last())
        assertEquals(1024 * mb, GameTransfer.offsets(1024 * mb + 1).last())
    }

    @Test
    fun aLeftoverOnAMissingCardStaysOnTheLedger() {
        val leftover = File(base, "gone/Game.12345678.copying")
        ledger.writeText("${leftover.path}\n")

        GameTransfer.removeLeftovers(ledger)
        assertEquals("${leftover.path}\n", ledger.readText())

        leftover.mkdirs()
        File(leftover, "data.000").writeText("x")
        GameTransfer.removeLeftovers(ledger)
        assertFalse(leftover.exists())
        assertEquals("", ledger.readText())
    }

    @Test
    fun aLostSourceNeverCountsAsACompleteCopy() {
        assertThrows(Exception::class.java) {
            transfer.run(source, destination, true, { if (it.currentFile == ".build.info" && source.exists()) GameData.deleteNoFollow(source.toPath()) })
        }
        assertNoLeftovers()
        assertFalse(destination.exists())
    }

    @Test
    fun refusesUnsafePlaces() {
        assertRefused(R.string.fw_storage_error_nested, File(source, "Data/WoW Forever"))
        assertRefused(R.string.fw_storage_error_nested, source.parentFile!!)
        assertRefused(R.string.fw_storage_error_nested, source)
        assertRefused(R.string.fw_storage_error_root, transfer = GameTransfer(listOf(source), ledger))
        assertRefused(R.string.fw_storage_error_not_a_game, from = File(source, "Data"))
        File(destination, "photo.jpg").run { parentFile!!.mkdirs(); writeText("mine") }
        assertRefused(R.string.fw_storage_error_taken)
        assertEquals("mine", File(destination, "photo.jpg").readText())
        assertEquals(before, contents(source))
    }

    @Test
    fun refusesWhenSpaceIsShort() {
        val size = GameTransfer.sizeOf(source)
        assertThrows(InsufficientSpaceException::class.java) { GameTransfer(listOf(base), ledger) { size }.run(source, destination, false) }
        assertNothingHappened()
        // Some storage can't tell and answers 0.
        GameTransfer(listOf(base), ledger) { 0 }.run(source, destination, false)
        assertEquals(before, contents(destination))
    }

    @Test
    fun linksAreNotFollowed() {
        val outside = File(base, "outside").apply { mkdirs() }
        File(outside, "photo.jpg").writeText("mine")
        Files.createSymbolicLink(File(source, "Data/link").toPath(), outside.toPath())

        val copied = transfer.run(source, destination, true)

        assertEquals(before, contents(destination))
        assertFalse(transfer.deleteSource(source, destination, copied))
        assertTrue(source.exists())
        GameTransfer.discard(source, ledger)
        assertEquals("mine", File(outside, "photo.jpg").readText())
    }

    @Test
    fun keepsTheSourceWhenTheCopyIsIncompleteOrOutdated() {
        val copied = transfer.run(source, destination, true)
        val toc = File(destination, "_forever_/Interface/AddOns/Details/Details.toc")
        toc.delete()
        assertFalse(transfer.deleteSource(source, destination, copied))
        toc.writeText("v1")
        assertFalse(transfer.deleteSource(source, source, copied))
        assertFalse(GameTransfer(listOf(source), ledger).deleteSource(source, destination, copied))
        write("_forever_/WTF/Config.wtf", "changed after the copy")
        assertFalse(transfer.deleteSource(source, destination, copied))
        assertTrue(File(source, ".build.info").isFile)
    }

    @Test
    fun foldersNamedLikeALeftoverAreNotTouched() {
        val backup = File(base, "app/WoW Forever.copying/photo.jpg").apply { parentFile!!.mkdirs(); writeText("mine") }
        val sourceBackup = File(base, "shared/WoW Forever.copying/photo.jpg").apply { parentFile!!.mkdirs(); writeText("mine") }

        // Viewing Storage, a copy and discarding the source.
        GameTransfer.removeLeftovers(ledger)
        val copied = transfer.run(source, destination, true)
        assertTrue(transfer.deleteSource(source, destination, copied))
        GameTransfer.removeLeftovers(ledger)

        assertEquals("mine", backup.readText())
        assertEquals("mine", sourceBackup.readText())
        assertFalse(source.exists())
        assertEquals("", ledger.readText())
    }

    @Test
    fun onlyRecordedLeftoversOfAnEarlierRunAreRemoved() {
        val stale = File(base, "app/WoW Forever.0badf00d.copying").apply { mkdirs(); File(this, "data.000").writeText("x") }
        ledger.writeText("${stale.path}\n")
        var swept = false

        // A copy in progress is never swept away by a Storage view meanwhile.
        transfer.run(source, destination, false, {
            if (!swept) GameTransfer.removeLeftovers(ledger)
            swept = true
        })

        assertFalse(stale.exists())
        assertEquals(before, contents(destination))
        assertNoLeftovers()
    }

    @Test
    fun aLeftLoginFileIsNeverCopied() {
        write("_forever_/login.txt", "player@example.com\nsecret\n")

        val copied = transfer.run(source, destination, true)

        assertFalse(File(destination, "_forever_/login.txt").exists())
        assertEquals(before, contents(destination))
        assertTrue(transfer.deleteSource(source, destination, copied))
    }

    @Test
    fun partialCopiesAreNotFoundAsGames() {
        source.renameTo(File(base, "shared/WoW Forever.0badf00d.copying"))
        assertTrue(InstallScanner.scan(listOf(base)).isEmpty())
    }

    private fun runService(deleteSource: Boolean): TransferState {
        val intent = Intent(context, GameTransferService::class.java)
            .setAction(GameTransferService.ACTION_START)
            .putExtra(GameTransferService.EXTRA_SOURCE, source.path)
            .putExtra(GameTransferService.EXTRA_DESTINATION, destination.path)
            .putExtra(GameTransferService.EXTRA_DELETE_SOURCE, deleteSource)
        InstallRegistry(context).add(GameInstall(source.path, WowProduct.FOREVER, "1.60.1.1"))
        GameTransferController.update(TransferState.Running(destination))
        Robolectric.buildService(GameTransferService::class.java, intent).create().startCommand(0, 1)
        repeat(200) { if (GameTransferController.isRunning) Thread.sleep(50) }
        return GameTransferController.state.value
    }

    @Test
    fun serviceSwitchesToTheCopyOnce() {
        val done = runService(deleteSource = false) as TransferState.Done
        assertEquals(destination.path, InstallRegistry(context).active()?.root)
        assertEquals(listOf(source.path, destination.path), InstallRegistry(context).all().map { it.root })
        assertEquals(before, contents(source))
        assertTrue(GameTransferController.claim(done))
        assertFalse(GameTransferController.claim(done))
        assertFalse(GameTransferController.claim(GameTransferController.state.value as TransferState.Done))
    }

    @Test
    fun serviceDeletesTheOldCopyAfterTheSwitch() {
        val done = runService(deleteSource = true) as TransferState.Done
        assertNull(done.oldCopy)
        assertFalse(source.exists())
        assertEquals(before, contents(destination))
        assertEquals(listOf(destination.path), InstallRegistry(context).all().map { it.root })
    }

    @Test
    fun serviceKeepsEverythingWhenRefused() {
        File(destination, "photo.jpg").run { parentFile!!.mkdirs(); writeText("mine") }
        assertTrue(runService(deleteSource = true) is TransferState.Failed)
        assertEquals(source.path, InstallRegistry(context).active()?.root)
        assertEquals(before, contents(source))
    }
}

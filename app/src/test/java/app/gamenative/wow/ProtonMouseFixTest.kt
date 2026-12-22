package app.gamenative.wow

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProtonMouseFixTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun driver(size: Long, call: Int) = File(folder.root, ProtonMouseFix.DRIVER).apply {
        parentFile!!.mkdirs()
        RandomAccessFile(this, "rw").use {
            it.setLength(size)
            it.seek(ProtonMouseFix.OFFSET)
            it.writeInt(call)
        }
    }

    @Test
    fun `only the call after the warp changes, once`() {
        val driver = driver(ProtonMouseFix.SIZE, ProtonMouseFix.SHOW_CURSOR)
        val before = driver.readBytes()

        assertTrue(ProtonMouseFix.apply(folder.root))
        val fixed = driver.readBytes()
        val at = ProtonMouseFix.OFFSET.toInt()
        assertEquals((at until at + 4).toList(), before.indices.filter { before[it] != fixed[it] })
        // bl from 0x40558 (0x4000 above its place in the file) to XNoOp@plt at 0x66c80, little endian.
        val word = (0..3).fold(0) { word, i -> word or ((fixed[at + i].toInt() and 0xff) shl (8 * i)) }
        assertEquals(0x94000000.toInt() or ((0x66c80 - 0x40558) shr 2), word)

        assertTrue(ProtonMouseFix.apply(folder.root))
        assertArrayEquals(fixed, driver.readBytes())
    }

    @Test
    fun `another build of the driver stays as it is`() {
        listOf(ProtonMouseFix.SIZE + 4 to ProtonMouseFix.SHOW_CURSOR, ProtonMouseFix.SIZE to 0x1234).forEach { (size, call) ->
            val driver = driver(size, call)
            val before = driver.readBytes()

            assertFalse(ProtonMouseFix.apply(folder.root))
            assertArrayEquals(before, driver.readBytes())
        }
    }

    @Test
    fun `a missing driver is no crash`() = assertFalse(ProtonMouseFix.apply(folder.root))
}

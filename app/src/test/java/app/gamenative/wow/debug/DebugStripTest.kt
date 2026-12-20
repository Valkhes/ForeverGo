package app.gamenative.wow.debug

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugStripTest {
    private class Frame(val number: Int, val start: Int, val text: String, val cells: IntArray)

    /** debug_spec.lua checks the addon against the same frames. */
    private val fixture = listOf("src/test/lua/debug_strip_fixture.txt", "app/src/test/lua/debug_strip_fixture.txt").map(::File).first { it.exists() }
        .readLines().filter { !it.startsWith("#") }.map { line ->
            val (number, start, hex, cells) = line.split(' ')
            Frame(number.toInt(), start.toInt(), hex.chunked(2).map { it.toInt(16).toChar() }.joinToString(""), IntArray(cells.length) { cells[it] - '0' })
        }

    private fun bytes(frame: Frame) = IntArray(DebugStrip.BYTES).also { DebugStrip.unpack(frame.cells, DebugStrip.BYTES, false, it) }

    private fun picture(cells: IntArray, width: Int, height: Int, stride: Int, blueFirst: Boolean): ByteBuffer {
        val out = ByteBuffer.allocateDirect(stride * height * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in cells.indices) for (y in 0 until 4) for (x in 0 until 4) {
            val row = height - 5 - 4 * (i / 160) - y - 1
            val at = (row * stride + 4 * (i % 160) + x) * 4
            // Not pure: scaling and colour settings leave some light in an off channel.
            fun channel(bit: Int) = (if (cells[i] shr bit and 1 == 1) 220 else 30).toByte()
            out.put(at, channel(if (blueFirst) 0 else 2)).put(at + 1, channel(1)).put(at + 2, channel(if (blueFirst) 2 else 0))
        }
        return out
    }

    @Test fun readsTheFixtureFromAPicture() {
        DebugStrip.reset()
        for (blueFirst in listOf(false, true)) for (frame in fixture) {
            val read = DebugStrip.read(picture(frame.cells, 1280, 720, 1344, blueFirst), 1344, 1280, 720)
            assertEquals(bytes(frame).toList(), read?.toList())
            assertEquals(blueFirst, DebugStrip.swapped)
        }
    }

    @Test fun aDamagedFrameOrNoStripIsNothing() {
        val cells = fixture[0].cells.copyOf().also { it[200] = it[200] xor 2 }
        assertNull(DebugStrip.read(picture(cells, 1280, 720, 1280, false), 1280, 1280, 720))
        assertNull(DebugStrip.read(ByteBuffer.allocateDirect(1280 * 720 * 4), 1280, 1280, 720))
        assertNull("a picture narrower than the strip", DebugStrip.read(ByteBuffer.allocateDirect(320 * 200 * 4), 320, 320, 200))
    }

    @Test fun framesBecomeLinesOnTheAppsClock() {
        val lines = ArrayList<DebugStrip.Line>()
        val stream = DebugStrip.Stream(lines::add)
        fixture.dropLast(1).forEachIndexed { i, frame -> stream.add(bytes(frame), 90_000L + i) }
        assertEquals(3, lines.size)
        assertEquals("state: world entered (login), zone Sample, map 1, instance none , difficulty 0", lines[0].text)
        // The game's clock said 1500 when the app's said 90000.
        assertEquals(listOf(90_000L, 90_010L, 90_020L), lines.map { it.boot })
        assertEquals(DebugLevel.ERROR, lines[1].level)
        assertTrue(lines[2].text.startsWith("input: LeftButton"))
    }

    @Test fun aPhoneOnForWeeksKeepsItsClock() {
        val lines = ArrayList<DebugStrip.Line>()
        val frame = IntArray(DebugStrip.BYTES).also { it[3] = 1 }
        "~2195256758\n2195256768 state I late\n? log E no clock\n".forEachIndexed { i, c -> frame[DebugStrip.HEADER + i] = c.code }
        DebugStrip.Stream(lines::add).add(frame, 2_195_256_800)
        assertEquals(listOf(2_195_256_810L, null), lines.map { it.boot })
        assertEquals(listOf("state: late", "log: no clock"), lines.map { it.text })
    }

    @Test fun aMissedFrameIsWrittenDownAndReadingGoesOn() {
        val lines = ArrayList<DebugStrip.Line>()
        val stream = DebugStrip.Stream(lines::add)
        val (first, second) = fixture
        stream.add(bytes(first), 90_000)
        stream.add(bytes(second).also { it[3] = 3 }, 90_010)
        assertTrue(lines.toString(), lines.any { it.text.startsWith("gap: 1 frames") })
        assertTrue("no half line is read as a whole one", lines.filter { !it.text.startsWith("gap") }.map { it.text.substringBefore(":") } == listOf("state", "input"))
    }
}

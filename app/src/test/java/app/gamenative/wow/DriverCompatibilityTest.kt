package app.gamenative.wow

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The headers of a shared library with one loadable segment. */
internal fun fakeLibrary(machine: Int = 183, alignment: Long = 16384, elfClass: Int = 2): ByteArray =
    ByteBuffer.allocate(64 + 56).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0, 0x464C457F)
        put(4, elfClass.toByte())
        put(5, 1.toByte())
        putShort(16, 3.toShort())
        putShort(18, machine.toShort())
        putLong(32, 64L)
        putShort(54, 56.toShort())
        putShort(56, 1.toShort())
        putInt(64, 1)
        putLong(64 + 48, alignment)
    }.array()

class DriverCompatibilityTest {
    @get:Rule val temp = TemporaryFolder()

    private val phone = DriverDevice(api = 35, pageSize = 4096)
    private val largePages = phone.copy(pageSize = 16384)

    private fun problem(bytes: ByteArray, device: DriverDevice = phone, minApi: Int = 0): DriverProblem? {
        val library = File(temp.root, "driver.so").apply { writeBytes(bytes) }
        return driverProblem(library, minApi, device)
    }

    @Test fun acceptsArm64LibrariesAlignedToTheDevicePages() {
        assertNull(problem(fakeLibrary()))
        assertNull(problem(fakeLibrary(), largePages))
        assertNull(problem(fakeLibrary(alignment = 4096)))
        assertEquals(DriverProblem.PAGE_SIZE, problem(fakeLibrary(alignment = 4096), largePages))
    }

    @Test fun refusesOtherArchitectures() {
        assertEquals(DriverProblem.ARCHITECTURE, problem(fakeLibrary(machine = 62)))
        assertEquals(DriverProblem.ARCHITECTURE, problem(fakeLibrary(machine = 40, elfClass = 1)))
    }

    @Test fun refusesMissingTruncatedAndUnrelatedFiles() {
        assertEquals(DriverProblem.NOT_A_LIBRARY, driverProblem(File(temp.root, "missing.so"), 0, phone))
        listOf("elf".toByteArray(), ByteArray(200), fakeLibrary().copyOf(90)).forEach {
            assertEquals(DriverProblem.NOT_A_LIBRARY, problem(it))
        }
    }

    @Test fun checksTheMinimumAndroidVersion() {
        assertNull(problem(fakeLibrary(), minApi = 35))
        assertEquals(DriverProblem.MIN_API, problem(fakeLibrary(), minApi = 36))
    }

    @Test fun unknownDeviceFactsDoNotBlockADriver() {
        val unknown = DriverDevice(api = 0, pageSize = 0)
        assertNull(problem(fakeLibrary(alignment = 4096), unknown, minApi = 36))
    }
}

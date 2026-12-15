package app.gamenative.wow

import android.os.Build
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What a driver library has to fit. 0 means unknown, which skips that check. */
internal data class DriverDevice(val api: Int, val pageSize: Long) {
    companion object {
        fun current() = DriverDevice(
            Build.VERSION.SDK_INT,
            runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(0L).takeIf { it >= 4096 } ?: 0L,
        )
    }
}

internal enum class DriverProblem { MIN_API, NOT_A_LIBRARY, ARCHITECTURE, PAGE_SIZE }

private const val ELF_MAGIC = 0x464C457F
private const val ELF_HEADER = 64
private const val PROGRAM_HEADER = 56

/** Keeps the table under 64 KB. Real libraries have about ten entries. */
private const val MAX_PROGRAM_HEADERS = 65536 / PROGRAM_HEADER
private const val SHARED_OBJECT = 3
private const val AARCH64 = 183
private const val LOAD_SEGMENT = 1

/** Why [library] can't load on [device], or null. Only reads the ELF headers, so Settings can call it for each driver. */
internal fun driverProblem(library: File, minApi: Int, device: DriverDevice): DriverProblem? {
    if (device.api in 1 until minApi) return DriverProblem.MIN_API
    return runCatching { RandomAccessFile(library, "r").use { elfProblem(it, device.pageSize) } }
        .getOrDefault(DriverProblem.NOT_A_LIBRARY)
}

private fun elfProblem(file: RandomAccessFile, pageSize: Long): DriverProblem? {
    val header = file.block(0, ELF_HEADER)
    if (header.getInt(0) != ELF_MAGIC) return DriverProblem.NOT_A_LIBRARY
    val is64BitLittleEndian = header.get(4).toInt() == 2 && header.get(5).toInt() == 1
    if (!is64BitLittleEndian || header.getShort(18).toInt() != AARCH64) return DriverProblem.ARCHITECTURE
    val count = header.getShort(56).toInt() and 0xFFFF
    if (header.getShort(16).toInt() != SHARED_OBJECT || header.getShort(54).toInt() != PROGRAM_HEADER ||
        count !in 1..MAX_PROGRAM_HEADERS) return DriverProblem.NOT_A_LIBRARY

    val length = file.length()
    val tableOffset = header.getLong(32)
    val tableSize = count * PROGRAM_HEADER
    if (!fits(tableOffset, tableSize.toLong(), length)) return DriverProblem.NOT_A_LIBRARY
    val table = file.block(tableOffset, tableSize)
    val segments = (0 until tableSize step PROGRAM_HEADER).filter { table.getInt(it) == LOAD_SEGMENT }
    return when {
        segments.isEmpty() -> DriverProblem.NOT_A_LIBRARY
        // A truncated file keeps its headers but no longer holds everything they point at.
        segments.any { !fits(table.getLong(it + 8), table.getLong(it + 32), length) } -> DriverProblem.NOT_A_LIBRARY
        // Android's linker refuses a library aligned to less than the device's memory page.
        pageSize > 0 && segments.any { table.getLong(it + 48) < pageSize } -> DriverProblem.PAGE_SIZE
        else -> null
    }
}

/** Whether [size] bytes at [offset] lie inside a file of [length] bytes. The values come from the file, so never add them. */
private fun fits(offset: Long, size: Long, length: Long) = offset >= 0 && size >= 0 && size <= length - offset

private fun RandomAccessFile.block(offset: Long, size: Int): ByteBuffer {
    val bytes = ByteArray(size)
    seek(offset)
    readFully(bytes)
    return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
}

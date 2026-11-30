package de.lennart.embyfuse.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reader for Roku-style BIF trick-play files: header, (timestamp, offset) index, then JPEG frames. */
class BifIndex private constructor(
    private val raf: RandomAccessFile,
    private val times: LongArray,
    private val offsets: IntArray,
) {
    val count get() = times.size
    var lastError: String? = null

    /** Index of the frame shown at [ms]. */
    fun indexAt(ms: Long): Int {
        var lo = 0
        var hi = times.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (times[mid] <= ms) lo = mid else hi = mid - 1
        }
        return lo
    }

    @Synchronized
    fun frame(index: Int): Bitmap? {
        if (index !in 0 until count) { lastError = "Index $index/$count"; return null }
        val start = offsets[index]
        val len = offsets[index + 1] - start
        if (len <= 0 || len > 4_000_000) { lastError = "Frame $index: Länge $len"; return null }
        return try {
            val buf = ByteArray(len)
            raf.seek(start.toLong())
            raf.readFully(buf)
            BitmapFactory.decodeByteArray(buf, 0, len, thumbOptions).also { if (it == null) lastError = "Frame $index nicht dekodierbar ($len B)" }
        } catch (e: Throwable) {
            lastError = "Frame $index: ${e.message}"; null
        }
    }

    fun close() = runCatching { raf.close() }

    private val thumbOptions = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }

    companion object {
        private val MAGIC = byteArrayOf(0x89.toByte(), 0x42, 0x49, 0x46, 0x0D, 0x0A, 0x1A, 0x0A)

        fun open(file: File): BifIndex? = runCatching {
            val raf = RandomAccessFile(file, "r")
            val head = ByteArray(64)
            raf.readFully(head)
            if (!head.copyOfRange(0, 8).contentEquals(MAGIC)) { raf.close(); return null }
            val h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            val n = h.getInt(12)
            val mult = h.getInt(16).let { if (it <= 0) 1000 else it }
            if (n <= 0 || n > 200_000) { raf.close(); return null }
            val len = raf.length()
            // Some writers omit the terminating index entry, so read what exists and fall back to the file end.
            val entries = minOf(n + 1L, (len - 64) / 8).toInt()
            if (entries < n) { raf.close(); return null }
            val table = ByteArray(entries * 8)
            raf.readFully(table)
            val t = ByteBuffer.wrap(table).order(ByteOrder.LITTLE_ENDIAN)
            val times = LongArray(n) { (t.getInt(it * 8).toLong() and 0xFFFFFFFFL) * mult }
            val offsets = IntArray(n + 1) { if (it < entries) t.getInt(it * 8 + 4) else len.toInt() }
            if (offsets[n] <= 0 || offsets[n].toLong() > len) offsets[n] = len.toInt()
            val sane = offsets.all { it.toLong() in 0..len } && offsets.asList().zipWithNext().all { (a, b) -> b >= a }
            if (!sane) { raf.close(); return null }
            BifIndex(raf, times, offsets)
        }.getOrNull()
    }
}

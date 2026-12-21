package dev.voidfemme.hone.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Text files that may be gzipped. Reading takes either form (gzip starts with two bytes no
 * text file does), so the file keeps its name and turning compression off loses nothing.
 */
object Packed {
    fun isGzip(f: File): Boolean = f.inputStream().use { it.read() == 0x1f && it.read() == 0x8b }

    /** The file's bytes as text would have them, unzipped if need be. */
    fun bytes(f: File): ByteArray {
        val raw = f.readBytes()
        if (raw.size < 2 || raw[0] != 0x1f.toByte() || raw[1] != 0x8b.toByte()) return raw
        return GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() }
    }

    fun read(f: File): String = String(bytes(f), Charsets.UTF_8)

    /** The first [n] bytes of the text. */
    fun head(f: File, n: Int): String {
        val gz = isGzip(f)
        f.inputStream().use { raw ->
            val s = if (gz) GZIPInputStream(raw) else raw
            val b = ByteArray(n)
            var have = 0
            while (have < n) { val r = s.read(b, have, n - have); if (r < 0) break; have += r }
            return String(b, 0, have, Charsets.UTF_8)
        }
    }

    private fun gzip(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(b.size / 4 + 64)
        object : GZIPOutputStream(out) { init { def.setLevel(Deflater.BEST_SPEED + 3) } }.use { it.write(b) }
        return out.toByteArray()
    }

    private fun replace(f: File, data: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(data)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    fun write(f: File, text: String, compress: Boolean) {
        val b = text.toByteArray(Charsets.UTF_8)
        replace(f, if (compress) gzip(b) else b)
    }

    /**
     * Rewrites [f] zipped or plain, if it isn't already, keeping its time. The new bytes are
     * checked to read back exactly before they replace the old. True if it changed.
     */
    fun convert(f: File, compress: Boolean): Boolean {
        if (!f.isFile || isGzip(f) == compress) return false
        val plain = bytes(f)
        val data = if (compress) gzip(plain) else plain
        if (compress && !GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }.contentEquals(plain)) return false
        val stamp = f.lastModified()
        replace(f, data)
        f.setLastModified(stamp)
        return true
    }
}

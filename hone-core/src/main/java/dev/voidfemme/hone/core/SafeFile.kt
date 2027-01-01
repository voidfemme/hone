package dev.voidfemme.hone.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Files replaced whole or not at all. The new one is written beside the old under a name no
 * other writer uses, is really on the disk before it takes the old one's name, and the old one
 * is never deleted to make room: whatever stops a save partway (a crash, a full disk, an empty
 * battery), the file is either as it was or as it was going to be.
 */
object SafeFile {
    private val made = AtomicLong()

    fun write(f: File, text: String) = write(f, text.toByteArray(Charsets.UTF_8))
    fun write(f: File, data: ByteArray) = write(f) { it.write(data) }
    fun copy(from: File, to: File) = from.inputStream().use { copy(it, to) }
    fun copy(from: InputStream, to: File) = write(to) { from.copyTo(it, 1 shl 16) }

    /** What [fill] writes becomes [f]. Throws, leaving [f] as it was, if any of it fails. */
    fun write(f: File, fill: (OutputStream) -> Unit) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.${System.nanoTime()}-${made.incrementAndGet()}$PART")
        try {
            // without the sync the new name can reach the disk before the bytes do, and a battery
            // that dies in between leaves an empty file where the page was
            FileOutputStream(tmp).use { o -> fill(o); o.flush(); o.fd.sync() }
            if (!tmp.renameTo(f)) throw IOException("${f.name} couldn't be replaced")
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
    }

    /** Clears out what writes that never finished left in [dir]: only old ones, as another may be under way. */
    fun sweep(dir: File, now: Long = System.currentTimeMillis()) {
        dir.listFiles { f -> f.isFile && (f.name.endsWith(PART) || f.name.endsWith(".tmp")) && now - f.lastModified() > 3_600_000L }?.forEach { it.delete() }
    }

    private const val PART = ".part"
}

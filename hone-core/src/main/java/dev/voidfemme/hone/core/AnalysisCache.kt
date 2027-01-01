package dev.voidfemme.hone.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Results of slow handwriting analysis (averaged letter forms, word averages, alignments,
 * whole-word centres), kept so they're worked out once instead of on every start or open.
 *
 * Every entry is filed under a key made from *everything the result depends on*: the samples'
 * points, the text, the settings, and a format number per kind (see [Hasher]). Change any of
 * that and the key changes, so an entry can never be stale: there's nothing to invalidate,
 * old entries just stop being asked for and age out. Hashing uses SHA-256 (128 bits kept),
 * so two different inputs sharing a key won't happen in practice.
 *
 * Two tiers:
 *  - memory: the decoded results, least recently used dropped first once their estimated
 *    size passes [ramBytes] (0 keeps nothing in memory);
 *  - disk: one small file per entry under [dir], least recently used deleted first once the
 *    folder passes [diskBytes] (0, or no [dir], keeps nothing on disk).
 *
 * With [enabled] off every lookup just computes, which is how results are proven the same
 * with and without the cache. Thread-safe; the slow work runs outside the lock.
 */
class AnalysisCache(
    private val dir: File?,
    ramBytes: Long = 8L shl 20,
    diskBytes: Long = 48L shl 20,
) {
    @Volatile var enabled = true
    @Volatile var ramBytes: Long = ramBytes
        set(v) { field = maxOf(0, v); synchronized(lock) { trimRam() } }
    @Volatile var diskBytes: Long = diskBytes
        set(v) { field = maxOf(0, v); synchronized(lock) { trimDisk() } }

    /** How one kind of result is written and read back. Must round-trip exactly (doubles as raw bits). */
    interface Codec<T> {
        fun write(v: T, out: DataOutputStream)
        fun read(inp: DataInputStream): T
    }

    private class Entry(val value: Any?, val bytes: Int)

    private val lock = Any()
    private val ram = LinkedHashMap<String, Entry>(64, 0.75f, true)
    private var ramUsed = 0L
    private var diskUsed = -1L   // -1: not counted yet

    // ---- counts, for the timing log and the report ----
    var ramHits = 0L; private set
    var diskHits = 0L; private set
    var misses = 0L; private set
    val ramUsedBytes: Long get() = synchronized(lock) { ramUsed }
    val ramEntries: Int get() = synchronized(lock) { ram.size }
    /** Storage in use, counted in whole 4 KB blocks (what the files really take). */
    val diskUsedBytes: Long get() = synchronized(lock) { countDisk(); diskUsed }

    /**
     * The result filed under [key] ([Hasher.key]), or [compute]'s, which is then kept.
     * A disk entry that can't be read back (cut short, old format) is deleted and computed again.
     */
    fun <T> get(key: String, codec: Codec<T>, compute: () -> T): T {
        if (!enabled) return compute()
        synchronized(lock) {
            ram[key]?.let { ramHits++; @Suppress("UNCHECKED_CAST") return it.value as T }
        }
        val f = fileOf(key)
        if (f != null && f.isFile) {
            val v = runCatching {
                val bytes = f.readBytes()
                val inp = DataInputStream(ByteArrayInputStream(bytes))
                require(inp.readInt() == MAGIC)
                val r = codec.read(inp)
                require(inp.available() == 0)
                r to bytes.size
            }.getOrNull()
            if (v != null) {
                f.setLastModified(System.currentTimeMillis())   // used: last to be deleted
                synchronized(lock) { diskHits++; remember(key, v.first, v.second) }
                return v.first
            }
            synchronized(lock) { if (diskUsed >= 0) diskUsed -= onDisk(f.length()) }
            f.delete()
        }
        val v = compute()
        val bytes = ByteArrayOutputStream().also { b -> DataOutputStream(b).use { o -> o.writeInt(MAGIC); codec.write(v, o) } }.toByteArray()
        synchronized(lock) {
            misses++
            remember(key, v, bytes.size)
            if (f != null && diskBytes > 0) {
                runCatching {
                    f.parentFile?.mkdirs()
                    countDisk()   // before this one is there, or it is counted twice
                    val tmp = File(f.parentFile, f.name + ".tmp")
                    tmp.writeBytes(bytes)
                    if (!tmp.renameTo(f)) { tmp.delete(); return@runCatching }
                    diskUsed += onDisk(bytes.size.toLong())
                    trimDisk()
                }
            }
        }
        return v
    }

    /** Whether [key] is kept (in memory or on disk), without reading it. */
    fun has(key: String): Boolean {
        if (!enabled) return false
        synchronized(lock) { if (ram.containsKey(key)) return true }
        return fileOf(key)?.isFile == true
    }

    /** Forgets every entry of one kind (the part of a key before the '-'), or everything. */
    fun clear(kind: String? = null) {
        synchronized(lock) {
            val it = ram.entries.iterator()
            while (it.hasNext()) { val e = it.next(); if (kind == null || e.key.startsWith("$kind-")) { ramUsed -= e.value.bytes; it.remove() } }
            dir?.listFiles()?.forEach { f -> if (kind == null || f.name.startsWith("$kind-")) f.delete() }
            diskUsed = -1
        }
    }

    // ---- inside the lock ----

    /** Estimated heap for a decoded result: about 2.5 times its encoded size (boxed points, lists; measured on real word averages). */
    private fun remember(key: String, v: Any?, encoded: Int) {
        if (ramBytes <= 0) return
        val size = encoded * 5 / 2 + 64
        ram.put(key, Entry(v, size))?.let { ramUsed -= it.bytes }
        ramUsed += size
        trimRam()
    }

    private fun trimRam() {
        val it = ram.entries.iterator()
        while (ramUsed > ramBytes && it.hasNext()) { ramUsed -= it.next().value.bytes; it.remove() }
    }

    private fun countDisk() {
        if (diskUsed >= 0) return
        diskUsed = dir?.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sumOf { onDisk(it.length()) } ?: 0L
    }

    private fun trimDisk() {
        val d = dir ?: return
        countDisk()
        if (diskUsed <= diskBytes) return
        // oldest used first, down to 90% so this doesn't run on every write
        val files = d.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        for (f in files) {
            if (diskUsed <= diskBytes * 9 / 10) break
            diskUsed -= onDisk(f.length())
            f.delete()
        }
    }

    private fun fileOf(key: String): File? = dir?.let { File(it, key) }

    /** Storage a file really takes: whole 4 KB blocks, so many small entries are counted honestly. */
    private fun onDisk(len: Long) = (len + 4095) / 4096 * 4096

    /**
     * Builds a key from the inputs, fed in a fixed order. Doubles go in as raw bits, so
     * 0.1 + 0.2 and 0.3 are different inputs, as they would be to the computation.
     */
    class Hasher(kind: String, format: Int) {
        private val kind = kind
        private val md = MessageDigest.getInstance("SHA-256")
        private val buf = java.nio.ByteBuffer.allocate(8)

        init { str(kind); int(format) }

        fun int(v: Int) = apply { buf.clear(); buf.putInt(v); md.update(buf.array(), 0, 4) }
        fun long(v: Long) = apply { buf.clear(); buf.putLong(v); md.update(buf.array(), 0, 8) }
        fun double(v: Double) = long(java.lang.Double.doubleToRawLongBits(v))
        fun float(v: Float) = int(java.lang.Float.floatToRawIntBits(v))
        fun bool(v: Boolean) = int(if (v) 1 else 0)
        fun str(s: String) = apply { val b = s.toByteArray(Charsets.UTF_8); int(b.size); md.update(b) }
        fun bytes(b: ByteArray) = apply { int(b.size); md.update(b) }
        fun vecs(p: List<Vec>) = apply { int(p.size); for (v in p) { double(v.x); double(v.y) } }
        fun paths(ps: List<List<Vec>>) = apply { int(ps.size); for (p in ps) vecs(p) }

        /** The finished key: the kind, then 128 bits of the hash in hex. Safe as a file name. */
        fun key(): String {
            val h = md.digest()
            val sb = StringBuilder(kind.length + 33).append(kind).append('-')
            for (i in 0 until 16) { val b = h[i].toInt() and 0xff; sb.append(HEX[b shr 4]).append(HEX[b and 15]) }
            return sb.toString()
        }

        /** The raw hash so far (for signatures folded into other keys). */
        fun digest(): ByteArray = md.digest()
    }

    companion object {
        private const val MAGIC = 0x484e4331   // "HNC1"
        private val HEX = "0123456789abcdef".toCharArray()

        fun writeVecs(o: DataOutputStream, p: List<Vec>) { o.writeInt(p.size); for (v in p) { o.writeDouble(v.x); o.writeDouble(v.y) } }
        fun readVecs(i: DataInputStream): List<Vec> { val n = i.readInt(); require(n in 0..1_000_000); return List(n) { Vec(i.readDouble(), i.readDouble()) } }
        fun writePaths(o: DataOutputStream, ps: List<List<Vec>>) { o.writeInt(ps.size); for (p in ps) writeVecs(o, p) }
        fun readPaths(i: DataInputStream): List<List<Vec>> { val n = i.readInt(); require(n in 0..100_000); return List(n) { readVecs(i) } }
    }
}

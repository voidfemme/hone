package dev.voidfemme.hone

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Everything this Hone holds, in one zip: documents with their checkpoints and pictures, deleted
 * ones still kept, letters, words and what was learned, the map, paper sizes, the theme and the
 * settings. [BringIn] reads it back, in this Hone or another. What goes in is what [BringIn.wanted]
 * takes out, so the two can't come to differ.
 */
object Backup {
    /** The file that says a copy was made here, and so holds this Hone's own settings. */
    const val MARK = "hone-backup.txt"

    /** What went in. */
    data class Told(val documents: Int, val files: Int, val bytes: Long) {
        fun say() = "Backed up $documents ${if (documents == 1) "document" else "documents"} and everything Hone has learned (${size(bytes)})."
        private fun size(b: Long) = if (b < 1_000_000) "${(b + 999) / 1000} kB" else String.format(java.util.Locale.ROOT, "%.1f MB", b / 1e6)
    }

    fun name(now: Long = System.currentTimeMillis()): String = "hone-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.ROOT).format(java.util.Date(now)) + ".zip"

    /** The files under [root] that go in, by their names there. */
    internal fun files(root: File): List<Pair<String, File>> = root.listFiles().orEmpty().sortedBy { it.name }
        .flatMap { top -> top.walkTopDown().filter { it.isFile }.sortedBy { it.path } }
        .map { it.relativeTo(root).invariantSeparatorsPath to it }.filter { (n, _) -> n != MARK && BringIn.wanted("files/$n") == n }

    /** Writes the zip to [to] and reads all of it back. Throws if any of it isn't there as it was. On the documents' thread, so no save crosses it. */
    fun write(root: File, settings: Map<String, *>, to: File): Told {
        to.parentFile!!.mkdirs(); to.delete()
        val sums = LinkedHashMap<String, Long>()
        ZipOutputStream(to.outputStream().buffered(1 shl 16)).use { z ->
            z.setLevel(Deflater.BEST_SPEED)
            fun put(name: String, time: Long, from: InputStream) {
                z.putNextEntry(ZipEntry(name).also { if (time > 0) it.time = time })
                sums[name] = CheckedInputStream(from, CRC32()).use { it.copyTo(z, 1 shl 16); it.checksum.value }
                z.closeEntry()
            }
            put("files/$MARK", 0, "1\nA copy of everything in Hone. In Hone: settings, machine, bring in.\n".byteInputStream())
            for ((name, f) in files(root)) put("files/$name", f.lastModified(), f.inputStream())
            put("shared_prefs/hone.xml", 0, xml(settings).byteInputStream())
        }
        ZipFile(to).use { z ->
            check(z.size() == sums.size) { "some of it is missing" }
            for ((name, sum) in sums) {
                val e = checkNotNull(z.getEntry(name)) { "$name is missing" }
                check(sum(z.getInputStream(e)) == sum) { "$name isn't as it was" }
            }
        }
        return Told(sums.keys.count { it.startsWith("files/docs/") }, sums.size, to.length())
    }

    /** [file] copied to where [write] goes, and read back from there to be sure of it. */
    fun put(file: File, write: () -> OutputStream, read: () -> InputStream) {
        val sum = CheckedInputStream(file.inputStream(), CRC32()).use { s -> write().use { s.copyTo(it, 1 shl 16) }; s.checksum.value }
        check(sum(read()) == sum) { "what was written there isn't the same" }
    }

    private fun sum(s: InputStream): Long = CheckedInputStream(s, CRC32()).use { val b = ByteArray(1 shl 16); while (it.read(b) >= 0) Unit; it.checksum.value }

    /** Settings the way Android itself stores them, as [BringIn] reads them. */
    internal fun xml(settings: Map<String, *>): String {
        val out = java.io.StringWriter(); val x = android.util.Xml.newSerializer()
        x.setOutput(out); x.startDocument("utf-8", true); x.startTag(null, "map")
        fun tag(kind: String, name: String, value: Any) { x.startTag(null, kind); x.attribute(null, "name", name); x.attribute(null, "value", value.toString()); x.endTag(null, kind) }
        for ((k, v) in settings.toSortedMap()) when (v) {
            is String -> { x.startTag(null, "string"); x.attribute(null, "name", k); x.text(v); x.endTag(null, "string") }
            is Set<*> -> { x.startTag(null, "set"); x.attribute(null, "name", k); for (s in v) { x.startTag(null, "string"); x.text(s.toString()); x.endTag(null, "string") }; x.endTag(null, "set") }
            is Int -> tag("int", k, v); is Long -> tag("long", k, v); is Float -> tag("float", k, v); is Boolean -> tag("boolean", k, v)
        }
        x.endTag(null, "map"); x.endDocument()
        return out.toString()
    }
}

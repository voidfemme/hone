package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.MapPlaces
import dev.voidfemme.hone.core.Packed
import dev.voidfemme.hone.core.PageSizes
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.hone.core.title
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Everything another Hone holds, brought into this one: documents with their checkpoints and
 * pictures, letters, words, vocabulary and corrections. It is given a copy of that Hone's files
 * (a tar, plain or gzipped, or a zip), so the other Hone is only ever read.
 *
 * Nothing here is replaced by it, with one exception: a document brought in before and not
 * changed here since is brought up to date. A document changed in both comes in beside the one
 * that is here. The same file brought in twice adds nothing the second time.
 *
 * A [Backup] is such a copy too, and holds more: deleted documents, the map, paper sizes, the
 * theme, sounds, fonts and every setting. Those come in where there is nothing of the kind here.
 */
object BringIn {
    class BadFile(message: String) : Exception(message)

    /** What came in. [unreadable]: documents this Hone couldn't open, left out. */
    data class Told(val added: Int, val updated: Int, val beside: Int, val same: Int, val letters: Int, val words: Int, val unreadable: List<String>) {
        fun say(): String {
            fun n(k: Int, one: String, many: String) = "$k ${if (k == 1) one else many}"
            val parts = listOfNotNull(
                if (added > 0) n(added, "document", "documents") else null,
                if (updated > 0) "${n(updated, "document", "documents")} brought up to date" else null,
                if (beside > 0) "${n(beside, "document", "documents")} changed in both, kept beside yours" else null,
                if (letters > 0) n(letters, "letter sample", "letter samples") else null,
                if (words > 0) n(words, "word sample", "word samples") else null)
            return (if (parts.isEmpty()) "Everything in it is here already." else "Brought in: ${parts.joinToString(", ")}.") +
                if (unreadable.isEmpty()) "" else " ${n(unreadable.size, "document", "documents")} couldn't be read and stayed out: ${unreadable.joinToString(", ")}."
        }
    }

    /** What [unpack] left in its folder: the files, and the other Hone's settings. */
    class Unpacked(val files: File, val prefs: Map<String, Any>) {
        /** Made by [Backup], not copied out by hand. */
        val backup get() = File(files, Backup.MARK).isFile
    }

    /** What the merge needs to know beyond files: where each document ended up. */
    class Docs(val ids: Map<String, String>, val added: Int, val updated: Int, val beside: Int, val same: Int, val unreadable: List<String>)

    // ---------------- out of the file ----------------

    private val NAME = Regex("[A-Za-z0-9_][A-Za-z0-9._-]*")
    private val TOP = setOf("library.tsv", "words.tsv", "words-aside.tsv", "vocab.tsv", "misreads.tsv", "lookalikes.tsv", "returns.tsv", "style-history.tsv", "custom-words.txt",
        "map.tsv", "paper-sizes.txt", "theme.txt", Backup.MARK)
    /** A deleted document still kept: its id, and when it went. */
    private val GONE = Regex("([A-Za-z0-9_][A-Za-z0-9._-]*)@([0-9]+)\\.json")

    /** Where the entry called [path] belongs under the staging folder, or null: not wanted, or not a path to trust. */
    internal fun wanted(path: String): String? {
        val all = path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (all.any { it == ".." }) return null
        if (all.lastOrNull() == "hone.xml" && all.getOrNull(all.size - 2) == "shared_prefs") return "hone.xml"
        val p = all.drop(all.indexOf("files") + 1)
        if (p.size == 2 && p[0] == "deleted" && GONE.matches(p[1])) return p.joinToString("/")
        if (p.any { !NAME.matches(it) }) return null
        return when {
            p.size == 1 && p[0] in TOP -> p[0]
            p.size == 2 && p[0] in setOf("docs", "pages") && p[1].endsWith(".json") -> p.joinToString("/")
            p.size == 2 && p[0] == "images" && !p[1].endsWith(".part") -> p.joinToString("/")
            p.size == 2 && p[0] == "fonts" && Fonts.isFile(p[1]) -> p.joinToString("/")
            p.size == 2 && p[0] == "sounds" && p[1].endsWith(".wav") -> p.joinToString("/")
            p.size == 2 && p[0] == "corpus" && p[1].endsWith(".jsonl") -> p.joinToString("/")
            p.size == 3 && p[0] == "checkpoints" && p[2].endsWith(".json") -> p.joinToString("/")
            else -> null
        }
    }

    /** The wanted files in [from], put in [into] (emptied first). Throws [BadFile] when it isn't a whole copy of a Hone. */
    fun unpack(from: InputStream, into: File): Unpacked {
        into.deleteRecursively(); into.mkdirs()
        val s = BufferedInputStream(from, 1 shl 16)
        try {
            when (magic(s)) {
                "gz" -> untar(BufferedInputStream(GZIPInputStream(s), 1 shl 16), into)
                "zip" -> unzip(s, into)
                else -> untar(s, into)
            }
        } catch (e: EOFException) { throw BadFile("The file is cut short. Copy it out of Hone again.")
        } catch (e: java.util.zip.ZipException) { throw BadFile("The file is damaged. Copy it out of Hone again.") }
        if (File(into, "docs").listFiles().isNullOrEmpty()) throw BadFile("There are no Hone documents in that file.")
        val xml = File(into, "hone.xml")
        return Unpacked(into, if (xml.isFile) runCatching { prefs(xml) }.getOrDefault(emptyMap()) else emptyMap())
    }

    private fun magic(s: BufferedInputStream): String {
        s.mark(4); val a = s.read(); val b = s.read(); s.reset()
        return if (a == 0x1f && b == 0x8b) "gz" else if (a == 'P'.code && b == 'K'.code) "zip" else "tar"
    }

    private fun unzip(s: InputStream, into: File) = ZipInputStream(s).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            val to = if (e.isDirectory) null else wanted(e.name)
            if (to != null) { val f = File(into, to); f.parentFile!!.mkdirs(); f.outputStream().use { z.copyTo(it) }; if (e.time > 0) f.setLastModified(e.time) }
        }
    }

    /** A tar as Android's own `tar` writes it: ustar, with GNU's or POSIX's way of keeping a long name. */
    private fun untar(s: InputStream, into: File) {
        val h = ByteArray(512); var long: String? = null; var first = true
        while (true) {
            if (!full(s, h, h.size)) throw if (first) BadFile("That isn't a copy of Hone's files.") else EOFException()
            if (h.all { it == 0.toByte() }) return   // the end is marked by empty blocks; a file cut short has none
            if (sum(h) != number(h, 148, 8)) throw BadFile(if (first) "That isn't a copy of Hone's files." else "The file is damaged. Copy it out of Hone again.")
            first = false
            val size = number(h, 124, 12); val time = number(h, 136, 12); val kind = h[156].toInt().toChar()
            when (kind) {
                'L', 'x' -> {
                    if (size > 1 shl 20) throw BadFile("The file is damaged. Copy it out of Hone again.")
                    val b = ByteArray(size.toInt()); if (!full(s, b, b.size)) throw EOFException()
                    val t = String(b, Charsets.UTF_8)
                    if (kind == 'L') long = t.trimEnd('\u0000')
                    else t.lineSequence().firstOrNull { " path=" in it }?.let { long = it.substringAfter(" path=") }
                    skip(s, pad(size))
                }
                else -> {
                    val prefix = if (text(h, 257, 5) == "ustar" && h[262] == 0.toByte()) text(h, 345, 155) else ""
                    val name = long ?: if (prefix.isEmpty()) text(h, 0, 100) else "$prefix/${text(h, 0, 100)}"
                    long = null
                    val to = if (kind == '0' || kind == '\u0000') wanted(name) else null
                    if (to == null) skip(s, size + pad(size)) else {
                        val f = File(into, to); f.parentFile!!.mkdirs()
                        f.outputStream().use { o ->
                            val buf = ByteArray(1 shl 16); var left = size
                            while (left > 0) { val n = s.read(buf, 0, minOf(left, buf.size.toLong()).toInt()); if (n < 0) throw EOFException(); o.write(buf, 0, n); left -= n }
                        }
                        f.setLastModified(time * 1000); skip(s, pad(size))
                    }
                }
            }
        }
    }

    private fun pad(size: Long) = (512 - size % 512) % 512
    private fun full(s: InputStream, b: ByteArray, n: Int): Boolean { var at = 0; while (at < n) { val k = s.read(b, at, n - at); if (k < 0) return false; at += k }; return true }
    private fun skip(s: InputStream, n: Long) { val b = ByteArray(1 shl 15); var left = n; while (left > 0) { val k = s.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (k < 0) throw EOFException(); left -= k } }
    private fun text(b: ByteArray, at: Int, n: Int): String { var e = at; while (e < at + n && b[e] != 0.toByte()) e++; return String(b, at, e - at, Charsets.UTF_8) }
    private fun number(b: ByteArray, at: Int, n: Int): Long {
        if (b[at].toInt() and 0x80 != 0) { var v = (b[at].toLong() and 0x7f); for (i in at + 1 until at + n) v = (v shl 8) or (b[i].toLong() and 0xff); return v }
        return text(b, at, n).trim().ifEmpty { "0" }.toLongOrNull(8) ?: throw BadFile("That isn't a copy of Hone's files.")
    }
    private fun sum(h: ByteArray): Long { var t = 0L; for (i in h.indices) t += if (i in 148..155) 32 else h[i].toLong() and 0xff; return t }

    /** Android's stored settings, as their file has them. */
    private fun prefs(f: File): Map<String, Any> {
        val out = HashMap<String, Any>(); val x = android.util.Xml.newPullParser()
        f.inputStream().use { s ->
            x.setInput(s, null)
            var set: HashSet<String>? = null
            while (x.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (x.eventType == org.xmlpull.v1.XmlPullParser.END_TAG && x.name == "set") set = null
                if (x.eventType != org.xmlpull.v1.XmlPullParser.START_TAG) continue
                val name = x.getAttributeValue(null, "name"); val v = x.getAttributeValue(null, "value")
                when (x.name) {
                    "string" -> { val t = x.nextText(); val into = set; if (into != null) into.add(t) else if (name != null) out[name] = t }
                    "set" -> if (name != null) set = HashSet<String>().also { out[name] = it }
                    "int" -> v?.toIntOrNull()?.let { out[name] = it }
                    "long" -> v?.toLongOrNull()?.let { out[name] = it }
                    "float" -> v?.toFloatOrNull()?.let { out[name] = it }
                    "boolean" -> out[name] = v == "true"
                }
            }
        }
        return out
    }

    // ---------------- documents ----------------

    /** One line for each document brought in: its id there, what it was there, its id here, and what was written here. */
    private class Came(val was: String, val here: String, val wrote: String)
    private fun record(root: File) = File(root, "brought-in.tsv")
    private fun came(root: File): MutableMap<String, Came> = LinkedHashMap<String, Came>().also { m ->
        val f = record(root); if (f.isFile) f.forEachLine { l -> l.split('\t').takeIf { it.size == 4 }?.let { m[it[0]] = Came(it[1], it[2], it[3]) } }
    }

    /**
     * The documents in [from] into the files under [root], [store]'s own. On the documents'
     * thread. A document keeps its id unless another has it here; links go where they went.
     */
    fun docs(from: File, root: File, store: PageStore, taken: Collection<String>): Docs {
        val backup = File(from, Backup.MARK).isFile
        /** Whether the document in [mine] is the very one in [theirs], by when it was made. Only a backup can be of this Hone. */
        fun own(mine: File, theirs: File) = backup && mine.isFile && runCatching { store.readDoc(mine).created == store.readDoc(theirs).created }.getOrDefault(false)
        val before = came(root); val unreadable = ArrayList<String>()
        val here = taken.toMutableSet().apply { addAll(store.docIds()); addAll(store.discarded().map { it.id }) }
        val docs = File(root, "docs")
        class In(val file: File, val id: String, val text: String, val sum: String, val to: String, val how: Int)   // how: 0 the same, 1 new, 2 up to date, 3 beside
        val staged = File(from, "docs").listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
        val ids = LinkedHashMap<String, String>()
        // no new id may be one that a document there has, a deleted one either: both are still to come in
        val free = here + staged.map { it.name.removeSuffix(".json") } + File(from, "deleted").list().orEmpty().mapNotNull { GONE.matchEntire(it)?.groupValues?.get(1) }
        var next = (free.mapNotNull { it.removePrefix("doc-").toIntOrNull() }.maxOrNull() ?: 0) + 1
        fun fresh() = "doc-%06d".format(next++)
        val all = staged.mapNotNull { f ->
            val id = f.name.removeSuffix(".json")
            if (runCatching { store.readDoc(f) }.isFailure) { unreadable.add(id); return@mapNotNull null }
            val text = Packed.read(f); val sum = sha(text); val had = before[id]
            val mine = had?.let { File(docs, "${it.here}.json") }
            val (to, how) = when {
                had != null && (had.was == sum || !mine!!.isFile) -> had.here to 0   // nothing new there; or you deleted it here since
                had != null && sha(Packed.read(mine!!)) == had.wrote && had.here !in taken -> had.here to 2
                had != null -> fresh() to 3
                // this Hone's own backup: the same document is here already, or was changed since
                own(File(docs, "$id.json"), f) -> if (sha(Packed.read(File(docs, "$id.json"))) == sum) id to 0 else fresh() to 3
                id !in here -> id to 1
                else -> fresh() to 1
            }
            ids[id] = to
            In(f, id, text, sum, to, how)
        }
        // deleted ones, kept as long as they would have been there
        val gone = File(from, "deleted").listFiles().orEmpty().sortedBy { it.name }.mapNotNull { f ->
            val (id, at) = GONE.matchEntire(f.name)?.destructured ?: return@mapNotNull null
            val had = before[f.name]
            if (had != null) { ids.putIfAbsent(id, had.here); return@mapNotNull null }
            if (backup && File(File(root, "deleted"), f.name).isFile) { ids.putIfAbsent(id, id); return@mapNotNull null }
            if (runCatching { store.readDoc(f) }.isFailure) return@mapNotNull null
            val to = if (id in here || id in ids || id in ids.values) fresh() else id
            ids.putIfAbsent(id, to); Triple(f, id, to to at)
        }
        docs.mkdirs()
        val counts = IntArray(4)
        for (d in all) {
            counts[d.how]++
            if (d.how != 0) {
                val out = File(docs, "${d.to}.json")
                Packed.write(out, relinked(d.text, d.id, ids), store.compress())
                if (d.how == 3) store.readDoc(out).let { store.saveDoc(beside(it)) }
                before[d.id] = Came(d.sum, d.to, sha(Packed.read(out)))
                out.setLastModified(d.file.lastModified())
            }
            // its checkpoints, the ones not here
            if (d.how != 0) File(File(from, "checkpoints"), d.id).listFiles().orEmpty().forEach { c -> into(c, File(File(File(root, "checkpoints"), d.to), c.name)) }
        }
        for ((f, id, there) in gone) {
            val (to, at) = there; val text = Packed.read(f); val out = File(File(root, "deleted").apply { mkdirs() }, "$to@$at.json")
            Packed.write(out, relinked(text, id, ids + (id to to)), store.compress())
            before[f.name] = Came(sha(text), to, sha(Packed.read(out)))
            File(File(from, "checkpoints"), id).listFiles().orEmpty().forEach { c -> into(c, File(File(File(root, "checkpoints"), to), c.name)) }
        }
        for (part in listOf("images", "pages", "sounds", "fonts")) File(from, part).listFiles().orEmpty().forEach { into(it, File(File(root, part), it.name)) }
        val tmp = File(root, "brought-in.tsv.tmp")
        tmp.writeText(before.entries.joinToString("") { (id, c) -> "$id\t${c.was}\t${c.here}\t${c.wrote}\n" }); tmp.renameTo(record(root))
        return Docs(ids, counts[1], counts[2], counts[3], counts[0], unreadable)
    }

    private fun beside(d: Doc) = d.copy(meta = d.meta.copy(title = "${d.title()} (from Hone)"))
    private fun into(f: File, to: File) { if (to.exists()) return; to.parentFile!!.mkdirs(); f.copyTo(to); to.setLastModified(f.lastModified()) }

    /** A saved document's text with its own id and its links as they are here. */
    private fun relinked(text: String, id: String, ids: Map<String, String>): String {
        var t = text
        val own = ids.getValue(id)
        if (own != id) t = t.replaceFirst("\"id\":\"$id\"", "\"id\":\"$own\"")
        if (ids.any { (a, b) -> a != b }) t = LINK.replace(t) { m -> ids[m.groupValues[1]]?.let { "\"doc:$it" } ?: m.value }
        return t
    }
    private val LINK = Regex("\"doc:([A-Za-z0-9_-]+)")

    // ---------------- letters, words and what was learned ----------------

    /**
     * What was learned there added to the lists under [root], on the engine's thread with its own
     * copies written out first. How many letters, and how many words. A sample brought in once and
     * deleted here since stays deleted.
     */
    fun learned(from: File, root: File, ids: Map<String, String>, compress: Boolean): Pair<Int, Int> {
        val seenFile = File(root, "brought-in-samples.txt")
        val seen = if (seenFile.isFile) seenFile.readLines().toHashSet() else HashSet()
        fun lines(f: File) = if (f.isFile) Packed.read(f).split('\n').filter { it.isNotBlank() } else emptyList()
        fun write(name: String, l: List<String>, zip: Boolean = false) = Packed.write(File(root, name), l.joinToString("") { it + "\n" }, zip)
        /** Samples: known by their ink ([ink], a column), said to come from [source], another. */
        fun samples(name: String, source: Int, ink: Int, zip: Boolean): Int {
            val mine = lines(File(root, name)); val got = lines(File(from, name))
            val have = mine.filter { !it.startsWith("#") }.mapNotNullTo(HashSet()) { it.split('\t').getOrNull(ink) }
            val new = got.filter { !it.startsWith("#") }.mapNotNull { l ->
                val f = l.split('\t').toMutableList(); val k = f.getOrNull(ink) ?: return@mapNotNull null
                val mark = "$name ${k.hashCode()} ${k.length}"
                if (k in have || mark in seen) return@mapNotNull null
                seen.add(mark); ids[f[source]]?.let { f[source] = it }; f.joinToString("\t")
            }
            if (new.isNotEmpty()) write(name, mine.ifEmpty { got.filter { it.startsWith("#") } } + new, zip)
            return new.size
        }
        val letters = samples("library.tsv", 3, 4, false)
        // numbers kept as words there are put by, as those here are; punctuation is cut off once the words are read
        val kept = lines(File(from, "words.tsv")); val numbers = WordLibrary.oddLines(kept.joinToString("\n")).filter { l -> l.substringBefore('\t').any { it.isDigit() } }
        if (numbers.isNotEmpty()) {
            Packed.write(File(from, "words.tsv"), (kept - numbers.toSet()).joinToString("") { it + "\n" }, false)
            Packed.write(File(from, "words-aside.tsv"), (lines(File(from, "words-aside.tsv")) + numbers).joinToString("") { it + "\n" }, false)
        }
        val words = samples("words.tsv", 1, 2, compress)
        samples("words-aside.tsv", 1, 2, compress)
        // counts: the larger of the two, so the same file twice counts once
        for (name in listOf("vocab.tsv", "misreads.tsv")) {
            val got = lines(File(from, name)); if (got.isEmpty()) continue
            val at = LinkedHashMap<String, Double>()
            for (l in lines(File(root, name)) + got) { val n = l.substringAfterLast('\t').toDoubleOrNull() ?: continue; at.merge(l.substringBeforeLast('\t'), n) { a, b -> maxOf(a, b) } }
            write(name, at.map { (k, n) -> "$k\t$n" })
        }
        for (name in listOf("lookalikes.tsv", "returns.tsv", "custom-words.txt")) {
            val got = lines(File(from, name)); if (got.isNotEmpty()) write(name, (lines(File(root, name)) + got).distinct())
        }
        lines(File(from, "style-history.tsv")).takeIf { it.isNotEmpty() }?.let { got ->
            val mine = lines(File(root, "style-history.tsv")); val have = mine.mapTo(HashSet()) { it.substringBefore('\t') }
            write("style-history.tsv", mine + got.map { l -> l.substringBefore('\t').let { id -> (ids[id] ?: id) + l.substring(id.length) } }.filter { it.substringBefore('\t') !in have })
        }
        File(from, "corpus").listFiles().orEmpty().forEach { f ->
            val to = File(File(root, "corpus"), f.name); val have = lines(to).toHashSet()
            val new = lines(f).filter { it !in have }
            if (new.isNotEmpty()) { to.parentFile!!.mkdirs(); to.appendText(new.joinToString("") { it + "\n" }) }
        }
        seenFile.writeText(seen.joinToString("\n"))
        return letters to words
    }

    /** The map and paper sizes there, added to what is here; the theme if none was chosen here. True if the theme came in. On the documents' thread. */
    fun rest(from: File, root: File, store: PageStore, ids: Map<String, String>): Boolean {
        val map = File(from, "map.tsv")
        if (map.isFile) {
            val here = store.loadPlaces()
            store.savePlaces(here + MapPlaces.decode(map.readText()).mapNotNull { (id, c) -> ids[id]?.takeIf { it !in here }?.let { it to c } })
        }
        val sizes = File(from, "paper-sizes.txt"); val mine = File(root, "paper-sizes.txt")
        if (sizes.isFile) {
            if (!mine.isFile) sizes.copyTo(mine) else {
                val have = PageSizes.parse(mine.readText()).mapTo(HashSet()) { it.name.lowercase() }
                val new = PageSizes.parse(sizes.readText()).filter { it.name.lowercase() !in have }
                if (new.isNotEmpty()) mine.appendText(new.joinToString("", if (mine.readText().endsWith("\n")) "" else "\n") { "${it.name} = ${PageSizes.num(it.widthMm)} x ${PageSizes.num(it.heightMm)} mm\n" })
            }
        }
        val theme = File(from, "theme.txt")
        return theme.isFile && !Theme.file(root).exists() && runCatching { theme.copyTo(Theme.file(root)) }.isSuccess
    }

    /** What is about this copy of the app and not about you, or is said in documents' ids and taken over by itself. */
    val OWN = setOf("rootDoc", "pinnedDocs", "lastDoc", "lastPage", "way", "changesDoc", "changesTold", "machines", "backend", "perfLog")

    /** Settings of the other Hone's that say how a page looks or how you write: taken over where nothing was chosen here. */
    val LOOKS = listOf("docXhDp", "docLineSpacing", "docColumn", "docMargin", "docParagraphGap", "docIndent", "leftHanded", "tuning", "typeFont", "typeWeight", "drawInk", "width")

    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

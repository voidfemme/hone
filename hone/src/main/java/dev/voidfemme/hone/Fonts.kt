package dev.voidfemme.hone

import android.graphics.Typeface
import dev.voidfemme.hone.core.FontFile
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The fonts you brought in, for typed words and for the interface. Each is a file in files/fonts,
 * called by its id: its name, and the start of its contents' sum, so the same font has the same id
 * in every Hone and two that share a name don't get mixed up. Typed words and the theme say the id.
 *
 * Words keep their outlines in the document, so a page looks the same where its font is missing.
 */
object Fonts {
    /** One of them: [name] is what it calls itself. */
    class Own(val id: String, val name: String, val file: File, val variable: Boolean)

    /** What [add] did. [bad]: why the files that stayed out did. */
    data class Told(val added: List<String>, val here: List<String>, val bad: List<String>) {
        fun say(): String = listOfNotNull(
            when (added.size) { 0 -> null; 1 -> "${added[0]} is in. Choose it in text, typed words, or in settings, theme."; else -> "${added.size} fonts are in: ${added.joinToString(", ")}." },
            if (here.isEmpty()) null else "${here.joinToString(", ")} ${if (here.size == 1) "was" else "were"} here already.",
            bad.distinct().joinToString(" ").ifEmpty { null }).joinToString(" ")
    }

    private val ID = Regex("[a-z0-9]+(-[a-z0-9]+)*-[0-9a-f]{8}")
    private val FILE = Regex("(${ID.pattern})\\.(ttf|otf|ttc)")
    private const val LARGEST = 48L shl 20
    private const val MOST = 64
    private const val NOT_ONE = "That isn't a font Hone can use. It takes .ttf and .otf files, and the .zip a font came in."
    private const val WEB = "That font is packed for the web (.woff). Hone takes .ttf and .otf files."

    private var dir: File? = null
    private var list: List<Own>? = null
    private val made = HashMap<Pair<String, Int>, Typeface?>()
    /** Goes up when there are others than before. */
    @Volatile var version = 0; private set

    /** Where they are kept: [filesDir]/fonts. */
    @Synchronized fun open(filesDir: File) { val d = File(filesDir, "fonts"); if (d != dir) { dir = d; reload() } }

    /** Looks again at what is there. */
    @Synchronized fun reload() { list = null; made.clear(); version++ }

    /** All of them, by name. */
    val all: List<Own> @Synchronized get() = list ?: read().also { list = it }

    private fun read(): List<Own> {
        val seen = HashMap<String, Int>()
        return dir?.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { f ->
            val id = FILE.matchEntire(f.name)?.groupValues?.get(1) ?: return@mapNotNull null
            FontFile.read(f)?.let { Triple(id, f, it) }
        }.map { (id, f, a) -> val n = seen.merge(a.name, 1, Int::plus)!!; Own(id, if (n == 1) a.name else "${a.name} ($n)", f, a.variable) }.sortedBy { it.name.lowercase() }
    }

    fun get(id: String): Own? = all.firstOrNull { it.id == id }
    fun has(id: String) = get(id) != null
    /** [id] could be one's, here or in another Hone. */
    fun isId(id: String) = ID.matches(id)
    /** [name] is what the file of one is called. */
    fun isFile(name: String) = FILE.matches(name)

    /** [id] at [weight], or null when it isn't here. A font of one weight is thickened for a heavy one. */
    @Synchronized fun typeface(id: String, weight: Int = 400): Typeface? = made.getOrPut(id to weight) { get(id)?.let { face(it.file, it.variable, weight) } }

    private fun face(f: File, variable: Boolean, weight: Int): Typeface? = runCatching {
        if (variable) Typeface.Builder(f).setFontVariationSettings("'wght' $weight").setWeight(weight).build()
        else Typeface.Builder(f).build()?.let { if (weight == 400) it else Typeface.create(it, weight, false) }
    }.getOrNull()

    // ---------------- in and out ----------------

    /** The fonts in the files that [from] open: fonts themselves, or zips of them. Not on the screen's thread. */
    fun add(from: List<() -> InputStream>, cache: File): Told {
        val added = ArrayList<String>(); val here = ArrayList<String>(); val bad = ArrayList<String>()
        val staging = File(cache, "fonts-in")
        try {
            for (open in from) {
                staging.deleteRecursively(); staging.mkdirs()
                val (files, why) = runCatching { open().use { unpack(it, staging) } }.getOrElse { emptyList<File>() to "It couldn't be read: ${it.message}." }
                val good = files.mapNotNull { f -> FontFile.read(f)?.takeIf { face(f, it.variable, 400) != null }?.let { f to it } }
                if (good.isEmpty()) { bad.add(why ?: NOT_ONE); continue }
                for ((f, a) in FontFile.plainest(good)) if (keep(f, a)) added.add(a.name) else here.add(a.name)
            }
        } finally { staging.deleteRecursively() }
        if (added.isNotEmpty()) reload()
        return Told(added, here, bad)
    }

    /** False when it is here already. */
    private fun keep(f: File, a: FontFile): Boolean {
        val sum = MessageDigest.getInstance("SHA-256").also { d -> f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } } }
            .digest().take(4).joinToString("") { "%02x".format(it) }
        val slug = a.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "font" }
        val to = File(dir!!.apply { mkdirs() }, "$slug-$sum.${a.ending}")
        if (to.isFile) return false
        // whole or not at all: a half-written one would be there the next time
        val part = File(dir, "${to.name}.part")
        try { f.copyTo(part, overwrite = true); check(part.renameTo(to)) { "it couldn't be kept" } } finally { part.delete() }
        return true
    }

    /** The font files in [s], put in [into]; or why there are none. */
    private fun unpack(s: InputStream, into: File): Pair<List<File>, String?> {
        val b = BufferedInputStream(s, 1 shl 16)
        b.mark(8); val head = ByteArray(4); var got = 0; while (got < 4) { val n = b.read(head, got, 4 - got); if (n < 0) break; got += n }; b.reset()
        val magic = String(head, Charsets.ISO_8859_1)
        if (magic == "wOFF" || magic == "wOF2") return emptyList<File>() to WEB
        if (!magic.startsWith("PK")) return File(into, "0").let { if (copy(b, it)) listOf(it) to null else emptyList<File>() to "That file is too large to be a font." }
        val out = ArrayList<Pair<File, Boolean>>(); var web = false
        ZipInputStream(b).use { z ->
            while (out.size < MOST) {
                val e = z.nextEntry ?: break
                // a name is only looked at, never used as a place to write to
                val parts = e.name.replace('\\', '/').split('/'); val name = parts.last().lowercase()
                if (e.isDirectory || name.startsWith(".") || "__MACOSX" in parts) continue
                if (name.endsWith(".woff") || name.endsWith(".woff2")) web = true
                if (listOf(".ttf", ".otf", ".ttc").none { name.endsWith(it) }) continue
                val f = File(into, "${out.size}"); if (copy(z, f)) out.add(f to parts.dropLast(1).any { it.equals("static", true) })
            }
        }
        // the one file with every weight in it comes with a folder of the same weights one by one
        val loose = out.filter { !it.second }.ifEmpty { out }.map { it.first }
        return loose to if (web) WEB else "There is no font in that .zip that Hone can use."
    }

    /** False, and nothing left of it, when it is larger than any font. */
    private fun copy(s: InputStream, to: File): Boolean {
        var left = LARGEST; val b = ByteArray(1 shl 16)
        val whole = to.outputStream().use { o -> while (true) { val n = s.read(b); if (n < 0) break; left -= n; if (left < 0) break; o.write(b, 0, n) }; left >= 0 }
        if (!whole) to.delete()
        return whole
    }

    fun remove(id: String) { get(id)?.file?.delete(); reload() }
}

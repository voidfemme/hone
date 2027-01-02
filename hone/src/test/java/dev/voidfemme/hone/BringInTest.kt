package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocMeta
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Another Hone's documents, letters and words, brought in from a copy of its files. */
class BringInTest : OnScreen() {
    private val root get() = page.activity.filesDir
    private val store get() = Engine.get(page.activity).store
    private val other by lazy { File(page.activity.cacheDir, "other").apply { deleteRecursively(); mkdirs() } }
    private val theirs by lazy { PageStore(File(other, "files").apply { mkdirs() }) }

    /** Files as Android's tar has them. */
    private fun tar(cut: Int = 0): ByteArray {
        val o = ByteArrayOutputStream()
        for (f in other.walkTopDown()) {
            if (f == other) continue
            val b = if (f.isFile) f.readBytes() else ByteArray(0); val h = ByteArray(512)
            fun put(s: String, at: Int) = s.toByteArray().copyInto(h, at)
            put(f.relativeTo(other).path + if (f.isDirectory) "/" else "", 0); put("0000600", 100); put("%011o".format(b.size), 124); put("%011o".format(f.lastModified() / 1000), 136)
            h[156] = (if (f.isDirectory) '5' else '0').code.toByte(); put("ustar  ", 257)
            for (i in 148..155) h[i] = 32; put("%06o".format(h.sumOf { it.toInt() and 0xff }), 148); h[154] = 0
            o.write(h); o.write(b); o.write(ByteArray((512 - b.size % 512) % 512))
        }
        o.write(ByteArray(1024))
        return o.toByteArray().let { it.copyOf(it.size - cut) }
    }

    private fun bring(b: ByteArray): Result<BringIn.Told> {
        var r: Result<BringIn.Told>? = null
        page.bringIn({ b.inputStream() }) { r = it }
        wait("it to come in") { r != null }; idle(300)
        return r!!
    }

    private fun titled(id: String, title: String, made: Doc = page.document) = made.copy(id = id, meta = DocMeta(title = title))
    private fun titles() = store.docIds().associateWith { store.loadDoc(it).meta.title }

    /** Two documents, the first linking to the second, a letter, a word, and which is the index. */
    private fun fill() {
        given("other words"); val with = page.document
        theirs.saveDoc(titled("doc-000001", "Theirs", with.linked(setOf(with.words[0].id), "doc:doc-000002#w7")))
        theirs.saveDoc(titled("doc-000002", "Second", with))
        theirs.saveCheckpoint("doc-000002", "daily")
        File(other, "files/library.tsv").writeText("# char\nq\tPRINT\t1\tdoc-000001\t0.1,0.2;0.3,0.4;0.5,0.6;0.7,0.8\n")
        File(other, "files/words.tsv").writeText("# text\nquay\tdoc-000002\t0.1,0.2;0.3,0.4;0.5,0.6;0.7,0.8\n1999\tdoc-000002\t0.1,0.2;0.3,0.4\n")
        File(other, "files/vocab.tsv").writeText("w\tquay\t3.0\n")
        File(other, "shared_prefs").mkdirs()
        File(other, "shared_prefs/hone.xml").writeText("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n<string name=\"rootDoc\">doc-000001</string>\n<set name=\"pinnedDocs\">\n<string>doc-000002</string>\n</set>\n<float name=\"docXhDp\" value=\"17.0\" />\n</map>\n")
        File(other, "files/mlkit").mkdirs(); File(other, "files/mlkit/model.bin").writeBytes(ByteArray(5000))
    }

    @Test fun everythingComesInAndLinksStillGoWhereTheyDid() {
        fill(); page.save(); idle(300)
        val mine = page.document.id; assertEquals("the ids clash", "doc-000001", mine); val text = page.document.words.map { it.text?.text }
        val was = other.walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes().toList() }
        val told = bring(tar()).getOrThrow()
        assertEquals(2, told.added); assertEquals(1, told.letters); assertEquals(1, told.words); assertEquals(emptyList<String>(), told.unreadable)
        assertEquals("mine is as it was", text, store.loadDoc(mine).words.map { it.text?.text })
        val at = titles().entries.associate { (id, t) -> t to id }
        val link = store.loadDoc(at.getValue("Theirs")).words[0].style.link
        assertEquals("doc:${at["Second"]}#w7", link)
        assertEquals(1, store.checkpoints(at.getValue("Second")).size)
        assertTrue(File(root, "library.tsv").readText().contains("\t${at["Theirs"]}\t"))
        assertTrue("a number is put by, not a word", dev.voidfemme.hone.core.Packed.read(File(root, "words-aside.tsv")).startsWith("1999\t${at["Second"]}\t")); assertFalse("1999" in dev.voidfemme.hone.core.Packed.read(File(root, "words.tsv")))
        assertEquals("an index of my own stays", mine, page.settings.rootDoc)
        assertEquals(setOf(at["Second"]), page.settings.pinned); assertEquals(17f, page.settings.sp.getFloat("docXhDp", 0f), 0f)
        assertFalse(root.walkTopDown().any { it.name == "model.bin" })
        assertEquals("the other Hone's files are as they were", was, other.walkTopDown().filter { it.isFile }.associate { it.path to it.readBytes().toList() })
        // the same again: nothing more
        val again = bring(tar()).getOrThrow()
        assertEquals(BringIn.Told(0, 0, 0, 2, 0, 0, emptyList()), again); assertEquals("Everything in it is here already.", again.say())
        assertEquals(1, File(root, "library.tsv").readLines().count { it.startsWith("q\t") })
    }

    @Test fun theirIndexTakesThePlaceOfAnEmptyOne() {
        val empty = page.document.id
        theirs.saveDoc(Doc.empty("doc-000001").copy(meta = DocMeta(title = "Theirs"))); File(other, "shared_prefs").mkdirs()
        File(other, "shared_prefs/hone.xml").writeText("<map><string name=\"rootDoc\">doc-000001</string></map>")
        bring(tar()).getOrThrow(); wait("their index") { page.title() == "Theirs" }; idle(300)
        assertNotEquals(empty, page.settings.rootDoc); assertTrue(page.isRoot()); assertFalse(empty in page.docIds()); assertTrue("kept a while", store.discarded().any { it.id == empty })
    }

    @Test fun oneChangedInBothIsKeptBesideAndOneChangedThereIsBroughtUpToDate() {
        fill(); bring(tar()).getOrThrow()
        val at = titles().entries.associate { (id, t) -> t to id }
        val here = store.loadDoc(at.getValue("Second")); store.saveDoc(here.copy(meta = here.meta.copy(notes = "mine")))
        for (id in listOf("doc-000001", "doc-000002")) theirs.loadDoc(id).let { d -> theirs.saveDoc(d.copy(meta = d.meta.copy(tags = listOf("newer")))) }
        val told = bring(tar()).getOrThrow()
        assertEquals(1, told.updated); assertEquals(1, told.beside)
        assertEquals(listOf("newer"), store.loadDoc(at.getValue("Theirs")).meta.tags)
        assertEquals("mine", store.loadDoc(at.getValue("Second")).meta.notes)
        assertTrue("Second (from Hone)" in titles().values)
    }

    @Test fun aFileThatIsNoCopyOrIsCutShortChangesNothing() {
        fill(); page.save(); idle(300); val before = titles()
        for (b in listOf(tar(1500), "hello".toByteArray(), ByteArray(4000) { 7 }, tar().copyOf(1024 * 3 + 100))) {
            assertTrue(bring(b).exceptionOrNull() is BringIn.BadFile); assertEquals(before, titles())
        }
    }

    @Test fun zipsAndZippedTarsToo() {
        fill()
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(tar()) } }.toByteArray()
        assertEquals(2, bring(gz).getOrThrow().added)
        val zip = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for (f in other.walkTopDown().filter { it.isFile }) { z.putNextEntry(ZipEntry(f.relativeTo(other).path)); z.write(f.readBytes()); z.closeEntry() } } }.toByteArray()
        assertEquals(2, bring(zip).getOrThrow().same)
        assertNull(BringIn.wanted("files/docs/../../x.json")); assertEquals("docs/a.json", BringIn.wanted("./files/docs/a.json"))
    }

    @Test fun settingsMachineAsksForTheFile() {
        press("settings"); idle(400); press("machine"); idle(400); picture("bring-in")
        press("bring in another Hone's documents, letters and words")
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, org.robolectric.Shadows.shadowOf(page.activity).nextStartedActivityForResult.intent.action)
    }
}

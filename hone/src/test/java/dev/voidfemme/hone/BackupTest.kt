package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocMeta
import dev.voidfemme.hone.core.MapPlaces
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/** Everything in one file, and all of it back from that file, in an empty Hone and in the same one. */
class BackupTest : OnScreen() {
    private val root get() = page.activity.filesDir
    private val store get() = Engine.get(page.activity).store

    private fun backUp(): ByteArray {
        val o = ByteArrayOutputStream(); var r: Result<Backup.Told>? = null
        page.backUp({ o }, { ByteArrayInputStream(o.toByteArray()) }) { r = it }
        assertTrue(page.backing); wait("the backup") { r != null }; idle(300)
        r!!.getOrThrow(); assertFalse(page.backing)
        return o.toByteArray()
    }

    private fun bring(b: ByteArray): BringIn.Told {
        var r: Result<BringIn.Told>? = null
        page.bringIn({ b.inputStream() }) { r = it }
        wait("it to come in") { r != null }; idle(600)
        return r!!.getOrThrow()
    }

    private fun names(b: ByteArray) = ZipInputStream(b.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }
    private fun titles() = store.docIds().associateWith { store.loadDoc(it).meta.title }
    private fun texts(d: Doc) = d.words.map { it.text?.text }

    /** The app as it is just after it was installed. */
    private fun emptyHone() {
        page.paused(); idle(600); screen.pause().stop().destroy(); idle(300)
        val app = RuntimeEnvironment.getApplication()
        app.filesDir.listFiles()!!.forEach { it.deleteRecursively() }
        app.getSharedPreferences("hone", 0).edit().clear().commit()
        open()
    }

    private val garden = "Garden"; private val shed = "Shed"

    /** One of each kind of thing that is kept. The index is what is on screen. */
    private fun fill() {
        given("hoe the beans")
        val index = page.document
        store.saveDoc(index.copy(id = "doc-000007", created = 7, meta = DocMeta(title = garden)).linked(setOf(index.words[0].id), "doc:doc-000008"))
        store.saveDoc(index.copy(id = "doc-000008", created = 8, meta = DocMeta(title = shed, tags = listOf("tools"))))
        store.saveDoc(index.copy(id = "doc-000009", created = 9, meta = DocMeta(title = "Old")))
        store.saveCheckpoint("doc-000008", "saved by hand"); store.saveCheckpoint("doc-000009", "daily")
        store.discardDoc("doc-000009", 1234567890123)
        store.savePlaces(mapOf("doc-000007" to MapPlaces.Cell(3, -2), "doc-000008" to MapPlaces.Cell(4, 5)))
        File(root, "images").mkdirs(); File(root, "images/ab12.png").writeBytes(ByteArray(300) { it.toByte() })
        File(root, "sounds").mkdirs(); File(root, "sounds/wall-on.wav").writeBytes(ByteArray(40) { 3 })
        File(root, "library.tsv").writeText("# char\nq\tPRINT\t1\tdoc-000007\t0.1,0.2;0.3,0.4;0.5,0.6;0.7,0.8\n")
        File(root, "corpus").mkdirs(); File(root, "corpus/samples.jsonl").writeText("{\"a\":1}\n")
        page.addPaperSize("Card", 127.0, 76.0)
        page.setNight(true)
        assertNull(page.set("line-spacing", "2.5")); assertNull(page.set("glide", "off"))
        page.settings.pinned = setOf("doc-000008")
        page.settings.sp.edit().putString("machines", "moss & <fern>\t1\t10.0,0.0,1,1").commit()
        File(root, "mlkit").mkdirs(); File(root, "mlkit/model.bin").writeBytes(ByteArray(5000))
        page.save(); idle(300)
    }

    @Test fun allOfItComesBackInAnEmptyHone() {
        fill(); val text = texts(page.document); val mine = titles().size
        val spacing = page.get("line-spacing"); val b = backUp()
        assertFalse("models are fetched again, not kept", names(b).any { "mlkit" in it })
        emptyHone()
        assertEquals(1, store.docIds().size); assertFalse(Ui.theme.dark); assertNotEquals(spacing, page.get("line-spacing"))

        val told = bring(b)
        assertEquals(mine, told.added); assertEquals(1, told.letters); assertEquals(emptyList<String>(), told.unreadable)
        val at = titles().entries.associate { (id, t) -> t to id }
        val g = store.loadDoc(at.getValue(garden)); val s = at.getValue(shed)
        assertEquals("the link", "doc:$s", g.words[0].style.link); assertEquals(text, texts(g)); assertEquals(7L, g.created)
        assertEquals(listOf("tools"), store.loadDoc(s).meta.tags)
        assertEquals(listOf("saved by hand"), store.checkpoints(s).map { it.note })
        assertEquals("the index", text, texts(store.loadDoc(page.settings.rootDoc!!))); assertEquals(setOf(s), page.settings.pinned)
        store.discarded().single { it.at == 1234567890123 }.let { assertEquals("Old", store.loadGone(it).meta.title); assertEquals(1, store.checkpoints(it.id).size) }
        store.loadPlaces().let { assertEquals(MapPlaces.Cell(3, -2), it[at[garden]]); assertEquals(MapPlaces.Cell(4, 5), it[s]) }
        assertArrayEquals(ByteArray(300) { it.toByte() }, File(root, "images/ab12.png").readBytes()); assertEquals(40, File(root, "sounds/wall-on.wav").length())
        assertTrue(File(root, "library.tsv").readText().contains("\t${at[garden]}\t")); assertEquals("{\"a\":1}\n", File(root, "corpus/samples.jsonl").readText())
        assertTrue(page.paperSizes().any { it.name == "Card" && it.widthMm == 127.0 })
        assertTrue("the theme shows at once", Ui.theme.dark); assertTrue(page.settings.theme.dark)
        assertEquals(spacing, page.get("line-spacing")); assertEquals("off", page.get("glide"))
        assertEquals("moss & <fern>\t1\t10.0,0.0,1,1", page.settings.sp.getString("machines", null))
        picture("backup-brought-back")

        // and the same file again adds nothing
        val before = root.walkTopDown().filter { it.isFile && it.name.endsWith(".json") }.map { it.path }.toSet()
        assertEquals(0, bring(b).let { it.added + it.updated + it.beside + it.letters + it.words })
        assertEquals(before, root.walkTopDown().filter { it.isFile && it.name.endsWith(".json") }.map { it.path }.toSet())
    }

    @Test fun inTheSameHoneOnlyWhatIsGoneOrChangedComesBack() {
        fill(); val b = backUp(); val was = titles()
        assertEquals(BringIn.Told(0, 0, 0, was.size, 0, 0, emptyList()), bring(b)); assertEquals(was, titles())
        assertEquals("nothing deleted twice", 1, store.discarded().size)
    }

    @Test fun aPageDeletedOrChangedSinceTheBackupComesBackBesideWhatIsHere() {
        fill(); val b = backUp()
        store.discardDoc("doc-000007"); store.forgetDoc("doc-000007")
        store.loadDoc("doc-000008").let { store.saveDoc(it.copy(meta = it.meta.copy(notes = "mine"))) }
        val told = bring(b)
        assertEquals(1, told.added); assertEquals(1, told.beside)
        assertEquals("mine", store.loadDoc("doc-000008").meta.notes)
        assertTrue(garden in titles().values); assertEquals(2, titles().values.count { it!!.startsWith(shed) })
    }

    @Test fun aPlaceThatFailsOrChangesItIsSaid() {
        fill(); var r: Result<Backup.Told>? = null
        page.backUp({ throw IOException("full") }, { ByteArray(0).inputStream() }) { r = it }
        wait("it to fail") { r != null }; assertTrue(r!!.isFailure); assertFalse(page.backing)
        r = null; val o = ByteArrayOutputStream()
        page.backUp({ o }, { o.toByteArray().copyOf(o.size() - 9).inputStream() }) { r = it }
        wait("it to be compared") { r != null }; assertTrue(r!!.isFailure)
        assertFalse("nothing left in the cache", File(page.activity.cacheDir, "backup/hone.zip").exists())
        assertTrue(names(backUp()).contains("files/${Backup.MARK}"))
    }

    @Test fun whatIsWrittenLastIsInIt() {
        given("first"); page.typeIn("last", null); wait("the word") { words.size == 2 }
        val b = backUp(); emptyHone(); bring(b)
        assertTrue(store.docIds().any { texts(store.loadDoc(it)) == listOf("first", "last") })
    }

    @Test fun settingsMachineAsksWhereItGoes() {
        press("settings"); idle(400); press("machine"); idle(400); picture("back-up")
        press("back up everything")
        val i = shadowOf(page.activity).nextStartedActivityForResult.intent
        assertEquals(android.content.Intent.ACTION_CREATE_DOCUMENT, i.action); assertEquals("application/zip", i.type)
        assertTrue(i.getStringExtra(android.content.Intent.EXTRA_TITLE)!!.matches(Regex("hone-backup-[0-9-]+\\.zip")))
    }
}

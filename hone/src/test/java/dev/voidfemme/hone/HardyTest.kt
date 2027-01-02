package dev.voidfemme.hone

import dev.voidfemme.hone.core.CleanupSettings
import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.LineMetrics
import dev.voidfemme.hone.core.Paragraph
import dev.voidfemme.hone.core.WordText
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.numericDouble
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/** What goes wrong stays small: one word, one file, one try. The page goes on, and nothing you wrote is lost. */
class HardyTest : Drawers() {
    private val engine get() = Engine.get(page.activity)
    private val files get() = page.activity.filesDir
    private val loading = HonePage::class.java.getDeclaredField("loading").apply { isAccessible = true }
    private fun ready(id: String) { wait("document $id") { loading.get(page) == null && page.document.id == id }; idle(400) }
    private fun settle() { var over = false; DocIo.run({}) { over = true }; wait("the saves") { over } }
    private fun file(id: String) = File(files, "docs/$id.json")
    private fun said(part: String) = views().any { v -> (v as? android.widget.TextView)?.text?.contains(part) == true || v.contentDescription?.contains(part) == true }
    private fun <T> work(job: () -> T): T { var r: Result<T>? = null; engine.run(job) { r = it }; wait("the worker") { r != null }; return r!!.getOrThrow() }
    private val grid get() = page.settings.tuning.let { it.copy(cleanup = it.cleanup.copy(monospace = 1.0)) }
    @After fun over() = settle()

    // ---------------- cleanup and reading ----------------

    @Test fun wordsWithMarksAreTidiedInGridMode() {
        given("\"some\" words, don't (they) end."); penAway()
        press("page"); idle(300); press("paper"); idle(200); pressIn("grid"); press("page"); idle(2000)
        assertEquals("on", page.get("grid")); assertFalse(said("Cleanup failed")); assertFalse(said("couldn't be tidied"))
        assertEquals(5, page.shownWords.size)
    }

    /** Ink that can't be looked at from within [step]. */
    private fun trap(s: InkStroke, step: String) = InkStroke(object : AbstractList<InkPoint>() {
        override val size get() = s.points.size
        override fun get(index: Int): InkPoint { if (Throwable().stackTrace.any { ".$step" in it.className && it.methodName != "target" }) throw IndexOutOfBoundsException("fromIndex(192) > toIndex(146)"); return s.points[index] }
    }, s.color, s.width, s.id)
    /** Written words, not typed ones: [n], the second with its ink as [odd] makes it. */
    private fun written(n: Int, text: String?, odd: (InkStroke) -> InkStroke): Doc {
        val ws = List(n) { k ->
            val pts = List(60) { i -> InkPoint(100f + 120 * k + i * 1.5f, 300f - 20 * kotlin.math.abs(kotlin.math.sin(i / 6f)), 0.5f, 0f, 0f, 1000L * k + i * 8L) }
            val s = InkStroke(pts, 0, 4f).let { if (k == 1) odd(it) else it }
            DocWord(Doc.newId(), listOf(s), emptyList(), LineMetrics(dev.voidfemme.hone.core.Line(0.0, 300.0), 20.0, 0.1, true), text?.let { WordText(it, "en-US", 0.1, confirmed = true) })
        }
        return Doc("odd", 0L, listOf(Paragraph(ws)))
    }

    @Test fun oneBadNumberStaysAsWritten() {
        val d = written(4, "12") { trap(it, "Digits") }
        val r = work { engine.clean(d, grid, true, 1.3) }
        assertEquals(setOf(d.words[1].id), r.leftAlone); assertEquals(4, r.strokes.size)
        assertTrue(work { engine.clean(written(4, "12") { it }, grid, true, 1.3) }.leftAlone.isEmpty())
    }

    @Test fun oneBadWordDoesNotKeepThePageFromBeingTidied() {
        for (step in listOf("Cleanup", "WordInk")) {
            val d = written(4, "nun") { trap(it, step) }
            val r = work { engine.clean(d, grid, true) }
            assertEquals(step, setOf(d.words[1].id), r.leftAlone)
            assertEquals(step, 4, r.strokes.size)
            val good = work { engine.clean(written(4, "nun") { it }, grid, true) }
            assertTrue("$step: nothing wrong with the same words whole", good.leftAlone.isEmpty())
        }
    }

    @Test fun oneBadWordDoesNotKeepTheRestFromBeingRead() {
        val d = written(4, null) { trap(it, "LeadIn") }
        val r = work { engine.read(d, null, learn = false) }
        assertEquals(1, r.failed); assertFalse("it is read again next time", d.words[1].id in r.texts)
        assertEquals(d.words.map { it.id }.filter { it != d.words[1].id }.toSet(), r.texts.keys)
        // all of them going wrong is no page read: that has to be said
        val none = d.copy(paragraphs = listOf(Paragraph(listOf(d.words[1]))))
        assertTrue(runCatching { work { engine.read(none, null, learn = false) } }.isFailure)
    }

    /** The last thing logged as going wrong. */
    private fun why() = org.robolectric.shadows.ShadowLog.getLogs().lastOrNull { it.tag == "HONE_CLEANUP" || it.tag == "HONE_READ" }?.let { l -> l.msg + "\n" + l.throwable?.stackTraceToString()?.lines()?.take(8)?.joinToString("\n") }

    @Test fun anyInkAtAllIsTidiedReadSavedAndOpened() = runBlocking<Unit> {
        val at = Arb.element(0f, -5f, 100f, 101f, 250f, 1e6f, -1e6f, Float.MIN_VALUE)
        val point = arbitrary { InkPoint(at.bind() + Arb.int(-40..40).bind(), at.bind() + Arb.int(-40..40).bind(), Arb.element(0f, 0.5f, 1f).bind(), 0f, 0f, Arb.int(0..5000).bind().toLong()) }
        val stroke = arbitrary { InkStroke(Arb.list(point, 0..Arb.element(1, 2, 30).bind()).bind(), 0, Arb.element(0f, 4f).bind()) }
        val word = arbitrary {
            DocWord(Doc.newId(), Arb.list(stroke, 0..3).bind(), Arb.list(stroke, 0..2).bind(),
                LineMetrics(dev.voidfemme.hone.core.Line(Arb.numericDouble(-3.0, 3.0).bind(), 300.0), Arb.element(0.0, 1.0, 20.0, 500.0).bind(), Arb.numericDouble(-1.0, 1.0).bind(), Arb.element(true, false).bind()),
                Arb.element(null, "", " ", "a", "don't", "\"Well,", "192.146", "...", "😀", "m m").bind()?.let { WordText(it, "en-US", 0.3, confirmed = Arb.element(true, false).bind()) })
        }
        checkAll(PropTestConfig(seed = 192146, iterations = 60), Arb.list(Arb.list(word, 1..4), 1..3)) { ps ->
            val d = Doc("any", 0L, ps.map { Paragraph(it) })
            work { engine.clean(d, grid, true, 1.3) }.let { r -> assertEquals(why(), emptySet<Long>(), r.leftAlone) }
            work { engine.read(d, null, learn = false, reread = true) }.let { r -> assertEquals(why(), 0, r.failed) }
            engine.store.saveDoc(d)
            // everything with any ink in it
            assertEquals(d.words.filter { it.group.strokes.isNotEmpty() }.map { w -> w.group.strokes.map { it.points.size } }, engine.store.loadDoc("any").words.filter { it.group.strokes.isNotEmpty() }.map { w -> w.group.strokes.map { it.points.size } })
        }
        engine.store.deleteDoc("any")
    }

    // ---------------- saving ----------------

    @Test fun aSaveThatFailsIsTriedAgainAndThePageIsStillThere() {
        val id = page.document.id; given("first"); page.save(); settle()
        // nothing can be written there for a while
        file(id).delete(); File(file(id), "in the way").mkdirs()
        given("second"); page.save(); settle(); idle(100)
        assertTrue("it says so", said("Couldn't save yet"))
        assertTrue("still waiting to be written", id in DocIo.waiting())
        assertEquals("and there, for whoever asks", 2, DocIo.load(engine.store, id).words.size)
        file(id).deleteRecursively(); idle(3000); settle()
        assertTrue(id !in DocIo.waiting()); assertEquals(2, engine.store.loadDoc(id).words.size)
    }

    @Test fun aDamagedPageOpensAsItsLastGoodCopy() {
        val id = page.document.id; given("kept words"); page.save(); settle()
        engine.store.saveCheckpoint(id, "daily")
        val other = page.openNew("Other"); ready(other); settle()
        // the end of the file never reached the disk
        RandomAccessFile(file(id), "rw").use { it.setLength(it.length() / 2) }
        page.openDoc(id); ready(id)
        assertEquals(listOf("kept", "words"), words.map { it.text?.text })
        assertTrue("it says so", said("damaged"))
        assertEquals("the damaged file is kept", 1, File(files, "damaged").list()!!.count { it.startsWith(id) })
        settle(); assertEquals(2, engine.store.loadDoc(id).words.size)
    }

    @Test fun aDamagedPageWithNoCopyIsNotWrittenOver() {
        val id = page.document.id; given("kept words"); page.save(); settle()
        val other = page.openNew("Other"); ready(other); settle()
        File(files, "checkpoints/$id").deleteRecursively()
        RandomAccessFile(file(id), "rw").use { it.setLength(40) }
        page.openDoc(id); ready(id); page.save(); settle()
        assertTrue(said("Couldn't open")); assertEquals(40L, file(id).length())
    }

    @Test fun aDamagedFileOfWhatIsLearnedStopsNothing() {
        val store = PageStore(File(files, "apart").apply { mkdirs() }); val words = File(files, "apart/words.tsv")
        val lib = dev.voidfemme.hone.core.WordLibrary().apply { add(dev.voidfemme.hone.core.WordSample("nun", listOf(List(20) { dev.voidfemme.hone.core.Vec(it / 5.0, kotlin.math.sin(it / 3.0)) }), "a")) }
        store.saveWords(lib); store.saveWords(lib)   // the second keeps the first
        for (length in listOf(0L, 30L)) {
            RandomAccessFile(words, "rw").use { it.setLength(length) }
            assertEquals("cut to $length", 1, store.loadWords().samples("nun").size)
            assertTrue(store.news.poll()!!.contains("damaged"))
        }
        // and with no copy of it, a new start, with the damaged one kept
        File(files, "apart/spare").deleteRecursively(); words.writeBytes(byteArrayOf(0x1f, 0x8b.toByte(), 1))
        assertEquals(0, store.loadWords().samples("nun").size)
        assertNotNull(store.news.poll()); assertEquals(3, File(files, "apart/damaged").list()!!.size)
        // cleared on purpose is not damaged
        store.saveVocabulary(dev.voidfemme.hone.core.Vocabulary()); assertNotNull(store.loadVocabulary()); assertEquals(null, store.news.poll())
    }

    @Test fun aCopyBeingOpenedIsNeverAPage() {
        val id = page.document.id; given("words"); page.save(); settle()
        val c = engine.store.saveCheckpoint(id)!!; val ids = engine.store.docIds()
        val stop = java.util.concurrent.atomic.AtomicBoolean(); val odd = java.util.concurrent.ConcurrentLinkedQueue<String>()
        val look = Thread { while (!stop.get()) odd.addAll(engine.store.docIds() - ids.toSet()) }.apply { start() }
        repeat(100) { assertEquals(id, engine.store.loadCheckpoint(c, id).id) }
        stop.set(true); look.join(); assertEquals(emptyList<String>(), odd.toList())
    }
}

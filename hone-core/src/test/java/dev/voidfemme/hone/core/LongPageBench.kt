package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Test

/** Timing and allocation of what a long page costs after each edit. Prints only. */
class LongPageBench {
    private val bean = java.lang.management.ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    private fun <T> time(name: String, runs: Int = 7, block: () -> T): T {
        var out: T = block(); block()
        var best = Long.MAX_VALUE
        var alloc = 0L
        repeat(runs) {
            val id = Thread.currentThread().id
            val a = bean.getThreadAllocatedBytes(id); val t = System.nanoTime()
            out = block()
            best = minOf(best, System.nanoTime() - t); alloc = bean.getThreadAllocatedBytes(id) - a
        }
        println("%-28s %8.2f ms %8.2f MB".format(name, best / 1e6, alloc / 1e6))
        return out
    }

    private fun doc(words: Int): Doc {
        val texts = listOf("in", "nine", "lime", "alpine", "hymn", "plume", "gain", "mule")
        val paras = (0 until words).chunked(25).map { chunk ->
            Paragraph(chunk.map { n ->
                val w = Fake.word(texts[n % texts.size], Fake.Style(originX = 100.0 + (n % 8) * 180.0, baseY = 300.0 + (n / 8) * 140.0, seed = n, jitter = 0.5))
                val strokes = w.strokes
                val m = Metrics.estimate(strokes.map { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }, 80.0)
                DocWord(Doc.newId(), strokes, emptyList(), m, WordText(w.text, "en-US", 0.1))
            })
        }
        return Doc("doc-000001", 0, paras)
    }

    @Test fun longPage() {
        val d = doc(2000)
        println("words ${d.words.size} strokes ${d.words.sumOf { it.main.size }} points ${d.words.sumOf { w -> w.main.sumOf { it.points.size } }}")
        fun fresh() = d.copy()
        time("toFlow") { fresh().toFlow() }
        time("rawFrames") { fresh().rawFrames() }
        time("steadyMetrics") { fresh().steadyMetrics() }
        time("dropDoubled+fixFrames") { fresh().dropDoubledMarkers().fixFrames() }
        time("untouchableKeys") { fresh().untouchableKeys() }
        time("headings") { fresh().headings() }
        time("toPlainText") { fresh().toPlainText() }
        time("layout()+target") { Cleanup.target(fresh().layout()) }
        val shown = HashMap<Long, InkStroke>(); d.words.forEach { w -> w.main.forEach { shown[it.id] = it } }
        val frames = d.rawFrames()
        val blocks = d.toFlow()
        val s = FlowSettings(width = 1200.0, xHeight = 30.0)
        time("flow cold") { Flow.place(blocks, shown, frames, s, 40.0, 1.2, 0.0, emptyList(), FlowCache()) }
        val cache = FlowCache()
        Flow.place(blocks, shown, frames, s, 40.0, 1.2, 0.0, emptyList(), cache)
        time("flow unchanged") { Flow.place(blocks, shown, frames, s, 40.0, 1.2, 0.0, emptyList(), cache) }
        // a word added near the top: everything after it moves
        val more = d.copy(paragraphs = listOf(Paragraph(d.paragraphs[0].items + d.paragraphs[1].items[0].let { (it as DocWord).copy(id = 1) })) + d.paragraphs.drop(1))
        var flip = false
        time("flow edit at top") { flip = !flip; Flow.place(if (flip) more.toFlow() else blocks, shown, frames, s, 40.0, 1.2, 0.0, emptyList(), cache) }
        time("cleanup all") { Cleanup.apply(d.words.flatMap { it.main }, CleanupSettings(), d.layout()) }
        time("fingerprint-ish codec enc") { d.words.forEach { InkCodec.encode(it.main) } }
        val enc = d.words.map { InkCodec.encode(it.main) }
        time("codec decode (load)") { enc.map { InkCodec.decode(it) } }
        // what stays in memory
        fun used(): Long { repeat(3) { System.gc(); Thread.sleep(60) }; val r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory() }
        val a = used(); val keep = enc.map { InkCodec.decode(it) }; val b = used()
        println("ink held: %.1f MB (%d)".format((b - a) / 1e6, keep.size))
        val c0 = used(); val cl = Cleanup.apply(d.words.flatMap { it.main }, CleanupSettings(), d.layout()); val c1 = used()
        println("cleaned copy held: %.1f MB (%d)".format((c1 - c0) / 1e6, cl.size))
    }
}

class PackedTest {
    @Test fun packedPointsAndFilesReadBackExactly() {
        val st = Fake.word("lime", Fake.Style(jitter = 1.0)).strokes[0]
        org.junit.Assert.assertEquals(st.points, PackedPoints.of(st.points))
        val f = java.io.File.createTempFile("packed", ".json")
        val text = "{\"a\":\"ü ы " + "x".repeat(5000) + "\"}"
        Packed.write(f, text, false); f.setLastModified(1_000_000L)
        org.junit.Assert.assertTrue(Packed.convert(f, true))
        org.junit.Assert.assertTrue(Packed.isGzip(f) && f.length() < 200)
        org.junit.Assert.assertEquals(text, Packed.read(f)); org.junit.Assert.assertEquals(1_000_000L, f.lastModified())
        org.junit.Assert.assertEquals("{\"a\"", Packed.head(f, 4))
        org.junit.Assert.assertTrue(Packed.convert(f, false))
        org.junit.Assert.assertEquals(text, f.readText()); f.delete()
    }
}

class LibraryLoadBench {
    /** With HONE_WORDS=path to a words.tsv: times reading it, and checks it writes back the same. */
    @Test fun wordsLoad() {
        val f = java.io.File(System.getenv("HONE_WORDS") ?: return)
        val text = f.readText()
        var t = System.nanoTime(); val lib = WordLibrary.fromTsv(text); println("load %.0f ms, %d samples".format((System.nanoTime() - t) / 1e6, lib.size))
        t = System.nanoTime(); lib.words.forEach { lib.samples(it).size }; println("list %.0f ms".format((System.nanoTime() - t) / 1e6))
        org.junit.Assert.assertEquals(text.lines().drop(1), lib.toTsv().lines().drop(1))
    }
}

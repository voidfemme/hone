package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The analysis cache on real writing (HONE_REPLAY: library.tsv, words-lib.tsv, words.tsv as
 * for [ReplayTest]): every result worked out three ways (no cache; cache empty, so worked
 * out and kept; cache from disk in a fresh library, as after a restart) must be identical,
 * down to the bits of every double. Also times each way, and measures memory and storage.
 * Writes HONE_REPLAY/cache-report.txt. Skipped unless HONE_REPLAY is set.
 */
class AnalysisCacheReplayTest {
    private fun ms(t0: Long) = (System.nanoTime() - t0) / 1e6
    private fun heap(): Long { repeat(4) { System.gc(); Thread.sleep(60) }; val r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory() }
    private fun bits(p: List<Vec>) = p.flatMap { listOf(java.lang.Double.doubleToRawLongBits(it.x), java.lang.Double.doubleToRawLongBits(it.y)) }
    /** Files of one kind, and the storage they take in 4 KB blocks. */
    private fun du(d: File, kind: String) = d.listFiles().orEmpty().filter { it.name.startsWith("$kind-") }.let { fs -> fs.size to fs.sumOf { (it.length() + 4095) / 4096 * 4096 } }

    @Test fun replay() {
        val dirName = System.getenv("HONE_REPLAY"); assumeTrue(!dirName.isNullOrEmpty())
        val dir = File(dirName!!)
        val out = StringBuilder()
        fun log(s: String) { out.append(s).append('\n'); println(s) }
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "hone-cache-replay-" + System.nanoTime()).apply { mkdirs() }
        val libText = File(dir, "library.tsv").readText()
        val wordsText = File(dir, "words-lib.tsv").readText()

        // ---------------- letter forms ----------------
        val base = LetterLibrary.fromTsv(libText)
        val chars = base.chars.toList()
        var t = System.nanoTime(); val plain = chars.associateWith { base.variants(it) }; val tPlain = ms(t)
        val coldStore = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
        val cold = LetterLibrary.fromTsv(libText).also { it.store = coldStore }
        t = System.nanoTime(); val coldV = chars.associateWith { cold.variants(it) }; val tCold = ms(t)
        val warmStore = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)   // a new run: nothing in memory
        val h0 = heap()
        val warm = LetterLibrary.fromTsv(libText).also { it.store = warmStore }
        val h1 = heap()
        t = System.nanoTime(); val warmV = chars.associateWith { warm.variants(it) }; val tWarm = ms(t)
        val h2 = heap()
        assertEquals(chars.size.toLong(), warmStore.diskHits)
        var forms = 0
        for (c in chars) {
            for ((name, lib, got) in listOf(Triple("cold", cold, coldV[c]!!), Triple("warm", warm, warmV[c]!!))) {
                val want = plain[c]!!
                assertEquals("$name $c", want, got)
                for ((a, b) in want.zip(got)) {
                    assertEquals("$name $c bits", bits(a.points), bits(b.points))
                    assertEquals(java.lang.Double.doubleToRawLongBits(a.spread), java.lang.Double.doubleToRawLongBits(b.spread))
                    // the same samples behind each form, by position
                    val ia = base.samplesOf(a).map { s -> base.samples(c).indexOfFirst { it === s } }
                    val ib = lib.samplesOf(b).map { s -> lib.samples(c).indexOfFirst { it === s } }
                    assertEquals("$name $c members", ia, ib)
                }
            }
            forms += plain[c]!!.size
        }
        // the libraries without the variants worked out (pairwise distances kept in memory) for comparison
        val plainHeap = run { val hA = heap(); val l = LetterLibrary.fromTsv(libText); val hB = heap(); chars.forEach { l.variants(it) }; val hC = heap(); (hB - hA) to (hC - hB) }
        log("LETTER FORMS: %d letters, %d forms, %d samples".format(chars.size, forms, base.size))
        log("  worked out: %.0f ms; worked out and kept: %.0f ms; from storage (as after a restart): %.0f ms".format(tPlain, tCold, tWarm))
        log("  identical in all three ways (every point, spread, count, marks, and which samples each form came from)")
        log("  memory for forms: worked out %.1f MB (forms + pairwise distances), from storage %.1f MB".format(plainHeap.second / 1e6, (h2 - h1) / 1e6))
        du(cacheDir, "letters").let { (n, b) -> log("  storage: %d files, %.2f MB".format(n, b / 1e6)) }

        // ---------------- word averages ----------------
        val wbase = WordLibrary.fromTsv(wordsText)
        val words = wbase.words.toList()
        t = System.nanoTime(); val wplain = words.associateWith { wbase.template(it) }; val twPlain = ms(t)
        val wAll = run { val hA = heap(); val l = WordLibrary.fromTsv(wordsText); val hB = heap(); words.forEach { l.template(it) }; val hC = heap(); Triple(hB - hA, hC - hB, l) }
        val wcold = WordLibrary.fromTsv(wordsText).also { it.store = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20) }
        t = System.nanoTime(); val wcoldV = words.associateWith { wcold.template(it) }; val twCold = ms(t)
        val wstore = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
        val wwarm = WordLibrary.fromTsv(wordsText).also { it.store = wstore }
        val hw0 = heap()
        t = System.nanoTime(); words.forEach { wwarm.template(it) }; val twWarm = ms(t)
        val hw1 = heap()   // only what the library and its cache keep
        val wwarmV = words.associateWith { wwarm.template(it) }
        t = System.nanoTime(); words.forEach { wwarm.template(it) }; val twAgain = ms(t)
        val wzero = WordLibrary.fromTsv(wordsText).also { it.store = AnalysisCache(cacheDir, ramBytes = 0, diskBytes = 512L shl 20) }
        t = System.nanoTime(); val wzeroV = words.associateWith { wzero.template(it) }; val twZero = ms(t)
        for (w in words) for ((name, got) in listOf("cold" to wcoldV[w], "warm" to wwarmV[w], "disk only" to wzeroV[w])) {
            val want = wplain[w]
            assertEquals("$name $w", want, got)
            if (want != null) assertEquals("$name $w bits", want.strokes.map { bits(it) }, got!!.strokes.map { bits(it) })
        }
        // with minSamples too (Synth asks for 3+)
        for (w in words) assertEquals(wbase.template(w, minSamples = 3), wwarm.template(w, minSamples = 3))
        log("\nWORD AVERAGES: %d words, %d samples".format(words.size, wbase.size))
        log("  worked out: %.0f ms; worked out and kept: %.0f ms; from storage: %.0f ms; again (8 MB in memory): %.0f ms; storage only (0 MB memory): %.0f ms".format(twPlain, twCold, twWarm, twAgain, twZero))
        log("  identical in all ways (every point of every stroke, and the count)")
        log("  memory: the word library itself %.1f MB; every average kept in memory as before %.1f MB; with the cache capped at 8 MB: %.1f MB (cache says %.1f MB, %d of %d words)".format(
            wAll.first / 1e6, wAll.second / 1e6, (hw1 - hw0) / 1e6, wstore.ramUsedBytes / 1e6, wstore.ramEntries, words.size))
        du(cacheDir, "wordavg").let { (n, b) -> log("  storage: %d files, %.2f MB".format(n, b / 1e6)) }

        // ---------------- alignments (letters shown on a document) ----------------
        val rows = File(dir, "words.tsv").readLines().filter { it.isNotBlank() }.map { it.split('\t') }.filter { it[10].isNotBlank() }
        class W(val doc: String, val g: WordGroup, val m: LineMetrics, val text: String)
        val ws = rows.map { f -> W(f[0], WordGroup(InkCodec.decode(f[2]), if (f[3].isEmpty()) emptyList() else InkCodec.decode(f[3])),
            LineMetrics(Line(f[4].toDouble(), f[5].toDouble()), f[6].toDouble(), f[7].toDouble(), f[8] == "1"), f[10]) }
        t = System.nanoTime(); val aplain = ws.map { Aligner.align(WordInk.forText(it.g, it.m, it.text), it.text, base) }; val taPlain = ms(t)
        val astore = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
        fun alignKept(st: AnalysisCache, lib: LetterLibrary, w: W) = st.get(CachedAnalysis.alignKey(w.g, w.m, w.text, lib), CachedAnalysis.AlignmentCodec) { Aligner.align(WordInk.forText(w.g, w.m, w.text), w.text, lib) }
        t = System.nanoTime(); val acold = ws.map { alignKept(astore, base, it) }; val taCold = ms(t)
        val astore2 = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
        t = System.nanoTime(); val awarm = ws.map { alignKept(astore2, warm, it) }; val taWarm = ms(t)
        assertEquals(ws.size.toLong(), astore2.diskHits + astore2.ramHits)
        for (i in ws.indices) { assertEquals(aplain[i], acold[i]); assertEquals(aplain[i], awarm[i]) }
        // one letter's forms change: only words with that letter miss
        val changed = LetterLibrary.fromTsv(libText).also { it.store = AnalysisCache(cacheDir, diskBytes = 512L shl 20) }
        val victim = "e"
        changed.add(changed.samples(victim).last().let { it.copy(points = it.points.map { p -> Vec(p.x + 0.01, p.y) }) })
        val st3 = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
        val after = ws.map { alignKept(st3, changed, it) }
        val withE = ws.count { victim in it.text }
        // words written the same way twice (the same ink, line and text) share one entry
        assertEquals(ws.filter { victim in it.text }.map { CachedAnalysis.alignKey(it.g, it.m, it.text, changed) }.distinct().size.toLong(), st3.misses)
        for (i in ws.indices) assertEquals(Aligner.align(WordInk.forText(ws[i].g, ws[i].m, ws[i].text), ws[i].text, changed), after[i])
        log("\nALIGNMENTS (letters shown on a document): %d words in %d documents".format(ws.size, ws.map { it.doc }.distinct().size))
        log("  worked out: %.0f ms (%.1f ms a word); worked out and kept: %.0f ms; from storage: %.0f ms (%.2f ms a word)".format(taPlain, taPlain / ws.size, taCold, taWarm, taWarm / ws.size))
        log("  identical in all three ways; after one new \"%s\" sample, exactly the %d words with an \"%s\" (%d entries) were worked out again, and matched aligning afresh".format(victim, withE, victim, st3.misses))
        du(cacheDir, "align").let { (n, b) -> log("  storage: %d files, %.2f MB".format(n, b / 1e6)) }
        for ((doc, list) in ws.withIndex().groupBy { it.value.doc }.entries.sortedByDescending { it.value.size }.take(3)) {
            val idx = list.map { it.index }
            val t1 = System.nanoTime(); idx.forEach { Aligner.align(WordInk.forText(ws[it].g, ws[it].m, ws[it].text), ws[it].text, base) }; val a = ms(t1)
            val st = AnalysisCache(cacheDir, ramBytes = 8L shl 20, diskBytes = 512L shl 20)
            val t2 = System.nanoTime(); idx.forEach { alignKept(st, base, ws[it]) }; val b = ms(t2)
            log("  %s, %d words: %.0f ms worked out, %.0f ms from storage".format(doc, idx.size, a, b))
        }

        // ---------------- whole-word index ----------------
        val probes = ws.take(300).map { WordInk.from(it.g, it.m) }
        t = System.nanoTime(); val iplain = WordMatch.Index(wbase).let { ix -> probes.map { ix.nearest(it) } }; val tiPlain = ms(t)
        log("\nWHOLE-WORD MATCHING (not cached): 300 words looked up after a start: %.0f ms, %d found".format(tiPlain, iplain.count { it.isNotEmpty() }))

        // ---------------- rhythm, stroke by stroke ----------------
        val take = ws.filter { it.doc == ws.groupBy { w -> w.doc }.maxBy { e -> e.value.size }.key }.flatMap { it.g.main }.sortedBy { it.points.first().timeMs }.map { it.points }
        // a continuous take: pauses longer than 0.4 s shortened to 0.4 s, as on the Samples page
        val strokes = ArrayList<List<dev.voidfemme.ink.InkPoint>>(); var shift = 0L; var lastEnd = Long.MIN_VALUE
        for (s in take.take(120)) {
            val st0 = s.first().timeMs - shift
            if (lastEnd != Long.MIN_VALUE && st0 - lastEnd > 400) shift += st0 - lastEnd - 400
            strokes.add(s.map { it.copy(timeMs = it.timeMs - shift) }); lastEnd = strokes.last().last().timeMs
        }
        var full = 0.0; var inc = 0.0; var prev: Rhythm.Track? = null; var lastFull = 0.0; var lastInc = 0.0
        for (n in 1..strokes.size) {
            val m = Motion.of(strokes.take(n)) ?: continue
            val t1 = System.nanoTime(); val a = Rhythm.track(m); lastFull = ms(t1); full += lastFull
            val t2 = System.nanoTime(); val b = Rhythm.track(m, 0.6, 0.1, prev); lastInc = ms(t2); inc += lastInc
            prev = b
            assertEquals("after $n strokes", a, b.list)
        }
        val secs = Motion.of(strokes)!!.duration
        log("\nRHYTHM on the analysis panel: a %.0f s take of %d strokes, worked out after each stroke".format(secs, strokes.size))
        log("  every window again: %.0f ms in all, %.0f ms for the last stroke; reusing unchanged windows: %.0f ms in all, %.1f ms for the last; identical after every stroke".format(full, lastFull, inc, lastInc))

        // ---------------- pen-down marks in Motion (same answer, found faster) ----------------
        for (n in listOf(5, 40, strokes.size)) {
            val part = strokes.take(n)
            val m = Motion.of(part)!!
            val spans = part.map { it.first().timeMs to it.last().timeMs }
            val t0 = part.flatten().minOf { it.timeMs }.toDouble()
            for (g in 0 until m.size) {
                val tm = t0 + g * 4.0
                assertEquals(spans.any { (a, b) -> tm >= a && tm <= b }, m.penDown[g])
            }
        }
        log("\ntotal storage used: %.2f MB in %d files (%.2f MB of data)".format(cacheDir.listFiles().orEmpty().sumOf { (it.length() + 4095) / 4096 * 4096 } / 1e6,
            cacheDir.listFiles().orEmpty().size, cacheDir.listFiles().orEmpty().sumOf { it.length() } / 1e6))
        assertTrue(true)
        File(dir, "cache-report.txt").writeText(out.toString())
        cacheDir.deleteRecursively()
    }
}

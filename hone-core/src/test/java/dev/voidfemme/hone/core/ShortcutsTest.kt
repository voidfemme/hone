package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.numericDouble
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What matching leaves out to be quick changes nothing of what it finds; and no ink makes it fall over. */
class ShortcutsTest {
    private val runs = PropTestConfig(seed = 20270101, iterations = 150)
    private val letters = "iunmleagyph"

    /** Written words, some with a mark before, inside or after them, each said to be itself or something else. */
    private val written = arbitrary {
        val text = Arb.list(Arb.element(letters.toList()), 1..7).bind().joinToString("")
        val st = Fake.Style(xh = Arb.numericDouble(12.0, 60.0).bind(), slantDeg = Arb.numericDouble(-10.0, 30.0).bind(), jitter = Arb.numericDouble(0.0, 2.5).bind(), seed = Arb.int(0..9999).bind())
        val w = Fake.word(text, st).strokes; val all = Box.of(w.flatMap { it.points.vecs() })!!
        fun mark(x: Double, y: Double) = Fake.line(x, y, x + 3, y + st.xh * 0.25)
        val (before, inside, after) = List(3) { Arb.int(0..2).bind() == 0 }
        val strokes = listOfNotNull(mark(all.minX - st.xh * 0.6, all.minY).takeIf { before }) + w +
            listOfNotNull(mark((all.minX + all.maxX) / 2, all.minY).takeIf { inside }, mark(all.maxX + st.xh * 0.4, st.baseY - 3).takeIf { after })
        val said = when (Arb.int(0..3).bind()) { 0 -> Arb.list(Arb.element((letters + "'.,2 ").toList()), 1..8).bind().joinToString(""); else -> text }
        val whole = (if (before) "\"" else "") + (if (inside && said.length > 1) said.take(said.length / 2) + "'" + said.drop(said.length / 2) else said) + if (after) "." else ""
        Triple(WordGroup(strokes.filter { it.points.size > 20 }, strokes.filter { it.points.size <= 20 }), Fake.metrics(st), whole)
    }
    private val library = Fake.library("iunmleagyph".take(8))

    @Test fun theShortWayFindsWhatTheLongWayFinds() = runBlocking<Unit> {
        checkAll(runs, written) { (g, m, text) ->
            val ink = WordInk.forText(g, m, text)
            val long = Aligner.align(ink, text, library, short = false)
            val quick = Aligner.align(ink, text, library)
            assertEquals(text, long.cost, quick.cost, 1e-9 * (1 + long.cost))
            assertEquals(text, long.letters.map { listOf(it.char, it.start, it.end, it.status) }, quick.letters.map { listOf(it.char, it.start, it.end, it.status) })
        }
    }

    @Test fun givingUpEarlyNeverGivesUpOnTheRightAnswer() = runBlocking<Unit> {
        val path = Arb.list(arbitrary { Vec(Arb.numericDouble(-2.0, 2.0).bind(), Arb.numericDouble(-2.0, 2.0).bind()) }, 2..40)
        checkAll(PropTestConfig(seed = 7, iterations = 400), path, path, Arb.numericDouble(0.0, 2.0)) { a, b, part ->
            val fa = Dtw.prepare(a); val fb = Dtw.prepare(b)
            val whole = plain(fa, fb)
            assertEquals(whole, Dtw.distance(fa, fb), 1e-9)
            val d = Dtw.distance(fa, fb, abandonAbove = whole * part)
            if (part >= 1) assertEquals(whole, d, 1e-9) else assertTrue("$d for $whole", d == Double.POSITIVE_INFINITY || abs(d - whole) < 1e-9)
        }
    }

    /** The whole table, written down the plain way. */
    private fun plain(a: Array<DoubleArray>, b: Array<DoubleArray>): Double {
        val n = a.size; val m = b.size; val w = max((0.25 * max(n, m)).toInt(), abs(n - m)) + 1; val inf = Double.POSITIVE_INFINITY
        val t = Array(n + 1) { DoubleArray(m + 1) { inf } }; t[0][0] = 0.0
        for (i in 1..n) { val c = i.toDouble() * m / n
            for (j in max(1, (c - w).toInt())..min(m, (c + w).toInt() + 1)) t[i][j] = min(t[i - 1][j - 1], min(t[i - 1][j], t[i][j - 1])) + sqrt(a[i - 1].indices.sumOf { k -> (a[i - 1][k] - b[j - 1][k]).let { it * it } }) }
        return t[n][m] / (n + m)
    }

    private val turns = Arb.list(Arb.numericDouble(-Math.PI, Math.PI), 1..64)
    /** What [DirectionEdit.distance] stands for, the whole table of it. */
    private fun edits(a: FloatArray, b: FloatArray): Double {
        val g = DirectionEdit.Params.GAP.toDouble(); val t = Array(a.size + 1) { i -> DoubleArray(b.size + 1) { j -> (i + j) * g } }
        for (i in 1..a.size) for (j in 1..b.size) { val d = abs(a[i - 1] - b[j - 1]).toDouble().let { min(it, 2 * Math.PI - it) } / Math.PI; t[i][j] = min(t[i - 1][j - 1] + d, min(t[i - 1][j], t[i][j - 1]) + g) }
        return t[a.size][b.size] / max(a.size, b.size)
    }

    @Test fun theQuickLooksAtAWordSeeWhatTheSlowOnesDid() = runBlocking<Unit> {
        checkAll(PropTestConfig(seed = 11, iterations = 300), turns, turns, Arb.numericDouble(0.0, 2.0)) { x, y, part ->
            val a = FloatArray(x.size) { x[it].toFloat() }; val b = FloatArray(y.size) { y[it].toFloat() }
            val whole = edits(a, b)
            assertEquals(whole, DirectionEdit.distance(a, b), 1e-4)
            val d = DirectionEdit.distance(a, b, whole * part)
            if (part > 1.001) assertEquals(whole, d, 1e-4) else assertTrue("$d for $whole", d >= whole * part - 1e-4)
        }
        val points = Arb.list(Arb.numericDouble(-1.0, 1.0), 12..160)
        checkAll(PropTestConfig(seed = 12, iterations = 300), points, points) { x, y ->
            val a = FloatArray(x.size / 4 * 4) { x[it].toFloat() }; val b = FloatArray(y.size / 4 * 4) { y[it].toFloat() }
            val whole = moves(a, b)
            assertEquals(whole, ElasticMsm.distance(a, b), 1e-5)
            assertEquals(whole, ElasticMsm.distance(a, b, whole * 1.01), 1e-5)
            assertTrue(ElasticMsm.distance(a, b, whole * 0.9) >= whole * 0.9 - 1e-5)
        }
    }

    /** Move, split, merge ([ElasticMsm]) as it is written down. */
    private fun moves(a: FloatArray, b: FloatArray): Double {
        fun at(f: FloatArray, i: Int) = f.copyOfRange(4 * i, 4 * i + 4)
        fun far(p: FloatArray, q: FloatArray) = sqrt(p.indices.sumOf { ((p[it] - q[it]).toDouble()).let { d -> d * d } })
        fun cost(x: FloatArray, y: FloatArray, z: FloatArray) = ElasticMsm.Params.C + if (far(x, y) + far(x, z) <= far(y, z) * 1.0000001) 0.0 else min(far(x, y), far(x, z))
        val n = a.size / 4; val m = b.size / 4; val t = Array(n) { DoubleArray(m) }
        for (i in 0 until n) for (j in 0 until m) t[i][j] = when {
            i == 0 && j == 0 -> far(at(a, 0), at(b, 0))
            i == 0 -> t[0][j - 1] + cost(at(b, j), at(a, 0), at(b, j - 1))
            j == 0 -> t[i - 1][0] + cost(at(a, i), at(a, i - 1), at(b, 0))
            else -> min(t[i - 1][j - 1] + far(at(a, i), at(b, j)), min(t[i - 1][j] + cost(at(a, i), at(a, i - 1), at(b, j)), t[i][j - 1] + cost(at(b, j), at(a, i), at(b, j - 1))))
        }
        return t[n - 1][m - 1] / (n + m)
    }

    @Test fun aWordYouWroteManyTimesIsNoFurtherForBeingSkippedOver() {
        // samples of a word are passed over by how far they are from its first: the nearest must never be one of those
        fun ink(t: String, seed: Int, slant: Double) = Fake.Style(seed = seed, jitter = 1.5, slantDeg = slant).let { WordInk.fromStrokes(Fake.word(t, it).strokes.take(1), Fake.metrics(it)) }
        val lib = WordLibrary(); val texts = listOf("mine", "nine", "lame", "gale", "hall", "pail", "lump", "gimp", "human", "meal", "lily", "yell", "email", "nailing")
        for (t in texts) for (k in 0 until 9) lib.add(WordLibrary.sample(ink(t, k, 6.0 * k - 20), t, "$t$k"))
        val index = DirectionEdit.Index(lib)
        for (t in texts) for (k in 0 until 6) {
            val w = ink(t, 50 + k, 9.0 * k - 20); val d = DirectionEdit.directions(WordMatch.strokesOf(w))!!
            val slow = lib.words.map { x -> x to lib.samples(x).minOf { edits(d, DirectionEdit.directions(it.strokes)!!) } }.sortedBy { it.second }.take(3)
            val quick = index.nearest(w, 3, 1.0)
            assertEquals(t, slow[0].first, quick[0].first); assertEquals(t, slow[0].second, quick[0].second, 1e-4)
            assertEquals(t, slow[0].second, index.distance(w, slow[0].first)!!, 1e-4)
        }
    }

    /** "fromIndex(192) > toIndex(146)": a mark with the word put its letters in strokes that weren't the word's. */
    @Test fun evenCellsTakeAnyWordWithItsMarks() = runBlocking<Unit> {
        checkAll(runs, written) { (g, m, text) ->
            val ink = WordInk.forText(g, m, text); val a = Aligner.align(ink, text, library)
            val out = Monospace.applyLine(listOf(Monospace.LineWord(g, a, ink.strokes)), g.strokes.associateBy { it.id }, 1.15, 1.0, m, m.xHeight)
            for (s in g.strokes) {
                val now: InkStroke = out[s.id] ?: s
                assertEquals("$text: no point lost", s.points.size, now.points.size)
                assertTrue("$text: nowhere odd", now.points.all { it.x.isFinite() && it.y.isFinite() })
            }
        }
    }

    @Test fun aPointThatIsNowhereIsNoTrouble() {
        val st = Fake.Style(); val w = Fake.word("mine", st).strokes
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY)) {
            val ss = listOf(w[0].withPoints(w[0].points.mapIndexed { i, p -> if (i == 30) p.copy(x = bad) else p })) + w.drop(1)
            val g = WordGroup(ss.take(1), ss.drop(1)); val m = Fake.metrics(st)
            val ink = WordInk.forText(g, m, "mine")
            val a = Aligner.align(ink, "mine", library)
            Monospace.applyLine(listOf(Monospace.LineWord(g, a, ink.strokes)), ss.associateBy { it.id }, 1.15, 1.0, m, st.xh)
        }
    }

    @Test fun anEmptyStrokeIsNoTrouble() {
        val st = Fake.Style(); val w = Fake.word("mine", st).strokes; val none = InkStroke(emptyList(), 0, 4f)
        for (ss in listOf(listOf(none), w + none, listOf(none) + w)) {
            val g = WordGroup(ss, emptyList())
            val byId = ss.associateBy { it.id }
            Monospace.applyLine(listOf(Monospace.LineWord(g, null)), byId, 1.15, 1.0, Fake.metrics(st), st.xh)
        }
    }
}

/** Whatever ink there is, measured however wrongly: it is gone through in a moment, and nothing falls over. */
class AnyInkTest {
    private val at = Arb.element(0f, -5f, 100f, 101f, 250f, 1e6f, -1e6f, Float.MIN_VALUE)
    private val point = arbitrary { dev.voidfemme.ink.InkPoint(at.bind() + Arb.int(-40..40).bind(), at.bind() + Arb.int(-40..40).bind(), Arb.element(0f, 0.5f, 1f).bind(), 0f, 0f, Arb.int(0..5000).bind().toLong()) }
    private val stroke = arbitrary { InkStroke(Arb.list(point, 0..Arb.element(1, 2, 30).bind()).bind(), 0, Arb.element(0f, 4f).bind()) }
    private val word = arbitrary {
        DocWord(Doc.newId(), Arb.list(stroke, 0..3).bind(), Arb.list(stroke, 0..2).bind(),
            LineMetrics(Line(Arb.numericDouble(-3.0, 3.0).bind(), 300.0), Arb.element(0.0, 1.0, 20.0, 500.0).bind(), Arb.numericDouble(-1.0, 1.0).bind(), true),
            Arb.element("", " ", "a", "nun", "don't", "\"Well,", "192.146", "...", "m m").bind().let { WordText(it, "en-US", 0.3, confirmed = true) })
    }
    private val library = Fake.library("iunmle")
    private val all = CleanupSettings(0.6, 0.5, 0.28, 0.15, 0.4, monospace = 1.0)

    @Test(timeout = 60_000) fun nothingFallsOverOrGoesOnForever() = runBlocking<Unit> {
        checkAll(PropTestConfig(seed = 192146, iterations = 300), word) { w ->
            val t0 = System.nanoTime(); val g = w.group; val text = w.text!!.text!!
            val said = "${w.metrics} \"$text\" ${g.strokes.map { s -> s.points.size to s.extent.toList() }}"
            val out = runCatching {
                Cleanup.apply(g.strokes, all, PageLayout(listOf(TextLine(listOf(g), w.metrics)), emptyList(), emptyList()), StyleTarget(20.0, 0.1, 1.0, 0.5))
            }.getOrElse { throw AssertionError("cleanup: $said", it) }
            assertEquals(said, g.strokes.map { it.points.size }, out.map { it.points.size })
            runCatching {
                val ink = WordInk.forText(g, w.metrics, text); val a = Aligner.align(ink, text, library)
                Monospace.applyLine(listOf(Monospace.LineWord(g, a, ink.strokes)), out.associateBy { it.id }, 1.15, 1.0, w.metrics, 20.0)
                LeadIn.trim(g.strokes, w.metrics.xHeight); WordInk.from(g, w.metrics); WordInk.withSymbols(g, w.metrics); Splitter.breaks(g, w.metrics, listOf("a", "nun"), library)
            }.onFailure { throw AssertionError("letters: $said", it) }
            val ms = (System.nanoTime() - t0) / 1e6
            assertTrue("$ms ms: $said", ms < 2000)
        }
    }
}

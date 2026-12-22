package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Punctuation and symbols next to words: found in the ink, told apart by where they sit. */
class SymbolTest {
    private val xh = 40.0
    private val base = 300.0
    private var id = 5000L
    private var time = 50_000L

    /** A stroke through points given as (x px, height in x-heights above the baseline). */
    private fun mark(vararg pts: Pair<Double, Double>): InkStroke {
        val out = ArrayList<InkPoint>()
        for (i in pts.indices) {
            val (x, h) = pts[i]
            out.add(InkPoint(x.toFloat(), (base - h * xh).toFloat(), 0.5f, 0f, 0f, time))
            time += 8
            if (i + 1 < pts.size) {
                // fill in so it's a real stroke, not two points
                val (x2, h2) = pts[i + 1]
                for (k in 1 until 6) {
                    val f = k / 6.0
                    out.add(InkPoint((x + (x2 - x) * f).toFloat(), (base - (h + (h2 - h) * f) * xh).toFloat(), 0.5f, 0f, 0f, time)); time += 8
                }
            }
        }
        if (out.size == 1) out.add(out[0].copy(x = out[0].x + 1f, timeMs = time))
        return InkStroke(out, 0, 4f, id++)
    }

    private fun dot(x: Double, h: Double) = mark(x to h)
    private fun written(text: String) = Fake.word(text, Fake.Style(originX = 100.0, baseY = base, xh = xh, seed = 4)).strokes
    private fun right(strokes: List<InkStroke>) = strokes.maxOf { s -> s.points.maxOf { it.x.toDouble() } }
    private fun left(strokes: List<InkStroke>) = strokes.minOf { s -> s.points.minOf { it.x.toDouble() } }

    /** Everything as one word, the way a prompt or a single reading treats it. */
    private fun group(strokes: List<InkStroke>): Pair<WordGroup, LineMetrics> {
        val layout = Layout.analyze(strokes.map { it.withPoints(it.points, it.tags + (Tags.KIND to Tags.TEXT)) })
        val words = layout.lines.flatMap { it.words }
        return WordGroup(words.flatMap { it.main }.sortedBy { it.points.first().timeMs }, words.flatMap { it.minor }) to layout.lines.first().metrics
    }

    private fun align(strokes: List<InkStroke>, text: String): WordAlignment {
        val (g, m) = group(strokes)
        return Aligner.align(WordInk.forText(g, m, text), text, null)
    }

    private fun found(a: WordAlignment, c: Char) = a.letters.first { it.char == c }.status != LetterStatus.MISSING

    @Test fun punctuationAfterAWordIsFound() {
        val w = written("help")
        val r = right(w)
        val period = align(w + dot(r + 14, 0.05), "help.")
        assertTrue("period", found(period, '.'))
        assertEquals("letters all there", 0, period.letters.count { it.char != '.' && it.status == LetterStatus.MISSING })
        val comma = align(w + mark(r + 16 to 0.2, r + 12 to -0.35), "help,")
        assertTrue("comma", found(comma, ','))
        val bang = align(w + mark(r + 16 to 1.6, r + 14 to 0.4) + dot(r + 14, 0.05), "help!")
        assertTrue("exclamation mark", found(bang, '!'))
    }

    @Test fun aDotOverAnIStaysItsDot() {
        val w = written("nine")
        val iDot = w.drop(1)   // the fake writer adds the i's dot as its own stroke
        val period = dot(right(w) + 14, 0.05)
        val (g, m) = group(w + period)
        val ink = WordInk.withSymbols(g, m)
        assertTrue("i's dot stays a mark", ink.marks!!.map { it.id }.containsAll(iDot.map { it.id }))
        assertTrue("the period is ink of its own", ink.strokes.any { it.id == period.id })
        assertTrue(found(Aligner.align(ink, "nine.", null), '.'))
    }

    @Test fun whereAMarkSitsSaysWhichItIs() {
        val w = written("help")
        val r = right(w)
        val cases = mapOf(
            "help." to dot(r + 14, 0.05),
            "help'" to mark(r + 14 to 1.6, r + 12 to 1.1),
            "help-" to mark(r + 10 to 0.5, r + 30 to 0.5),
        )
        val readings = cases.keys.mapIndexed { i, t -> Reading(t, "en-US", i) }
        for ((want, m) in cases) {
            val (g, metrics) = group(w + m)
            val c = Reader.choose(WordInk.from(g, metrics), readings, null, maxScore = 99.0, symbolInk = { WordInk.withSymbols(g, metrics) })
            assertEquals(want, c?.reading?.text)
        }
    }

    @Test fun bracketsAroundAWordAreFound() {
        val w = written("help")
        val l = left(w)
        val r = right(w)
        val open = mark(l - 4 to 1.6, l - 16 to 0.55, l - 4 to -0.5)
        val close = mark(r + 6 to 1.6, r + 18 to 0.55, r + 6 to -0.5)
        val a = align(listOf(open) + w + close, "(help)")
        assertTrue("(", found(a, '('))
        assertTrue(")", found(a, ')'))
    }

    @Test fun lettersOnlyReadingsUseTheWordAsBefore() {
        val w = written("help")
        val (g, m) = group(w + dot(right(w) + 14, 0.05))
        val plain = WordInk.from(g, m)
        val c = Reader.choose(plain, listOf(Reading("help", "en-US", 0)), null, maxScore = 99.0, symbolInk = { WordInk.withSymbols(g, m) })
        assertSame(plain, c!!.ink)
        val s = Reader.choose(plain, listOf(Reading("help.", "en-US", 0)), null, maxScore = 99.0, symbolInk = { WordInk.withSymbols(g, m) })
        assertNotEquals(plain, s!!.ink)
    }

    @Test fun oneCrossOverTwoLettersIsShared() {
        // the dots left off, and one bar drawn across both i's instead, the way "tt" gets one cross
        val w = Fake.word("minim", Fake.Style(originX = 100.0, baseY = base, xh = xh, seed = 6)).strokes.take(1)
        val l = left(w)
        val r = right(w)
        val bar = mark(l + 0.25 * (r - l) to 1.15, l + 0.75 * (r - l) to 1.1)
        val (g, m) = group(w + bar)
        val ink = WordInk.from(g, m)
        val a = Aligner.align(ink, "minim", null)
        val owners = Aligner.markOwners(ink, a, listOf(bar))
        val iLetters = a.letters.indices.filter { a.letters[it].char == 'i' }
        assertEquals("both i's get part of the bar", iLetters.toSet(), owners.keys.filter { owners[it]!!.isNotEmpty() }.toSet())
        // each part sits over its own i
        for (i in iLetters) {
            val seg = ink.segment(a.letters[i].start, a.letters[i].end)
            val mid = (seg.minOf { it.x } + seg.maxOf { it.x }) / 2
            val part = owners.getValue(i).single().points.map { ink.normalize(Vec(it.x.toDouble(), it.y.toDouble())).x }
            val other = iLetters.first { it != i }.let { o -> ink.segment(a.letters[o].start, a.letters[o].end).let { (it.minOf { p -> p.x } + it.maxOf { p -> p.x }) / 2 } }
            assertTrue("part of the bar over i #$i", part.all { kotlin.math.abs(it - mid) <= kotlin.math.abs(it - other) })
        }
        assertEquals("nothing lost or doubled", bar.points.size, owners.values.flatten().sumOf { it.points.size })
    }

    @Test fun aLongThinBarCountsAsAMark() {
        val bar = mark(100.0 to 1.1, 210.0 to 1.1)   // about 2.75 letters long
        assertTrue(Marks.small(listOf(bar), xh))
        assertTrue("but not a whole word", !Marks.small(written("help"), xh))
    }
}

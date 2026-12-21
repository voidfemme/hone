package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quotation marks go in with the word they're written beside, on that side, in order. */
class QuoteMarksTest {
    private val xh = 40.0

    private fun word(text: String, x: Double, t: Long = 0): InkStroke {
        val s = Fake.word(text, Fake.Style(originX = x, xh = xh, slantDeg = 0.0)).strokes.first()
        return s.withPoints(s.points.map { it.copy(timeMs = it.timeMs + t) })
    }

    /** One tick of a quote: a short upright stroke at [x], its bottom [bottom] px above the baseline (300). */
    private fun tick(x: Double, bottom: Double = 1.0 * xh, height: Double = 0.6 * xh) =
        Fake.line(x, 300 - bottom - height, x + 2, 300 - bottom)

    /** A quote's two ticks, the first at [x]. */
    private fun quote(x: Double, bottom: Double = 1.0 * xh, height: Double = 0.6 * xh) =
        listOf(tick(x, bottom, height), tick(x + 0.3 * xh, bottom, height))

    private fun box(s: List<InkStroke>) = Box.of(s.flatMap { it.points.vecs() })!!

    private fun order(items: List<DocItem>, s: InkStroke) =
        items.indexOfFirst { it is DocWord && (it.main + it.minor).any { m -> m.id == s.id } }

    @Test fun quotesTakenInWithTheirWordsComeOutInOrder() {
        val nun = word("nun", 100.0)
        val mum = word("mum", 100.0 + 5 * xh)
        val open = quote(100.0 - 0.9 * xh, height = 0.9 * xh)
        val close = quote(box(listOf(mum)).maxX + 0.3 * xh, height = 0.9 * xh)
        val ink = open + nun + mum + close
        for (lift in listOf(true, false)) {
            val items = Doc.capture(ink, params = LayoutParams(minUnit = 0.9 * xh, liftMarks = lift))
            val inOrder = open.all { order(items, it) <= order(items, nun) } && close.all { order(items, it) >= order(items, mum) }
            // before: the quotes made a line of their own, which went in ahead of both words
            assertEquals("lift=$lift", lift, inOrder)
        }
        val items = Doc.capture(ink, params = LayoutParams(minUnit = 0.9 * xh))
        assertEquals("all on one line", 1, Layout.analyze(ink, LayoutParams(minUnit = 0.9 * xh)).lines.size)
        assertTrue(items.all { it is DocWord })
    }

    @Test fun aRealLineAboveIsNotLifted() {
        // a short word written a line above: it stays its own line, before the line below
        val top = Fake.word("nun", Fake.Style(originX = 100.0, baseY = 300.0 - 2.6 * xh, xh = xh, slantDeg = 0.0)).strokes.first()
        val below = word("mum", 100.0)
        val lay = Layout.analyze(listOf(top, below), LayoutParams(minUnit = 0.9 * xh))
        assertEquals(2, lay.lines.size)
    }

    @Test fun aLateOpeningQuoteGoesToTheHeldWordAfterIt() {
        val nun = word("nun", 100.0)
        val mum = word("mum", 100.0 + 6 * xh, 3000)
        val held = listOf(listOf(nun), listOf(mum))
        // written last, a little before "mum": a quote taller than a dot, which went nowhere before
        val t = tick(box(listOf(mum)).minX - 0.6 * xh)
        assertFalse(HeldWords.isMark(t, xh))
        assertEquals(QuoteMarks.Side.BEFORE, HeldWords.quoteSide(listOf(mum), t, xh))
        assertEquals(1, HeldWords.ownerPiece(held, t, xh))
        assertEquals(1, HeldWords.pieceFor(held, emptyList(), t, xh))
        // and it's never far from the word it opens
        assertFalse(HeldWords.far(listOf(mum), t, xh))
    }

    @Test fun aLateClosingQuoteGoesToAnOlderHeldWord() {
        val nun = word("nun", 100.0)
        val mum = word("mum", 100.0 + 6 * xh, 3000)
        val t = tick(box(listOf(nun)).maxX + 1.1 * xh)
        assertEquals(0, HeldWords.pieceFor(listOf(listOf(nun), listOf(mum)), emptyList(), t, xh))
    }

    @Test fun aQuoteJustAfterTheNewestWordWaitsForTheNextWord() {
        val nun = word("nun", 100.0)
        val (a, b) = quote(box(listOf(nun)).maxX + 0.5 * xh)
        assertNull(HeldWords.pieceFor(listOf(listOf(nun)), emptyList(), a, xh))
        // its second tick stays with the first
        assertTrue(HeldWords.quoteWith(listOf(a), b, xh))
        assertNull(HeldWords.pieceFor(listOf(listOf(nun)), listOf(a), b, xh))
    }

    @Test fun periodsAndDotsStillGoWithTheirWords() {
        val nun = word("nun", 100.0)
        val nb = box(listOf(nun))
        // a period just after the word, on the baseline: not a quote, goes with it as before
        val period = Fake.line(nb.maxX + 0.3 * xh, 298.0, nb.maxX + 0.3 * xh + 3, 300.0)
        assertNull(HeldWords.quoteSide(listOf(nun), period, xh))
        assertEquals(0, HeldWords.pieceFor(listOf(listOf(nun)), emptyList(), period, xh))
        // an i's dot over the word
        val dot = Fake.line(nb.centerX, 300 - 1.6 * xh, nb.centerX + 2, 300 - 1.6 * xh + 2)
        assertEquals(0, HeldWords.pieceFor(listOf(listOf(nun)), emptyList(), dot, xh))
    }

    @Test fun theNextWordCloseAfterTheQuoteIsOpenedByIt() {
        val nun = word("nun", 100.0)
        val q = quote(box(listOf(nun)).maxX + 0.9 * xh)
        val next = word("mum", box(q).maxX + 0.2 * xh, 4000)
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(nun))
        val pending = ArrayList(q)
        assertTrue(HeldWords.placeWaitingQuote(held, pending, next, xh))
        assertEquals(q, pending)
        assertEquals(listOf(nun), held.single())
    }

    @Test fun aQuoteHuggingTheWordBeforeClosesIt() {
        val nun = word("nun", 100.0)
        val q = quote(box(listOf(nun)).maxX + 0.15 * xh)
        val next = word("mum", box(q).maxX + 1.0 * xh, 4000)
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(nun))
        val pending = ArrayList(q)
        assertTrue(HeldWords.placeWaitingQuote(held, pending, next, xh))
        assertTrue(pending.isEmpty())
        assertEquals(listOf(nun) + q, held.single())
    }

    @Test fun aQuoteHeldOnItsOwnJoinsTheWordItOpens() {
        // written after a pause: the quote waits on screen as a piece of its own
        val nun = word("nun", 100.0)
        val q = quote(box(listOf(nun)).maxX + 0.9 * xh)
        val next = word("mum", box(q).maxX + 0.2 * xh, 4000)
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(nun), q.toMutableList())
        val pending = ArrayList<InkStroke>()
        assertTrue(HeldWords.placeWaitingQuote(held, pending, next, xh))
        assertEquals(q, pending)
        assertEquals(1, held.size)
    }

    @Test fun aQuoteStartingANewLineOpensItsWord() {
        val nun = word("nun", 100.0)
        val q = quote(100.0, bottom = 1.0 * xh - 3 * xh)
        val next = Fake.word("mum", Fake.Style(originX = 100.0 + 0.6 * xh, baseY = 300.0 + 3 * xh, xh = xh, slantDeg = 0.0)).strokes.first()
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(nun), q.toMutableList())
        val pending = ArrayList<InkStroke>()
        assertTrue(HeldWords.placeWaitingQuote(held, pending, next, xh))
        assertEquals(q, pending)
    }

    @Test fun aQuoteNobodyFollowedClosesTheWordBefore() {
        val nun = word("nun", 100.0)
        val q = quote(box(listOf(nun)).maxX + 0.9 * xh)
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(nun), q.toMutableList())
        HeldWords.closeWaitingQuote(held, ArrayList(), xh)
        assertEquals(listOf(listOf(nun) + q), held)
    }

    @Test fun aLetterIsNeverAWaitingQuote() {
        // a one-letter word ("a") held on its own, then the next word: nothing moves
        val a = word("a", 100.0)
        val nun = word("nun", 100.0 + 2 * xh, 3000)
        val held = mutableListOf<MutableList<InkStroke>>(mutableListOf(word("mum", 100.0 - 4 * xh)), mutableListOf(a))
        assertFalse(HeldWords.placeWaitingQuote(held, ArrayList(), nun, xh))
        assertEquals(2, held.size)
    }

    @Test fun aLateQuoteFitsOntoAWordAlreadyIn() {
        val nun = word("nun", 100.0)
        val wb = box(listOf(nun))
        val metrics = Fake.metrics(Fake.Style(originX = 100.0, xh = xh, slantDeg = 0.0))
        // written twice the size the word's ink is at
        val q = quote(500.0, height = 1.2 * xh).map { s -> s.withPoints(s.points.map { it.copy(x = it.x * 2, y = it.y * 2) }) }
        val before = box(QuoteMarks.fitTo(q, wb, metrics.baseline, xh, QuoteMarks.Side.BEFORE, 2 * xh))
        assertTrue(before.maxX < wb.minX && wb.minX - before.maxX < 0.5 * xh)
        assertEquals(300 - 1.1 * xh, before.maxY, 1.0)
        assertEquals(1.2 * xh, before.height, 2.0)
        val after = box(QuoteMarks.fitTo(q, wb, metrics.baseline, xh, QuoteMarks.Side.AFTER, 2 * xh))
        assertTrue(after.minX > wb.maxX && after.minX - wb.maxX < 0.5 * xh)
    }
}

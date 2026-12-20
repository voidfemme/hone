package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Holding the last few words on screen until their dots and crosses are in. */
class HeldWordsTest {
    private val xh = 40.0

    /** A word written starting at [x], at time [t] ms; its i dots split off (returned second). */
    private fun word(text: String, x: Double, t: Long): Pair<InkStroke, List<InkStroke>> {
        val w = Fake.word(text, Fake.Style(originX = x, xh = xh))
        val shifted = w.strokes.map { s -> s.withPoints(s.points.map { it.copy(timeMs = it.timeMs + t) }) }
        return shifted.first() to shifted.drop(1)
    }

    private fun later(s: InkStroke, t: Long) = InkStroke(s.points.map { it.copy(timeMs = it.timeMs + t) }, s.color, s.width, InkStroke.nextId(), s.tags)

    @Test fun aDotAboveATallWordIsNeverFar() {
        val (body, dots) = word("lil", 100.0, 0)
        // measured in letters half the size you write at, this dot used to count as far away
        assertFalse(HeldWords.far(listOf(body), dots.single(), xh))
        assertTrue(HeldWords.nearPending(listOf(body), dots.single(), xh))
    }

    @Test fun anotherLineIsFar() {
        val (a, _) = word("nun", 100.0, 0)
        val (b, _) = word("nun", 100.0, 5000)
        val below = b.withPoints(b.points.map { it.copy(y = it.y + (3 * xh).toFloat()) })
        assertTrue(HeldWords.far(listOf(a), below, xh))
    }

    @Test fun aLateDotGoesToTheWaitingWordItIsOn() {
        val (first, dots) = word("lil", 100.0, 0)
        val rest = listOf("nun", "mum").mapIndexed { i, t -> word(t, 100.0 + (i + 1) * 6.0 * xh, (i + 1) * 3000L).first }
        val pieces = listOf(listOf(first)) + rest.map { listOf(it) }
        // the dot comes after two more words: it's still beside its word, which still waits
        val dot = later(dots.single(), 9000)
        assertEquals(0, HeldWords.ownerPiece(pieces, dot, xh))
    }

    @Test fun overlappingWordsTheCloserWins() {
        val (a, _) = word("nun", 100.0, 0)
        val (b, dots) = word("lil", 100.0 + 3.6 * xh, 3000)
        assertEquals(1, HeldWords.ownerPiece(listOf(listOf(a), listOf(b)), dots.single(), xh))
    }

    @Test fun aMarkAwayFromEveryWaitingWordHasNoPiece() {
        val (a, dots) = word("lil", 100.0, 0)
        val (b, _) = word("nun", 100.0 + 12 * xh, 3000)
        val away = dots.single().withPoints(dots.single().points.map { it.copy(x = it.x + (6 * xh).toFloat()) })
        assertNull(HeldWords.ownerPiece(listOf(listOf(a), listOf(b)), away, xh))
        // and a letter is never a mark
        assertNull(HeldWords.ownerPiece(listOf(listOf(a)), b, xh))
    }

    @Test fun writingGoesInUnlessTheWritingStripIsOpen() {
        // the bug: the tray's strip of keys was taken for the writing strip, so all writing waited for Put in
        assertEquals(HeldWords.Next.HOLD, HeldWords.next(writingStripOpen = false, rewriting = false, doodle = false, holdWords = 3))
        assertEquals(HeldWords.Next.GO_IN, HeldWords.next(writingStripOpen = false, rewriting = false, doodle = false, holdWords = 0))
        assertEquals(HeldWords.Next.GO_IN, HeldWords.next(writingStripOpen = false, rewriting = false, doodle = true, holdWords = 3))
        assertEquals(HeldWords.Next.PUT_IN, HeldWords.next(writingStripOpen = true, rewriting = false, doodle = false, holdWords = 3))
        assertEquals(HeldWords.Next.DONE, HeldWords.next(writingStripOpen = true, rewriting = true, doodle = false, holdWords = 3))
    }
}

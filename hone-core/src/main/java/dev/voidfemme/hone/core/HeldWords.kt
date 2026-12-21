package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke

/**
 * Writing held on screen, where you wrote it, until the last few words have had their
 * dots and crosses. What you write before each short pause is one piece (a word, or a
 * few written close together), as before; now the last few pieces stay on screen
 * instead of going straight in, and a dot or cross written later goes to the piece it's
 * on. The oldest piece goes in when one too many wait; all of them go in after a longer
 * pause, when you write somewhere else, or when you do anything other than write.
 * Pieces go in one at a time, so words written close together are still told apart by
 * the pause between them, as before.
 *
 * Everything here measures in [xh], the size you write at (not the document's letter
 * size, which is often half that: a dot above a word used to look "far away" from it
 * when measured in the document's letters, and pushed the word in on its own).
 */
object HeldWords {

    /** A dot, tick or short bar: what's added to a word after it's written. */
    fun isMark(s: InkStroke, xh: Double): Boolean = Marks.small(listOf(s), xh)

    /**
     * Whether mark [s] sits on or just beside one of the waiting words: above it as far
     * as an i's dot or a t's cross goes, or a little past either end of it (a cross
     * often starts before the t; a period follows the word).
     */
    fun nearPending(pending: List<InkStroke>, s: InkStroke, xh: Double): Boolean {
        val n = Box.of(s.points.vecs()) ?: return false
        return pending.any { p ->
            if (p.isDoodle() || isMark(p, xh)) return@any false
            val b = Box.of(p.points.vecs()) ?: return@any false
            n.centerX in (b.minX - 0.6 * xh)..(b.maxX + 0.9 * xh) && n.centerY in (b.minY - 1.4 * xh)..(b.maxY + 0.6 * xh)
        }
    }

    /**
     * Whether [s] starts something new, away from the waiting ink: on another line,
     * well to one side, or a drawing after writing (or writing after a drawing). A mark
     * on a waiting word is never far, however tall the word's letters are.
     */
    fun far(pending: List<InkStroke>, s: InkStroke, xh: Double): Boolean {
        if (pending.isEmpty()) return false
        if (s.isDoodle() != pending.last().isDoodle()) return true
        if (!s.isDoodle() && isMark(s, xh) && nearPending(pending, s, xh)) return false
        if (quoteSide(pending, s, xh) != null) return false
        val b = Box.of(pending.flatMap { it.points.vecs() }) ?: return false
        val n = Box.of(s.points.vecs()) ?: return false
        val apart = maxOf(n.minX - b.maxX, b.minX - n.maxX)
        // the line the waiting words sit on: the middle of their letters, not their ascenders
        val body = pending.filter { !it.isDoodle() && !isMark(it, xh) }
        val mid = if (body.isEmpty()) b.centerY else median(body.flatMap { st -> st.points.map { it.y.toDouble() } })
        val nMid = if (isMark(s, xh)) n.centerY else median(s.points.map { it.y.toDouble() })
        return apart > 4 * xh || kotlin.math.abs(nMid - mid) > 2.2 * xh
    }

    /**
     * Which of the [pieces] waiting on screen (each what you wrote before a pause: a
     * word, or a few close together) mark [s] belongs to: the one it's written on or
     * just beside, the closest if it could be more than one, the newest on a tie. Null
     * if it's near none of them.
     */
    fun ownerPiece(pieces: List<List<InkStroke>>, s: InkStroke, xh: Double): Int? {
        if (s.isDoodle()) return null
        val mark = isMark(s, xh)
        if (!mark && !QuoteMarks.tick(s, xh)) return null
        val n = Box.of(s.points.vecs()) ?: return null
        var best: Int? = null
        var bestD = Double.MAX_VALUE
        pieces.forEachIndexed { i, piece ->
            // a dot or cross on or beside it; or a quote just before or after it (taller than a dot can be)
            if (!(mark && nearPending(piece, s, xh)) && quoteSide(piece, s, xh) == null) return@forEachIndexed
            val body = piece.filter { !it.isDoodle() && !isMark(it, xh) }
            val b = Box.of(body.flatMap { it.points.vecs() }) ?: return@forEachIndexed
            // across: how far outside the letters; up and down: only past an i's dot counts
            val d = maxOf(0.0, b.minX - n.centerX, n.centerX - b.maxX) +
                0.25 * maxOf(0.0, b.minY - n.centerY, n.centerY - b.maxY)
            if (d <= bestD) { bestD = d; best = i }
        }
        return best
    }

    /**
     * Where mark [s] goes when [held] pieces wait on screen and [pending] is being
     * written: null if it goes with [pending] as usual (it's on the word you're
     * writing, or on none of the held ones), else the index of the held piece it's on.
     */
    fun pieceFor(held: List<List<InkStroke>>, pending: List<InkStroke>, s: InkStroke, xh: Double): Int? {
        if (held.isEmpty() || s.isDoodle()) return null
        if (!isMark(s, xh) && !QuoteMarks.tick(s, xh)) return null
        if (pending.isNotEmpty() && nearPending(pending, s, xh)) return null
        // the second tick of a quote that's waiting to see which word it goes with stays with the first
        if (pending.isNotEmpty() && quoteWith(pending, s, xh)) return null
        val i = ownerPiece(held, s, xh) ?: return null
        // just after the newest word, with nothing written since: it may be a quote that opens
        // the next word, so it waits for that ([placeWaitingQuote]) instead of closing this one now
        if (pending.isEmpty() && i == held.lastIndex && quoteSide(held[i], s, xh) == QuoteMarks.Side.AFTER) return null
        return i
    }

    /** The letters of a piece: not its dots and crosses, not drawings. */
    private fun body(piece: List<InkStroke>, xh: Double) = piece.filter { !it.isDoodle() && !isMark(it, xh) && it.points.isNotEmpty() }

    /**
     * Which side of [piece]'s letters [s] sits on as a quotation mark (a tick up at the
     * top, just before the first letter or just after the last), or null if it isn't one.
     */
    fun quoteSide(piece: List<InkStroke>, s: InkStroke, xh: Double): QuoteMarks.Side? = quoteSide(piece, listOf(s), xh)

    fun quoteSide(piece: List<InkStroke>, ticks: List<InkStroke>, xh: Double): QuoteMarks.Side? {
        val letters = body(piece, xh).filter { it !in ticks }
        if (letters.isEmpty() || !QuoteMarks.high(ticks, letters, xh)) return null
        val q = Box.of(ticks.flatMap { it.points.vecs() }) ?: return null
        val b = Box.of(letters.flatMap { it.points.vecs() }) ?: return null
        return QuoteMarks.side(q, b, xh)
    }

    /** Whether [pending] is only quote ticks and [s] is another tick right beside them. */
    fun quoteWith(pending: List<InkStroke>, s: InkStroke, xh: Double): Boolean {
        if (pending.size >= 4 || !QuoteMarks.tick(s, xh) || pending.any { !QuoteMarks.tick(it, xh) }) return false
        val q = Box.of(pending.flatMap { it.points.vecs() }) ?: return false
        val n = Box.of(s.points.vecs()) ?: return false
        return n.minX - q.maxX <= 0.8 * xh && q.minX - n.maxX <= 0.8 * xh && n.minY - q.maxY <= 0.5 * xh && q.minY - n.maxY <= 0.5 * xh
    }

    /**
     * A quote written just after the newest word waits (on its own, being written or held)
     * until the next writing ([next], its first stroke) shows which word it goes with
     * ([QuoteMarks.closesPrevious]): closing the word before, it joins that word's piece;
     * opening the new writing, it's written with it (moved into [pending] if it was held).
     * Returns whether a waiting quote was settled.
     */
    fun placeWaitingQuote(held: MutableList<MutableList<InkStroke>>, pending: MutableList<InkStroke>, next: InkStroke, xh: Double): Boolean {
        if (next.isDoodle() || isMark(next, xh) || QuoteMarks.tick(next, xh) && quoteWith(pending, next, xh)) return false
        val inPending = pending.isNotEmpty()
        val quote: List<InkStroke> = if (inPending) pending else held.lastOrNull() ?: return false
        if (quote.isEmpty() || quote.size > 4 || quote.any { !QuoteMarks.tick(it, xh) || it.isDoodle() }) return false
        val prev = if (inPending) held.lastOrNull() else held.getOrNull(held.size - 2)
        val prevSide = prev?.let { quoteSide(it, quote, xh) }
        val q = Box.of(quote.flatMap { it.points.vecs() }) ?: return false
        val n = Box.of(next.points.vecs()) ?: return false
        // another mark up at the quote's height (a second quote) isn't the next word
        if (QuoteMarks.tick(next, xh) && n.maxY <= q.maxY + 0.5 * xh) return false
        val prevBox = prev?.takeIf { prevSide == QuoteMarks.Side.AFTER }?.let { p -> Box.of(body(p, xh).flatMap { it.points.vecs() }) }
        if (prevBox != null && QuoteMarks.closesPrevious(q, prevBox, n, xh)) {
            prev.addAll(quote)
            if (inPending) pending.clear() else held.removeAt(held.lastIndex)
            return true
        }
        // high on the line the new writing starts, and before it: it opens it
        if (!inPending && prevBox == null && !QuoteMarks.high(quote, listOf(next), xh)) return false
        if (!QuoteMarks.closesPrevious(q, prevBox, n, xh) && n.minX >= q.centerX - 0.2 * xh) {
            if (!inPending) pending.addAll(held.removeAt(held.lastIndex))
            return true
        }
        return false
    }

    /**
     * Before everything goes in: a quote still waiting to see if it opens the next word
     * (nothing came after it) closes the word before it, so it goes in on that word's
     * side, not on its own after it at the cursor.
     */
    fun closeWaitingQuote(held: MutableList<MutableList<InkStroke>>, pending: MutableList<InkStroke>, xh: Double) {
        val inPending = pending.isNotEmpty()
        val quote: List<InkStroke> = if (inPending) pending else held.lastOrNull() ?: return
        if (quote.isEmpty() || quote.size > 4 || quote.any { !QuoteMarks.tick(it, xh) || it.isDoodle() }) return
        val prev = (if (inPending) held.lastOrNull() else held.getOrNull(held.size - 2)) ?: return
        if (quoteSide(prev, quote, xh) != QuoteMarks.Side.AFTER) return
        prev.addAll(quote)
        if (inPending) pending.clear() else held.removeAt(held.lastIndex)
    }

    /** What happens to new writing after a stroke. */
    enum class Next {
        /** Waits on screen until Put in (writing in the writing strip). */
        PUT_IN,
        /** Waits for Done (re-writing a selection). */
        DONE,
        /** After a short pause it's held on screen with the last few words. */
        HOLD,
        /** After a short pause it goes in. */
        GO_IN,
    }

    /**
     * Where a stroke's ink goes next. [writingStripOpen] is the writing strip (the band with
     * Put in), not the tray's strip of keys, which is always there: mixing the two up kept
     * all writing on screen until the app was paused.
     */
    fun next(writingStripOpen: Boolean, rewriting: Boolean, doodle: Boolean, holdWords: Int): Next = when {
        rewriting -> Next.DONE
        writingStripOpen -> Next.PUT_IN
        !doodle && holdWords > 0 -> Next.HOLD
        else -> Next.GO_IN
    }

    private fun median(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        return s[s.size / 2]
    }
}

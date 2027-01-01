package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A word and its letters: which marks are whose, and what changing one does to the others. */
class FormsTest {
    private fun line(x0: Double, y0: Double, x1: Double, y1: Double, n: Int = 11) = (0 until n).map { Vec(x0 + (x1 - x0) * it / (n - 1), y0 + (y1 - y0) * it / (n - 1)) }
    /** "tat": a stem, an a, a stem, and one long cross over all of it. */
    private val stem = line(0.0, -2.0, 0.2, 0.0); private val a = line(0.6, -1.0, 1.4, 0.0); private val stem2 = line(2.0, -2.0, 2.2, 0.0); private val cross = line(-0.4, -1.4, 2.6, -1.4, 31)
    private fun tat() = Recording("tat", listOf(stem, a, stem2, cross), WordCut(listOf(0, 1, 2, 3), listOf(0, 11, 22, 33), listOf(setOf(0), setOf(1), setOf(2), emptySet())))
    private fun Recording.whose() = (0 until pieces).map { owners(it) }

    @Test fun oneDashBelongsToEveryTThatClaimsIt() {
        val r = tat().linked(3, 0).linked(3, 2)
        assertEquals(setOf(0, 2), r.owners(3))
        val (_, one) = r.letter(0)!!; val (_, two) = r.letter(2)!!
        assertEquals(1, one.size); assertEquals(1, two.size); assertTrue(r.letter(1)!!.second.isEmpty())
        // each has the part that lies by it, and between them they have all of it
        assertEquals(cross.size, one[0].size + two[0].size)
        assertTrue(one[0].all { it.x < 1.2 }); assertTrue(two[0].all { it.x > -1.2 })
        // let go by one, the other has it whole
        assertEquals(cross.size, r.linked(3, 2).letter(0)!!.second[0].size)
    }

    @Test fun aBoundaryMovesPartwayThroughAStrokeAndPushesNobodyOut() {
        val r = tat().moved(1, 5)
        assertEquals(listOf(0, 5, 22, 33), r.cut.at); assertEquals(listOf(11, 22, 33), r.lifts)
        assertEquals("the rest of the stem went to the a", 2, r.paths(1).size)
        // the ink goes on to where the next begins
        assertEquals(stem.subList(0, 6), r.paths(0)[0])
        assertEquals(21, tat().moved(1, 99).start(1)); assertEquals(1, tat().moved(1, -4).start(1))
    }

    @Test fun piecesAreCutInTwoAndJoined() {
        val r = tat().moved(1, 5)
        assertEquals("at the lift in it", 11, r.middle(1))
        val two = r.divided(1); assertEquals(listOf(0, 5, 11, 22, 33), two.cut.at); assertEquals(setOf(1), two.owners(2))
        assertEquals(r.cut, two.joined(2).cut); assertEquals(16, tat().middle(1))
    }

    @Test fun strokesAreTakenOutAndRearrangedWithWhatIsOnThem() {
        val r = tat().moved(1, 5).linked(3, 0)
        val gone = r.without(3); assertEquals(3, gone.strokes.size); assertEquals(listOf(0, 5, 22), gone.cut.at); assertTrue(gone.letter(0)!!.second.isEmpty())
        // the stem's end and the a were one piece; with the cross put between, they are two of the same letter
        val first = r.rearranged(3, 1); assertEquals(listOf(0, 3, 1, 2), first.cut.order)
        assertEquals(listOf(setOf(0), setOf(1), setOf(0), setOf(1), setOf(2)), first.whose())
        assertEquals(stem + cross + a + stem2, first.points); assertTrue(first.cut.fits(first.strokes))
        assertEquals("the order words are averaged in stays", r.strokes, first.strokes)
        val only = tat().without(0).without(0).without(0); assertEquals(1, only.strokes.size); assertSame(only, only.without(0))
        // a letter whose ink is gone has none
        assertNull(tat().without(1).letter(1))
    }

    @Test fun aCutIsKeptInTheFilesAndOlderLinesStillRead() {
        val lib = WordLibrary(); lib.add(WordSample("tat", tat().strokes, "hand", id = "w1", cut = tat().linked(3, 0).linked(3, 2).cut)); lib.add(WordSample("tat", tat().strokes, "old"))
        val kept = lib.samples("tat")[0]; assertTrue(kept.cut!!.fits(kept.strokes))
        // spaced anew, each piece still begins where it did
        val r = Recording("tat", kept.strokes, kept.cut!!); assertEquals(tat().whose().take(3), r.whose().take(3)); assertEquals(r.lifts, r.cut.at.drop(1))
        val back = WordLibrary.fromTsv(lib.toTsv()).samples("tat"); assertEquals(kept.cut, back[0].cut); assertEquals("w1", back[0].id); assertNull(back[1].cut); assertEquals("", back[1].id)
        val l = LetterLibrary(); l.add(LetterSample("t", Form.CURSIVE, stem, true, "hand", word = "tat", of = "w1", at = 2)); l.add(LetterSample("a", Form.CURSIVE, a, true, "hand", word = "tat", at = 1))
        val (x, y) = LetterLibrary.fromTsv(l.toTsv()).all(); assertEquals("w1" to 2, x.of to x.at); assertEquals("" to -1, y.of to y.at)
        // one that can't be right is left out, and the word stays
        val odd = lib.toTsv().lines().joinToString("\n") { it.replace(kept.cut!!.encode(), "0,1;0,99;0/1") }; assertNull(WordLibrary.fromTsv(odd).samples("tat")[0].cut); assertNull(WordCut.decode("nonsense"))
    }

    @Test fun aMarkIsOnlyAddedToWhatWasWrittenBefore() {
        // the cross written second: the first t was there, the last wasn't
        val r = tat().rearranged(3, 1); assertEquals(1, r.pieceAt(11)); assertTrue(r.later(1, 2)); assertFalse(r.later(1, 0))
        assertEquals(setOf(0), r.linked(1, 2).linked(1, 0).owners(1))
        // slid to before its letter, it lets go of that one and no other
        val both = tat().linked(3, 0).linked(3, 2)
        assertEquals(setOf(0), both.rearranged(3, 2).owners(2)); val first = both.rearranged(3, 0); assertEquals(emptySet<Int>(), first.owners(0))
        assertEquals(1, first.body(0)); assertTrue(first.letter(0)!!.second.isEmpty())
    }

    @Test fun aBarWrittenRightBeforeItsTIsPartOfIt() {
        val m = LineMetrics(Line(0.0, 0.0), 100.0, 0.0, true)
        fun ink(p: List<Vec>, t: Long) = InkStroke(p.mapIndexed { i, v -> dev.voidfemme.ink.InkPoint((v.x * 100).toFloat(), (v.y * 100).toFloat(), 0.5f, 0f, 0f, t + i) }, 0, 1f)
        val bar = ink(line(-0.6, -2.0, 0.6, -2.0), 0); val stem = ink(line(0.0, -2.0, 0.0, 0.0), 100); val a = ink(line(0.9, -1.0, 1.6, 0.0), 200)
        val w = WordInk.from(WordGroup(listOf(stem, a), listOf(bar)), m)
        val al = WordAlignment("Ta", listOf(LetterMatch('T', 0, 0, 11, 0.0, null, LetterStatus.GOOD), LetterMatch('a', 1, 11, 22, 0.0, null, LetterStatus.GOOD)), emptyList(), 0.0)
        val s = WordLibrary.sample(w, "Ta", "x", listOf(bar), al); val r = Recording("Ta", s.strokes, s.cut!!)
        assertEquals(listOf(setOf(0), setOf(1)), r.cut.owners); assertEquals("still a mark of the T", 1, r.letter(0)!!.second.size)
        assertTrue(r.letter(0)!!.first.all { kotlin.math.abs(it.x - r.letter(0)!!.first[0].x) < 0.01 })
    }

    @Test fun aLetterNotFoundIsGivenInkToSlideFrom() {
        val r = Recording("tat", listOf(stem, a, stem2), WordCut(listOf(0, 1, 2), listOf(0, 11), listOf(setOf(0), setOf(1))))
        val (f, new) = r.filled(); assertEquals(setOf(2), new); assertEquals(listOf(0, 11, 22), f.cut.at); assertEquals(setOf(2), f.owners(2))
        val none = Recording("ta", listOf(stem), WordCut(listOf(0), listOf(0), listOf(emptySet()))).filled(); assertEquals(setOf(0, 1), none.second); assertEquals(2, none.first.pieces)
        // and one that has none gets what is given to it
        val lost = tat().without(2); assertNull(lost.letter(2)); assertEquals(setOf(2), lost.linked(2, 2).owners(2))
    }

    @Test fun aBarOverTwoTsIsBothOfTheirsFromTheStart() {
        val m = LineMetrics(Line(0.0, 0.0), 100.0, 0.0, true); val ink = listOf(stem, a, stem2, cross).mapIndexed { k, p -> InkStroke(p.mapIndexed { i, v -> dev.voidfemme.ink.InkPoint((v.x * 100).toFloat(), (v.y * 100).toFloat(), 0.5f, 0f, 0f, k * 100L + i) }, 0, 1f) }
        val w = WordInk.from(WordGroup(ink.take(3), ink.drop(3)), m)
        val al = WordAlignment("tat", "tat".mapIndexed { i, c -> LetterMatch(c, i, i * 11, i * 11 + 11, 0.0, null, LetterStatus.GOOD) }, emptyList(), 0.0)
        assertEquals(listOf(setOf(0), setOf(1), setOf(2), setOf(0, 2)), WordLibrary.sample(w, "tat", "x", ink.drop(3), al).cut!!.owners)
    }

    @Test fun aLoopedStrokeIsPulledStraight() {
        val loop = (0..60).map { Vec(10 * kotlin.math.cos(it * 0.2) + it, 10 * kotlin.math.sin(it * 0.2)) }
        val f = Taut.frames(loop, Vec(0.0, 100.0), Vec(80.0, 100.0)); assertEquals(Taut.STEPS + 1, f.size)
        assertEquals(loop[0].x, f[0][0].toDouble(), 1e-3); assertEquals(80.0, f.last()[2 * Taut.POINTS - 2].toDouble(), 1e-3)
        for (i in 0 until Taut.POINTS) { assertEquals(100.0, f.last()[2 * i + 1].toDouble(), 1e-3); assertTrue(f.last()[2 * i].isFinite()) }
        // one point can't be pulled, and nothing breaks
        assertTrue(Taut.frames(listOf(Vec(1.0, 1.0), Vec(1.0, 1.0)), Vec(0.0, 0.0), Vec(9.0, 0.0)).all { p -> p.all { it.isFinite() } })
    }

    private class Two { val letters = LetterLibrary(); val words = WordLibrary(); val forms = Forms(letters, words) }

    @Test fun changingAWordChangesItsLettersAndOnlyThose() {
        val t = Two(); val r0 = tat().linked(3, 0)
        val k = t.forms.keep(WordSample("tat", r0.strokes, "hand", cut = r0.cut), r0)!!
        assertEquals(3, k.added); assertEquals(1, t.words.samples("tat").size); assertEquals(2, t.letters.samples("t").size)
        val w = t.words.samples("tat").single(); val r = t.forms.recording(w)!!
        val (t1, t2) = t.letters.samples("t"); val a1 = t.letters.samples("a").single()
        // from any of its letters, the word
        assertEquals(w to 1, t.forms.wordOf(a1)); assertEquals(w to 2, t.forms.wordOf(t2))
        // the first t ends sooner: the a has the rest, the other t is the very one it was
        val k2 = t.forms.keep(w, r.moved(1, r.start(1) - 6))!!
        assertEquals(2, k2.changed); assertEquals(0, k2.added)
        val (n1, n2) = t.letters.samples("t"); val m = t.letters.samples("a").single()
        assertTrue(n1.points.maxOf { it.y } < t1.points.maxOf { it.y }); assertEquals(t2.points, n2.points); assertNotSame(a1, m); assertEquals(1, t.words.samples("tat").size)
        assertEquals(t.words.samples("tat").single() to 1, t.forms.wordOf(m))
        // a letter left without ink goes
        val w3 = t.words.samples("tat").single(); val r3 = t.forms.recording(w3)!!
        assertEquals(1, t.forms.keep(w3, r3.linked(1, 1))!!.gone); assertTrue(t.letters.samples("a").isEmpty())
    }

    @Test fun aWordFiledElsewhereTakesItsLettersAlong() {
        val t = Two(); val r = tat(); t.forms.keep(WordSample("tat", r.strokes, "hand"), r)
        assertEquals(1, t.forms.relabel(t.words.samples("tat"), "tot"))
        assertEquals(1, t.letters.samples("o").size); assertTrue(t.letters.samples("a").isEmpty()); assertEquals(1, t.forms.wordOf(t.letters.samples("o").single())!!.second)
        assertEquals(1, t.forms.relabel(t.words.samples("tot"), "to")); assertNull(t.words.samples("to").single().cut); assertTrue(t.letters.all().all { it.of.isEmpty() })
    }

    /** Learned as the app learns, from ink on a page. */
    private fun learned(linked: Boolean): Two {
        val t = Two(); val st = Fake.Style(); val w = Fake.word("nil", st)
        val ink = WordInk.from(WordGroup(w.strokes.take(1), w.strokes.drop(1)), Fake.metrics(st)); val al = Aligner.align(ink, "nil", Fake.library("nil"))
        for (s in Fake.library("nil").all()) t.letters.add(s)
        val word = WordLibrary.sample(ink, "nil", "doc-1", w.strokes.drop(1), if (linked) al else null); t.words.add(word)
        for (s in Aligner.samples(ink, al, Form.CURSIVE, "doc-1", acceptWeak = true, marks = w.strokes.drop(1))) t.letters.add(s.copy(of = word.id))
        return t
    }

    @Test fun aWordLearnedFromAPageKnowsItsLetters() {
        val t = learned(true); val w = t.words.samples("nil").single(); val r = t.forms.recording(w)!!
        assertEquals(listOf(setOf(0), setOf(1), setOf(2), setOf(1)), r.whose())   // the dot came last, and is the i's
        val i = t.letters.samples("i").last(); assertEquals(w to 1, t.forms.wordOf(i))
        assertTrue(LetterSource.gap(i.points, r.letter(1)!!.first) < 0.05)
    }

    @Test fun oneFromBeforeIsFoundByItsInk() {
        val t = learned(false); val w = t.words.samples("nil").single(); assertNull(w.cut)
        val i = t.letters.samples("i").last(); val found = t.forms.wordOf(i); assertNotNull(found); assertEquals(1, found!!.second)
        val r = t.forms.recording(w)!!; assertEquals(setOf(1), r.owners(r.pieces - 1)); val before = t.letters.size
        val k = t.forms.keep(w, r.moved(1, r.start(1) + 4))!!
        assertEquals(2, k.changed); assertEquals("none twice", before, t.letters.size); assertTrue(t.letters.samples("l").last().of.isNotEmpty())
        assertFalse(t.words.samples("nil").single().id.isEmpty())
    }

    @Test fun lettersCanBeKeptWithoutTheirWord() {
        val t = Two(); val r = tat(); val k = t.forms.keep(WordSample("tat", r.strokes, "doc-1"), r, asWord = false)!!
        assertEquals(3, k.added); assertEquals(0, t.words.size); assertTrue(t.letters.all().all { it.of.isEmpty() && it.confirmed })
    }

    @Test fun marksWrittenInBetweenStandWhereTheyWereWritten() {
        // i, its dot, then l: the dot is before the l on the line, though it is kept after both bodies
        val m = LineMetrics(Line(0.0, 0.0), 100.0, 0.0, true)
        fun ink(p: List<Vec>, t: Long) = InkStroke(p.mapIndexed { i, v -> dev.voidfemme.ink.InkPoint((v.x * 100).toFloat(), (v.y * 100).toFloat(), 0.5f, 0f, 0f, t + i) }, 0, 1f)
        val i = ink(line(0.0, -1.0, 0.1, 0.0), 0); val dot = ink(line(0.0, -1.5, 0.03, -1.5, 3), 100); val l = ink(line(0.8, -2.0, 0.9, 0.0), 200)
        val w = WordInk.from(WordGroup(listOf(i, l), listOf(dot)), m)
        val al = WordAlignment("il", listOf(LetterMatch('i', 0, 0, 11, 0.0, null, LetterStatus.GOOD), LetterMatch('l', 1, 11, 22, 0.0, null, LetterStatus.GOOD)), emptyList(), 0.0)
        val s = WordLibrary.sample(w, "il", "x", listOf(dot), al); assertEquals(listOf(0, 2, 1), s.cut!!.order)
        assertEquals(listOf(setOf(0), setOf(0), setOf(1)), s.cut!!.owners)
    }
}

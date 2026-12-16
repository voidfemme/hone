package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Dots, crosses and breves belong to their letters. */
class LetterMarksTest {

    /** A mark drawn in normalized word space (x-heights), placed on the page like Fake does. */
    private fun mark(st: Fake.Style, pts: List<Vec>): InkStroke {
        val t = tan(Math.toRadians(st.slantDeg))
        var time = 80_000L
        return InkStroke(pts.map { q ->
            val v = q.y * st.xh
            time += 8
            InkPoint((st.originX + q.x * st.xh - v * t).toFloat(), (st.baseY + v).toFloat(), 0.5f, 0f, 0f, time)
        }, 0, 4f)
    }

    /** A small breve (кратка) centred at x, in x-heights. */
    private fun breve(st: Fake.Style, x: Double) =
        mark(st, (0..10).map { k -> val a = Math.PI * k / 10; Vec(x - 0.2 * cos(a), -1.35 + 0.12 * sin(a)) })

    @Test fun breveBelongsToЙ() {
        // ink shaped like "nиl", read as "nйl": the breve sits over the и
        val st = Fake.Style()
        val w = Fake.word("nиl", st)
        val br = breve(st, 1.1 + 0.55)
        val layout = Layout.analyze(w.strokes + br)
        val word = layout.words.single()
        assertTrue(br.id in word.minor.map { it.id })
        val (ink, a) = Aligner.alignBest(word, layout.lines[0].metrics, "nйl", null)
        val owners = Aligner.markOwners(ink, a, word.minor)
        assertEquals(listOf(br.id), owners[1]?.map { it.id })

        val samples = Aligner.samples(ink, a, Form.CURSIVE, "t", acceptWeak = true, marks = word.minor)
        val й = samples.single { it.char == "й" }
        assertEquals(1, й.marks.size)
        // the breve sits above the x-height, within the letter's width
        assertTrue(й.marks[0].all { it.y < -1.1 })
        assertTrue(й.marks[0].all { it.x > -0.3 && it.x < 1.4 })
        assertTrue(samples.single { it.char == "n" }.marks.isEmpty())
    }

    @Test fun slantedDotDriftingOverTheNextLetterStillGoesToTheI() {
        val st = Fake.Style()
        val w = Fake.word("nin", st)
        // the dot lands over the start of the second n, as fast writers' dots do
        val dot = mark(st, listOf(Vec(1.62, -1.5), Vec(1.65, -1.48)))
        val layout = Layout.analyze(listOf(w.strokes[0], dot))
        val word = layout.words.single()
        val (ink, a) = Aligner.alignBest(word, layout.lines[0].metrics, "nin", null)
        val owners = Aligner.markOwners(ink, a, word.minor)
        assertEquals(setOf(1), owners.keys)
    }

    @Test fun marksAreAveragedAndRoundTrip() {
        val lib = LetterLibrary()
        val body = resample(Fake.shapes.getValue('и'), Shape.N)
        repeat(3) { k ->
            val breve = (0..8).map { i -> val a = Math.PI * i / 8; Vec(0.55 - 0.2 * cos(a), -1.35 - 0.02 * k + 0.12 * sin(a)) }
            lib.add(LetterSample("й", Form.CURSIVE, body, true, marks = listOf(breve)))
        }
        val t = lib.variants("й").single()
        assertEquals(1, t.marks.size)
        assertEquals(-1.37, t.marks[0].map { it.y }.min() + 0.0, 0.05)

        val back = LetterLibrary.fromTsv(lib.toTsv())
        assertEquals(1, back.variants("й").single().marks.size)
        // old files without the marks column still load
        val old = lib.toTsv().lines().joinToString("\n") { it.split('\t').take(5).joinToString("\t") }
        assertEquals(3, LetterLibrary.fromTsv(old).size)
    }

    @Test fun rebuiltLetterUsesYourMarks() {
        val lib = LetterLibrary()
        val body = resample(Fake.shapes.getValue('и'), Shape.N)
        val myBreve = listOf(Vec(0.2, -1.6), Vec(0.9, -1.6))   // a flat bar, nothing like the generic arc
        repeat(2) { lib.add(LetterSample("й", Form.CURSIVE, body, true, marks = listOf(myBreve))) }
        val paths = Synth.word("й", lib)!!
        assertEquals(2, paths.size)
        assertTrue(paths[1].all { kotlin.math.abs(it.y + 1.6) < 1e-6 })
    }

    @Test fun repairedMissingLetterGetsItsDot() {
        val lib = Fake.library("nil")
        val w = Fake.word("nl")   // "i" left out, so no dot either
        val ink = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(Fake.Style()))
        // An i can hide inside its neighbours' strokes, so the aligner may not call it
        // missing on its own; here it's marked missing directly, as a repair would see it.
        val a0 = Aligner.align(ink, "nl", lib)
        val n = a0.letters[0]
        val l = a0.letters[1]
        val a = WordAlignment("nil", listOf(
            n, LetterMatch('i', 1, l.start, l.start, 3.0, null, LetterStatus.MISSING), l.copy(textIndex = 2),
        ), emptyList(), a0.cost + 3.0)
        val r = Synth.repair(ink, a, lib)!!
        assertEquals(listOf('i'), r.remade.map { it.char })
        // main stroke plus a dot high above the baseline
        assertEquals(2, r.paths.size)
        val baseY = Fake.Style().baseY
        assertTrue(r.paths[1].all { baseY - it.y > 1.3 * 40 })
    }

    @Test fun йAndЁDoNotExpectAnAscenderInTheirMainInk() {
        assertTrue(!Letters.prior('й').ascends)
        assertTrue(!Letters.prior('ё').ascends)
        assertTrue(Letters.takesMark('й') && Letters.takesMark('t') && !Letters.takesMark('n'))
    }
}

package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SplitTest {

    /** Two words written so close the second's first letter tucks under the first's last. */
    private fun touching(a: String, b: String, overlap: Double): Pair<List<InkStroke>, List<Fake.Word>> {
        val xh = 40.0
        val w1 = Fake.word(a, Fake.Style(originX = 100.0, baseY = 300.0, xh = xh, seed = 1))
        val x2 = 100.0 + Fake.normalized(a).first.maxOf { it.x } * xh - overlap * xh
        val w2 = Fake.word(b, Fake.Style(originX = x2, baseY = 300.0, xh = xh, seed = 2))
        return (w1.strokes + w2.strokes) to listOf(w1, w2)
    }

    @Test fun touchingWordsAreOneUntilBrokenThenTwo() {
        val lib = Fake.library("helpguymn", copies = 3)
        val (strokes, words) = touching("hey", "plum", 0.15)
        val layout = Layout.analyze(strokes)
        val merged = layout.lines.single().words.single()          // the problem: one word
        val metrics = layout.lines.single().metrics
        val breaks = Splitter.breaks(merged, metrics, listOf("hey", "plum"), lib)!!
        assertEquals(listOf(words[1].strokes[0].id), breaks.map { it.id })
        // tag them, as the app does, and the layout now finds two words
        val tagged = strokes.map { s -> if (s.id in breaks.map { it.id }) s.withPoints(s.points, s.tags + (Tags.BREAK to "1")) else s }
        val again = Layout.analyze(tagged)
        assertEquals(listOf(words[0].strokes.map { it.id }.toSet(), words[1].strokes.map { it.id }.toSet()),
            again.lines.single().words.map { it.ids })
    }

    @Test fun oneUnbrokenStrokeCantBeSplit() {
        val w = Fake.word("help", Fake.Style(seed = 4))
        val layout = Layout.analyze(w.strokes)
        val line = layout.lines.single()
        assertNull(Splitter.breaks(line.words.single(), line.metrics, listOf("he", "lp"), null))
    }

    @Test fun threeWordsFromFourStrokes() {
        val lib = Fake.library("helpguymn", copies = 3)
        val xh = 40.0
        val parts = listOf("hum", "ye", "nil")
        var x = 100.0
        val all = ArrayList<InkStroke>()
        val ws = parts.mapIndexed { i, t ->
            val w = Fake.word(t, Fake.Style(originX = x, baseY = 300.0, xh = xh, seed = 10 + i))
            x += Fake.normalized(t).first.maxOf { it.x } * xh - 0.1 * xh
            all.addAll(w.strokes); w
        }
        val line = Layout.analyze(all).lines.single()
        val group = line.words.single()
        val breaks = Splitter.breaks(group, line.metrics, parts, lib)!!
        assertEquals(listOf(ws[1].strokes[0].id, ws[2].strokes[0].id), breaks.map { it.id })
    }
}

package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SynthMonoSelectTest {

    @Test fun joinLeavesAndArrivesInTheRightDirections() {
        val j = Synth.join(Vec(0.0, 0.0), Vec(1.0, 0.0), Vec(10.0, 5.0), Vec(0.0, 1.0), 40)
        assertEquals(Vec(0.0, 0.0), j.first())
        assertEquals(10.0, j.last().x, 1e-9); assertEquals(5.0, j.last().y, 1e-9)
        assertTrue((j[1] - j[0]).normalized().x > 0.95)
        assertTrue((j[40] - j[39]).normalized().y > 0.95)
    }

    @Test fun morphEnds() {
        val a = Synth.line(Vec(0.0, 0.0), Vec(1.0, 0.0))
        val b = resample(Fake.shapes.getValue('n'), Shape.N)
        // resampling an already-resampled path shifts points slightly, hence the tolerance
        assertTrue(Dtw.distance(Synth.morph(a, b, 0.0), a) < 0.01)
        assertTrue(Dtw.distance(Synth.morph(a, b, 1.0), b) < 0.02)
        val half = Synth.morph(a, b, 0.5)
        assertTrue(Dtw.distance(half, a) > 0.05 && Dtw.distance(half, b) > 0.05)
    }

    @Test fun buildsWordsFromTheLibrary() {
        val lib = Fake.library("nail")
        val paths = Synth.word("nail", lib)!!
        assertEquals(2, paths.size)                  // all low joins: one continuous stroke, plus the i's dot
        assertTrue(paths[0].maxOf { -it.y } > 2.0)   // the l climbs, in the main stroke
        assertTrue(paths[0].maxOf { it.x } > 2.5)    // and the main stroke runs through every letter
        assertTrue(paths[1].all { it.y < -1.3 })     // the dot sits above the x-height
        assertNull(Synth.word("nailz", lib))
        assertEquals(3, Synth.word("na il", lib)!!.size)   // a space lifts the pen: two words + the dot
        assertEquals(1, Synth.word("nan", lib)!!.size)     // no marks, one stroke
    }

    @Test fun joinRules() {
        assertEquals(Letters.Join.LIFT, Letters.join('о', 'л'))
        assertEquals(Letters.Join.LIFT, Letters.join('в', 'я'))
        assertEquals(Letters.Join.HIGH, Letters.join('о', 'н'))
        assertEquals(Letters.Join.LOW, Letters.join('н', 'л'))
        assertEquals(Letters.Join.HIGH, Letters.join('o', 'n'))
        assertTrue(Letters.hasHook('М'))
    }

    @Test fun repairsAMissingLetter() {
        val lib = Fake.library("nail")
        val w = Fake.word("nil")
        val ink = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(Fake.Style()))
        val a = Aligner.align(ink, "nail", lib)
        val r = Synth.repair(ink, a, lib)
        assertNotNull(r)
        assertEquals(listOf('a'), r!!.remade.map { it.char })
        val oldWidth = ink.points.maxOf { it.x } - ink.points.minOf { it.x }
        val newWidth = r.paths.flatten().let { p -> p.maxOf { it.x } - p.minOf { it.x } }
        assertTrue("room was made: $oldWidth -> $newWidth", newWidth > oldWidth + 0.6 * 40)
        // the repaired word now reads cleanly as "nail"
        val again = Aligner.align(WordInk.fromPaths(r.paths, Fake.metrics(Fake.Style())), "nail", lib)
        assertEquals(0, again.missingCount)
    }

    @Test fun nothingToRepair() {
        val lib = Fake.library("nail")
        val w = Fake.word("nail")
        val ink = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(Fake.Style()))
        assertNull(Synth.repair(ink, Aligner.align(ink, "nail", lib), lib))
    }

    @Test fun toPageRoundTrip() {
        val st = Fake.Style(tilt = 0.03, slantDeg = 12.0)
        val w = Fake.word("nail", st)
        val ink = WordInk.fromStrokes(w.strokes.take(1), Fake.metrics(st))
        for (i in listOf(0, ink.size / 2, ink.size - 1)) {
            val back = ink.toPage(ink.norm[i])
            assertTrue("point $i: $back vs ${ink.points[i]}", back.dist(ink.points[i]) < 0.5)
        }
    }

    @Test fun monospaceLinesLettersUpOnAGrid() {
        val lib = Fake.library("minuleag")
        val st = Fake.Style(slantDeg = 0.0)
        val w1 = Fake.word("mill", st)
        val w2 = Fake.word("nail", st.copy(originX = 100.0 + 2.9 * 40 + 60))
        val strokes = w1.strokes + w2.strokes
        val layout = Layout.analyze(strokes)
        val m = layout.lines[0].metrics
        val words = layout.lines[0].words.map { g ->
            val ink = WordInk.from(g, m)
            Monospace.LineWord(g, Aligner.align(ink, if (g.main[0].id == w1.strokes[0].id) "mill" else "nail", lib))
        }
        val byId = strokes.associateBy { it.id }
        val out = Monospace.applyLine(words, byId, cellXh = 1.2, strength = 1.0)
        assertEquals(strokes.size, out.size)
        assertEquals(strokes.map { it.points.size }, strokes.map { out.getValue(it.id).points.size })

        // letter centers now sit about one cell apart
        val centers = words.flatMap { lw ->
            val pts = lw.word.main.flatMap { out.getValue(it.id).points.vecs() }
            lw.alignment!!.letters.filter { it.status != LetterStatus.MISSING }.map { l ->
                val seg = pts.subList(l.start, minOf(l.end, pts.size))
                (seg.minOf { it.x } + seg.maxOf { it.x }) / 2
            }
        }
        val cell = 1.2 * m.xHeight
        val steps = centers.zipWithNext { a, b -> (b - a) / cell }
        // within a word, 1 cell; across the space, 2
        val expected = listOf(1.0, 1.0, 1.0, 2.0, 1.0, 1.0, 1.0)
        for ((s, e) in steps.zip(expected)) assertTrue("steps $steps", abs(s - e) < 0.2)

        assertTrue(Monospace.applyLine(words, byId, 1.2, 0.0).isEmpty())
    }

    @Test fun selectsInReadingOrderAndCopiesText() {
        val a = listOf("min", "ill").let { ws -> var x = 100.0; ws.map { t -> Fake.word(t, Fake.Style(originX = x)).also { x += 200 } } }
        val b = Fake.word("nine", Fake.Style(baseY = 460.0))
        val layout = Layout.analyze(a.flatMap { it.strokes } + b.strokes)
        val texts = mapOf(a[0].strokes[0].id to "min", a[1].strokes[0].id to "ill", b.strokes[0].id to "nine")
        val from = layout.words[2].box.let { Vec(it.centerX, it.centerY) }
        val to = layout.words[1].box.let { Vec(it.centerX, it.centerY) }
        val sel = Selection.between(layout, from, to, 30.0)   // dragged backwards
        assertEquals(2, sel.size)
        assertEquals("ill\nnine", Selection.text(layout, sel) { texts[it.main[0].id] })
        assertTrue(Selection.between(layout, Vec(-500.0, -500.0), to, 30.0).isEmpty())
    }

    @Test fun glyphSheetIsWellFormed() {
        val svg = GlyphSheet.svg(Fake.library("nт"))
        assertTrue(svg.startsWith("<svg"))
        assertTrue(svg.trim().endsWith("</svg>"))
        assertTrue("т ×3" in svg)
    }
}

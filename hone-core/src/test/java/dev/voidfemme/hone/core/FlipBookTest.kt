package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The frames of a drawing, and which of them shows as it plays. */
class FlipBookTest {
    private fun line(x: Int, y: Int = 0, tags: Map<String, String> = emptyMap()) = InkStroke((0..4).map { InkPoint(x.toFloat(), y + 5f * it, 0.5f, 0f, 0f, it * 8L) }, 0, 1f, InkStroke.nextId(), tags)
    private fun figure(vararg s: InkStroke) = DocFigure(Doc.newId(), s.toList())
    private fun ids(l: List<InkStroke>) = l.map { it.id }
    private fun DocFigure.all(part: String? = null) = FlipBook(this, part).let { b -> (0 until b.count).map { ids(b.ink(it)) } }
    private fun some(from: Double, to: Double) = Arb.double(from, to).filter { it in from..to }
    private val every = listOf(0.0..1e9)

    // ---------- playing ----------

    private fun steps(p: Play, each: Long = 10) = generateSequence(0L) { it + each }.map { p.frame(it) }.takeWhile { it != null }.fold(listOf<Int>()) { l, f -> if (l.lastOrNull() == f) l else l + f!! }

    @Test fun thereAndBackAndOnce() {
        val at10 = Turning(10.0, true)
        assertEquals(listOf(1, 2, 3, 2, 1), steps(Play(4, at10)))
        assertEquals(listOf(1, 2, 1, 0, 1, 2, 1), steps(Play(3, at10, rounds = 2)))
        assertEquals(listOf(1, 2, 0, 1, 2), steps(Play(3, at10.copy(sway = false), rounds = 2)))
        assertEquals(1, Play(4, at10).frame(99)); assertEquals(2, Play(4, at10).frame(100)); assertEquals("twice as fast", 3, Play(4, at10, speed = 2.0).frame(100))
        assertNull("one frame has nothing to play", Play(1).frame(0))
    }

    @Test fun aHarderFlickIsFasterAndLongerWithinLimits() {
        val soft = Play.flicked(4, Turning(), 300.0); val plain = Play.flicked(4, Turning(), 1600.0); val hard = Play.flicked(4, Turning(), 90000.0)
        assertEquals(listOf(0.5, 1.0, 2.0), listOf(soft, plain, hard).map { it.speed }); assertEquals(listOf(1, 2, 3), listOf(soft, plain, hard).map { it.rounds })
    }

    @Test fun itAlwaysComesToRestAndLeavesFramesOutRatherThanFallBehind() = runBlocking<Unit> {
        checkAll(Arb.int(2..40), some(1.0, 30.0), Arb.boolean(), some(0.5, 2.0), Arb.int(1..3), Arb.long(0L..200_000L)) { n, fps, sway, speed, rounds, ms ->
            val p = Play(n, Turning(fps, sway), speed, rounds)
            val f = p.frame(ms)
            if (f != null) assertTrue(f in 0 until n)
            val over = p.round * rounds * 1000.0 / (fps * speed)
            if (ms > over + 1) assertNull(f)
            // the frame is the same whether the screen asked before or not, and one frame's time later it is the next
            assertEquals(f, p.frame(ms))
            val next = p.frame(ms + (1000.0 / (fps * speed)).toLong())
            if (f != null && next != null && !(!sway && (f == n - 1 || next == 0))) assertTrue(kotlin.math.abs(next - f) <= 1)
        }
    }

    @Test fun flickedAgainItGoesOnFromWhereItIs() = runBlocking<Unit> {
        checkAll(Arb.int(2..12), Arb.boolean(), Arb.long(0L..3000L), Arb.double(100.0, 6000.0)) { n, sway, ms, flick ->
            val p = Play.flicked(n, Turning(12.0, sway), 1000.0); val more = Play.flicked(n, Turning(12.0, sway), flick)
            val q = p.again(ms, more); val f = p.frame(ms)
            if (f == null) assertEquals(more, q) else {
                assertTrue(q.speed > p.speed || q.speed == Play.MOST); assertTrue(q.speed <= Play.MOST); assertTrue(q.from in 0 until q.round)
                val on = q.frame(0) ?: 0
                assertTrue("$f then $on", kotlin.math.abs(on - f) <= 1 || !sway && on == 0)
            }
        }
    }

    @Test fun howItPlaysIsReadBack() = runBlocking<Unit> {
        checkAll(some(1.0, 30.0), Arb.boolean()) { fps, sway -> assertEquals(Turning(fps, sway), Turning.read(Turning(fps, sway).write())) }
        for (s in listOf(null, "", "x", "NaN y")) assertEquals(Turning(12.0, true), Turning.read(s))
        assertEquals(30.0, Turning.read("900 once").fps, 0.0)
    }

    // ---------- making ----------

    @Test fun framesAreAddedDrawnOnMovedAndTakenOut() {
        val a = line(0); var f = figure(a)
        f = FlipBook(f, null).added(0, false); assertEquals(listOf(ids(listOf(a)), emptyList<Long>()), f.all())
        val b = line(5); f = FlipBook(f, null).inked(1, listOf(b))
        f = FlipBook(f, null).added(1, true); assertEquals(3, f.all().size)
        assertNotEquals("a copy is ink of its own", b.id, f.live[0].frames[1][0].id); assertEquals(b.points.toList(), f.live[0].frames[1][0].points.toList())
        val c = f.live[0].frames[1][0].id
        // the first frame is the drawing itself
        val z = FlipBook(f, null).moved(0, 1)!!; assertEquals(listOf(listOf(b.id), listOf(a.id), listOf(c)), z.all()); assertEquals(listOf(b.id), ids(z.strokes)); assertEquals(f.id, z.id)
        val t = FlipBook(z, null).taken(0)!!; assertEquals(listOf(listOf(a.id), listOf(c)), t.all())
        val one = FlipBook(t, null).taken(1)!!; assertTrue("nothing to flip any more", one.live.isEmpty()); assertNull(FlipBook(one, null).taken(0))
        // an empty frame can't be the drawing
        val e = FlipBook(one, null).added(0, false); assertNull(FlipBook(e, null).taken(0)); assertNull(FlipBook(e, null).moved(0, 1)); assertNull(FlipBook(e, null).moved(0, -1))
        assertEquals(listOf(e.live[0]), listOf(e.live[0]).filter { !it.isNothing })
    }

    @Test fun onePartHasFramesAndTheOtherIsNeverTouched() {
        val tree = line(0, tags = mapOf(JoinDrawings.PART to "0")); val swing = line(20, tags = mapOf(JoinDrawings.PART to "1"))
        var f = figure(tree, swing)
        f = FlipBook(f, "1").added(0, true); assertEquals(listOf<String?>("1"), FlipBook.parts(f))
        f = FlipBook(f, "1").inked(0, listOf(line(22))); assertEquals(3, f.strokes.size); assertEquals("1", f.strokes[2].tags[JoinDrawings.PART])
        val first = f.live[0].frames[0][0].id
        val t = FlipBook(f, "1").taken(0)!!; assertEquals(listOf(tree.id, first), ids(t.strokes)); assertEquals("1", t.strokes[1].tags[JoinDrawings.PART]); assertTrue(t.live.isEmpty())
        // the swing rubbed out altogether: its next frame is the first, then nothing is left of it, and the tree stands
        val r = FlipBook(f, "1").rubbed(0, f.strokes.drop(1).associate { it.id to every })!!; assertEquals(listOf(tree.id, first), ids(r.strokes))
        val gone = FlipBook(r, "1").rubbed(0, mapOf(first to every))!!; assertEquals(listOf(tree.id), ids(gone.strokes)); assertTrue(gone.live.isEmpty())
        assertNull(FlipBook(gone, null).rubbed(0, mapOf(tree.id to every)))
        // and rubbed out while none of its frames is open
        val d = Doc("a", 0, listOf(Paragraph(listOf(f)))).rubbed(f.strokes.drop(1).associate { it.id to every }); assertTrue(d.allFigures().single().live.isEmpty())
    }

    @Test fun rubbingAFrameTakesOnlyFromThatOne() {
        val f = FlipBook(figure(line(0)), null).added(0, true); val s = f.live[0].frames[0][0]
        val r = FlipBook(f, null).rubbed(1, mapOf(s.id to listOf(1.0..2.0)))!!
        assertEquals(2, r.live[0].frames[0].size); assertEquals(f.strokes, r.strokes)
        assertEquals("an empty frame stays a frame", listOf(emptyList<InkStroke>()), FlipBook(f, null).rubbed(1, mapOf(s.id to every))!!.live[0].frames)
        val q = FlipBook(f, null).rubbed(0, mapOf(f.strokes[0].id to listOf(1.0..2.0)))!!; assertEquals(2, q.strokes.size); assertEquals(f.live, q.live)
    }

    @Test fun whateverIsDoneTheDrawingIsSomethingAndTheRestIsLeftAlone() = runBlocking<Unit> {
        checkAll(Arb.list(Arb.int(0..999), 0..30)) { does ->
            val tree = line(0, tags = mapOf(JoinDrawings.PART to "0")); var f = figure(tree, line(20, tags = mapOf(JoinDrawings.PART to "1"))); var at = 0
            for (d in does) {
                val b = FlipBook(f, "1"); at = (d / 10) % b.count
                f = when (d % 6) { 0 -> b.added(at, false); 1 -> b.added(at, true); 2 -> b.taken(at); 3 -> b.moved(at, 1); 4 -> b.inked(at, listOf(line(d))); else -> b.rubbed(at, b.ink(at).associate { it.id to every }) } ?: f
                val n = FlipBook(f, "1")
                assertEquals(tree.id, f.strokes[0].id); assertEquals("0", f.strokes[0].tags[JoinDrawings.PART])
                val all = f.strokes + f.live.flatMap { it.frames.flatten() }; assertEquals(all.size, all.map { it.id }.toSet().size)
                if (n.count > 1) assertTrue(n.ink(0).isNotEmpty())
                if (n.ink(0).isEmpty()) break
            }
        }
    }

    // ---------- where it lies, and what goes with it ----------

    @Test fun aDrawingThatGrowsStaysWhereItLies() {
        val f = figure(line(0), line(10)); val d = Doc("a", 0, emptyList(), boxes = listOf(DocBox(9, listOf(f), 4.0, 6.0, 3.0)))
        val g = FlipBook(f, null).inked(0, listOf(line(-10, 20))); val b = d.redrawn(f.id, g, 5.0).boxes.single()
        assertEquals(2.0, b.x, 1e-9); assertEquals(10.0, b.y, 1e-9); assertEquals(5.0, b.width, 1e-9)
    }

    @Test fun copiedTurnedAndTakenApart() {
        val whole = FlipBook(figure(line(0, tags = mapOf(JoinDrawings.PART to "0")), line(20, tags = mapOf(JoinDrawings.PART to "1"))), null).let { FlipBook(it.added(0, true), null).plays(Turning(5.0, false)) }
        val parts = JoinDrawings.split(whole, Box(0.0, 0.0, 20.0, 20.0))!!.map { it.first }
        assertEquals("the frames of the whole are there once", listOf(1, 0), parts.map { p -> p.live.sumOf { it.frames.size } })
        assertEquals(Turning(5.0, false), parts[0].live[0].turning)
        assertEquals(Turning(5.0, false), FigureRotate.rotated(whole, 30.0).live[0].turning)
        val j = JoinDrawings.join(listOf(whole, figure(line(3))), listOf(Box(0.0, 0.0, 20.0, 20.0), Box(3.0, 0.0, 3.0, 20.0)))!!
        assertEquals("0", j.live[0].part); assertEquals(Turning(5.0, false), j.live[0].turning)
    }

    @Test fun undoGoesToTheFrameItChanged() {
        val a = listOf(line(0)); val b = listOf(line(1)); val c = listOf(line(2))
        assertEquals(1, FlipBook.changed(listOf(a, b), listOf(a, b + c))); assertEquals(0, FlipBook.changed(listOf(a, emptyList()), listOf(a)))
        assertEquals(1, FlipBook.changed(listOf(a, c), listOf(a, b, c))); assertNull(FlipBook.changed(listOf(a, b), listOf(a, b)))
    }
}

package dev.voidfemme.hone

import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.voidfemme.hone.core.apparatus.Mode as Shape

/** The experiment that undoes the instruments' moves, with the undo and redo keys. */
class UndoTest : WithInstruments() {
    private fun undo() { press("undo"); idle(900) }
    private fun redo() { press("redo"); idle(900) }

    @Test fun offItCoversInkOnly() {
        val a = pivot(Vec2(300f, 400f)); assertFalse(page.canUndo); drag(a.centre.value, Vec2(500f, 400f)); assertFalse(page.canUndo)
        undo(); near(Vec2(500f, 400f), a.centre.value)
    }

    @Test fun pivotsGoBackAndOnAgain() {
        turnOn(Trial.UNDO); assertFalse(page.canUndo)
        val a = pivot(Vec2(300f, 400f)); val b = pivot(Vec2(520f, 700f)); drag(a.centre.value, Vec2(340f, 500f))
        drag(chain.tip(a), b.centre.value); assertEquals(b.id, a.next); page.setSpeed(b, "3/2"); page.host.changed()
        undo(); assertEquals(Speed.ONE, chain.byId(b.id)!!.speed); assertEquals(b.id, a.next)
        undo(); assertNull(a.next); undo(); near(Vec2(300f, 400f), a.centre.value)
        undo(); assertEquals(listOf(a.id), chain.pivots.map { it.id }); undo(); assertTrue(chain.pivots.isEmpty()); assertFalse(page.canUndo)
        repeat(5) { assertTrue(page.canRedo); redo() }; assertFalse(page.canRedo)
        val a2 = chain.byId(a.id)!!; assertEquals(b.id, a2.next); near(Vec2(340f, 500f), a2.centre.value); assertEquals(1.5, chain.byId(b.id)!!.speed.value, 0.0); assertTrue(chain.isGear(chain.byId(b.id)!!))
    }

    @Test fun inkAndMovesInTheOrderTheyHappened() {
        turnOn(Trial.UNDO); val a = pivot(Vec2(300f, 400f))
        ink(500 * d to 900 * d, 560 * d to 960 * d); idle(200); given("words"); page.putInWriting(); idle(300)
        // written a moment before the pivot is moved, and still waiting to go in: it still comes before the move
        ink(500 * d to 700 * d, 560 * d to 760 * d); assertTrue(page.waiting); drag(a.centre.value, Vec2(500f, 500f)); val n = page.document.items.size
        undo(); near(Vec2(300f, 400f), a.centre.value); assertEquals(1, words.count { it.text?.text == "words" })
        assertEquals(n, page.document.items.size); undo(); assertEquals("then the ink before it", n - 1, page.document.items.size); near(Vec2(300f, 400f), a.centre.value)
        redo(); assertEquals(n, page.document.items.size); near(Vec2(300f, 400f), a.centre.value); redo(); near(Vec2(500f, 500f), a.centre.value)
        // a new move: what was undone of the moves is gone, the page's own is not touched
        undo(); drag(a.centre.value, Vec2(250f, 800f)); assertFalse(page.canRedo); undo(); near(Vec2(300f, 400f), a.centre.value)
    }

    @Test fun aLineAndTheTurnThatDrewItAreOne() {
        turnOn(Trial.UNDO); val a = pivot(Vec2(350f, 450f)); val b = pivot(Vec2(420f, 700f)); drag(chain.tip(a), b.centre.value)
        val at = b.centre.value; val o = a.centre.value; val r = at.distanceTo(o); val g = (at - o).angle()
        val p = pen().down(px(at)); for (i in 1..30) p.move(0 to px(o + Vec2.fromAngle(g + i * 0.04f) * r)); p.up(); penAway(); wait("the ink") { figures.size == 1 }
        assertTrue(b.centre.value.distanceTo(at) > 60f)
        undo(); assertEquals(0, figures.size); near(at, b.centre.value)
        redo(); assertEquals(1, figures.size); assertTrue(b.centre.value.distanceTo(at) > 60f)
        undo(); assertEquals(0, figures.size); near(at, b.centre.value)
    }

    @Test fun theApparatusGoesBack() {
        turnOn(Trial.UNDO); val home = engine.pivot.value
        drag(home, Vec2(420f, 600f)); val t = tip; drag(t, t + Vec2(0f, 70f)); assertTrue(engine.compass); val out = tip
        fun leg(i: Int) = engine.barPolygon(i).let { q -> q.reduce { x, y -> x + y } / q.size.toFloat() }
        val l = leg(0); drag(l, l + (l - engine.pivot.value).normalized() * 90f); val e = engine.bars[0].ext.value; assertTrue(e > 50f)
        drag(engine.pivot.value, Vec2(300f, 800f)); touch(engine.pivot.value); idle(800); assertEquals(Shape.B, engine.mode)
        undo(); assertEquals(Shape.B1, engine.mode); near(Vec2(300f, 800f), engine.pivot.value, 1f); assertEquals(e, engine.bars[0].ext.value, 1f)
        undo(); near(Vec2(420f, 600f), engine.pivot.value, 1f); undo(); assertEquals(Shape.B, engine.mode); near(out, tip, 1f)
        undo(); undo(); assertEquals(Shape.A, engine.mode); near(home, engine.pivot.value, 1f); assertFalse(page.canUndo)
        repeat(5) { redo() }; assertEquals(Shape.B, engine.mode); assertFalse(engine.deployed); near(Vec2(300f, 800f), engine.pivot.value, 1f)
    }

    @Test fun aLegOnTheWallComesBack() {
        turnOn(Trial.UNDO); drag(engine.pivot.value, Vec2(420f, 600f))
        val l = engine.barPolygon(0).let { q -> q.reduce { x, y -> x + y } / 4f }; val wall = page.surface.left / d
        val side = if (l.x < engine.pivot.value.x) 0 else 1; val from = engine.barPolygon(side).let { q -> q.reduce { x, y -> x + y } / 4f }
        val to = if (from.x < engine.pivot.value.x) wall + 1f else page.surface.right / d - 1f
        drag(from, Vec2(to, from.y)); assertEquals(Shape.C, engine.mode); val at = engine.pivot.value
        touch(at); idle(900); assertEquals(Shape.B, engine.mode); undo(); assertEquals(Shape.C, engine.mode); near(at, engine.pivot.value, 1f)
        undo(); assertEquals(Shape.B, engine.mode); assertEquals(0, engine.bars.count { it.anchored })
    }
}

package dev.voidfemme.hone

import dev.voidfemme.hone.core.Loci
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.tutorial.straightness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** An ellipse's second arrow on another curve, and the straight line two equal arrows draw: by touch. */
class HingeTest : WithInstruments() {
    private fun second(p: ChainPivot) = chain.byId(p.next)!!
    private fun line(l: ChainPivot) = Loci.chain(chain, l)!!.points(1f)
    /** Two pivots, the first's arrow on the second's dot, the second's tip at [tip]. */
    private fun oval(a: Vec2, b: Vec2, tip: Vec2): ChainPivot {
        val p = pivot(a); val q = pivot(b); drag(chain.tip(q), tip); drag(chain.tip(p), b); assertEquals(q.id, p.next); return p
    }
    private fun touching(m: ChainPivot, l: ChainPivot) {
        val j = chain.joints().single { it.pole != null }; val a = line(m).dropLast(1); val b = line(l).dropLast(1)
        fun way(x: List<Vec2>): Float { val k = x.indices.minByOrNull { x[it].distanceTo(j.at) }!!; assertTrue(x[k].distanceTo(j.at) < 1f); val n = x.size; return (x[(k + 3) % n] - x[(k - 3 + n) % n]).angle() }
        val d = abs(angleDelta(way(a), way(b))); assertTrue("$d", minOf(d, Math.PI.toFloat() - d) < 0.08f)
    }

    @Test fun twoEllipsesTouchAndThePenGoesThrough() {
        turnOn(Trial.OVAL, Trial.ONE, Trial.UNDO)
        val l = oval(Vec2(250f, 450f), Vec2(310f, 450f), Vec2(310f, 420f)); val m = oval(Vec2(520f, 450f), Vec2(460f, 450f), Vec2(460f, 485f)); picture("hinge-apart")
        val side = line(l).maxByOrNull { it.x }!!; drag(chain.tip(second(m)), side + Vec2(3f, 2f)); assertNotNull(second(m).touch); touching(m, l); picture("hinge-met")
        // one line through both
        val at = chain.joints().single().at; val a = line(l).dropLast(1); val b = line(m).dropLast(1); val i = a.indices.minByOrNull { a[it].distanceTo(at) }!!; val j = b.indices.minByOrNull { b[it].distanceTo(at) }!!
        val d = if ((a[(i + 3) % a.size] - a[(i - 3 + a.size) % a.size]).dot(b[(j + 3) % b.size] - b[(j - 3 + b.size) % b.size]) > 0) 1 else -1
        val way = (90 downTo 1).map { a[(i - it + a.size) % a.size] } + (1..120).map { b[(j + d * it + b.size) % b.size] }
        val n = page.document.items.size; var path: List<Int> = emptyList(); val old = page.pivots.onRide; page.pivots.onRide = { path = it; old?.invoke(it) }
        val e = pen().down(px(way[0])); way.drop(1).forEachIndexed { k, q -> e.move(0 to px(q)); if (k == 150) { idle(32); picture("hinge-riding"); assertTrue("the arms go round with the pen", chain.tip(second(m)).distanceTo(q) < 4f) } }; e.up(); penAway(); assertEquals(2, path.size)
        wait("the line") { page.document.items.size > n }; idle(1000); touching(m, l); picture("hinge-drawn")
        // dots moved, the page moved: they go on touching, and undo takes it back
        val was = m.centre.value; drag(was, was + Vec2(15f, 40f)); touching(m, l); picture("hinge-moved"); press("undo"); idle(900); assertEquals(was.x, m.centre.value.x, 1f); touching(m, l)
        // pulled off it lets go, and undo puts it back on
        drag(chain.tip(second(m)), Vec2(420f, 560f)); assertNull(second(m).touch); press("undo"); idle(900); assertNotNull(second(m).touch); touching(m, l)
        // a tap on the red line parts them
        touch(chain.joints().single().at); assertNull(second(m).touch)
    }

    @Test fun offNothingClicks() {
        val l = oval(Vec2(250f, 450f), Vec2(310f, 450f), Vec2(310f, 420f)); val m = oval(Vec2(520f, 450f), Vec2(460f, 450f), Vec2(460f, 485f))
        val side = line(l).maxByOrNull { it.x }!!; drag(chain.tip(second(m)), side + Vec2(3f, 2f)); assertNull(second(m).touch); assertTrue(chain.joints().isEmpty())
    }

    /** The lesson, done as it says, and a circle and an ellipse on the line it makes. */
    @Test fun aStraightLineFromTwoCircles() {
        turnOn(Trial.OVAL, Trial.ONE, Trial.MATCH); press("tools"); idle(200); pressIn("lesson: A straight line from two circles"); idle(300)
        val run = page.practice!!; assertEquals(0, run.at)
        val a = pivot(Vec2(350f, 380f)); val b = pivot(Vec2(420f, 380f)); assertEquals(1, run.at)
        drag(chain.tip(b), Vec2(420f, 330f)); drag(chain.tip(a), b.centre.value); assertEquals(2, run.at); picture("straight-ellipse")
        // nearly is not enough; the arrow clicks where it is right
        drag(chain.tip(b), Vec2(420f, 325f)); assertEquals(2, run.at); assertTrue(run.said!!, run.said!!.contains("too short"))
        drag(chain.tip(b), Vec2(421f, 380f - 72.5f)); assertEquals(chain.radius(a), chain.radius(b), 0.01f); assertEquals(3, run.at); picture("straight-flat")
        val c = a.centre.value; val r = chain.radius(a); val n = page.document.items.size; val from = chain.angle(a)
        val e = pen().down(px(chain.tip(a))); for (k in 1..70) e.move(0 to px(c + Vec2.fromAngle(from + k * 0.05f) * r)); e.up(); penAway(); wait("the line") { page.document.items.size > n }; idle(800); assertEquals(4, run.at)
        val drawn = page.drawnStrokes().values.last().points.map { Vec2(it.x.toFloat(), it.y.toFloat()) }; assertTrue("straight: ${drawn.size}", straightness(listOf(drawn.minByOrNull { it.x }!!) + drawn + drawn.maxByOrNull { it.x }!!) < 1f)
        val t = chain.centre(b); drag(chain.tip(b), t + Vec2.fromAngle(chain.angle(b) + 0.7f) * (r + 1f)); assertEquals(5, run.at); assertNull(run.step); picture("straight-turned")
        press("leave the lesson"); idle(300)
        // a circle's tip clicks onto it, and it is still straight
        val u = Loci.chain(chain, chain.leads().single())!!.ends!!; val q = u.first.lerp(u.second, 0.2f); val out = (u.second - u.first).normalized().perpendicular()
        val p = pivot(q + out * 80f); drag(chain.tip(p), q + out * 3f); assertNotNull(p.parent); assertEquals(80f, chain.radius(p), 1f); picture("straight-joined"); assertFalse(second(chain.leads().single()).folded)
    }
}

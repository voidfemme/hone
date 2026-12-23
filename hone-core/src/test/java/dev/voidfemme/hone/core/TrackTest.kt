package dev.voidfemme.hone.core

import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Track
import dev.voidfemme.hone.core.apparatus.Tracks
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.Way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Lines of any shape as rails: a tip meets them where its circle touches, and the pen goes on along them. */
class TrackTest {
    private val chain = PivotChain()
    private var off = Vec2.Zero
    private var way: Way? = null
    private var open = false
    private fun lines() = object : Tracks {
        override fun near(at: Vec2, reach: Float) = listOfNotNull(track(-1)).filter { it.distance(at) <= reach }
        override fun track(id: Int) = way?.takeIf { id == -1 }?.let { Track(-1, it, off, open) }
    }
    private val ring = Way((0..90).map { Vec2(300f, 300f) + Vec2.fromAngle((it * 2 * PI / 90).toFloat()) * 100f })
    private val wave = Way((0..200).map { Vec2(100f + 3f * it, 400f + 40f * sin(it * 0.06f)) })
    private fun pull(p: dev.voidfemme.hone.core.apparatus.ChainPivot, to: Vec2) { chain.beginDrag(chain.tip(p))!!.move(to); chain.settleNow() }

    @Test fun meetsWhereItsCircleTouches() {
        way = ring; val p = chain.add(Vec2(300f, 600f), 0f, 60f)
        pull(p, Vec2(304f, 403f)); assertNull("off, it is only a line", p.parent)
        chain.tracks = lines(); pull(p, Vec2(306f, 403f)); assertEquals(-1, p.parent)
        assertEquals(200f, chain.radius(p), 0.2f); assertEquals(0f, chain.tip(p).distanceTo(Vec2(300f, 400f)), 1f)
        // the dot carried round: the tip stays on the ring, on the line between the middles
        for (k in 0..40) { val c = Vec2(300f, 300f) + Vec2.fromAngle((PI / 2 + k * 0.1).toFloat()) * 280f; chain.moveDot(p, c); chain.settleNow(); val t = chain.joints().single().at; assertEquals(100f, t.distanceTo(Vec2(300f, 300f)), 0.3f); assertEquals(180f, t.distanceTo(c), 0.4f) }
        // the page goes up under it, and the line goes
        val r = chain.radius(p); off = Vec2(0f, -15f); chain.tracksMoved(); assertTrue(abs(chain.radius(p) - r) > 1f)
        val was = chain.radius(p); way = null; chain.tracksMoved(); assertEquals("its reach stays", was, chain.radius(p), 0.1f)
        chain.tracks = null; assertNull(p.parent)
    }

    @Test fun thePenGoesOnAlongIt() {
        way = wave; chain.tracks = lines(); val top = wave.at(wave.nearest(Vec2(100f + 3f * 26, 440f)).first)
        val p = chain.add(top + Vec2(0f, 90f), 0f, 40f); pull(p, top + Vec2(1f, 1f)); assertEquals(-1, p.parent)
        val at = chain.joints().single().at; val c = p.centre.value; val r = chain.radius(p)
        val start = (at - c).let { kotlin.math.atan2(it.y, it.x) } - 1f
        val ride = chain.startRide(c + Vec2.fromAngle(start) * r)!!
        for (k in 1..20) ride.move(c + Vec2.fromAngle(start + k * 0.05f) * r)
        for (k in 1..100) ride.move(Vec2(at.x + 3f * k, 440f))
        assertEquals(listOf(p.id, -1), ride.path)
        for (q in ride.points) assertTrue("$q", abs(q.distanceTo(c) - r) < 0.1f || wave.nearest(q).second < 0.05f)
        for (i in 1 until ride.points.size) assertTrue("without a break", ride.points[i].distanceTo(ride.points[i - 1]) < 5f)
        assertTrue(ride.points.last().x > at.x + 200f)
    }

    @Test fun onlyAnOpenLineIsRiddenByItself() {
        way = wave; chain.tracks = lines(); assertNull(chain.railAt(wave.at(100f))); open = true; assertEquals(-1, chain.railAt(wave.at(100f)))
    }

    @Test fun whereItCrossesItselfItStaysOnItsOwnPart() {
        // an eight: the pen goes straight on through the crossing
        val w = Way((0..200).map { val t = it * 2 * PI / 200; Vec2((300 + 100 * sin(t)).toFloat(), (300 + 60 * sin(2 * t)).toFloat()) }); assertTrue(w.closed)
        way = w; open = true; chain.tracks = lines()
        val r = chain.startRide(w.at(20f))!!; for (k in 1..200) r.move(w.at(20f + k * w.long / 200)); assertEquals(w.long, (1 until r.points.size).sumOf { r.points[it].distanceTo(r.points[it - 1]).toDouble() }.toFloat(), w.long * 0.03f)
    }
}

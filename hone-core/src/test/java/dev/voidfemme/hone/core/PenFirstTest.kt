package dev.voidfemme.hone.core

import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What can wait, waits while the pen moves; and all of it is done in the end, once, in order. */
class PenFirstTest {
    /** A screen thread with a clock that is moved by hand. */
    private class Desk {
        var now = 1000L
        private class Later(val at: Long, val order: Int, val go: () -> Unit)
        private val laters = ArrayList<Later>()
        private var n = 0
        val pen = PenFirst({ now }) { ms, go -> laters.add(Later(now + ms, n++, go)) }
        fun pass(ms: Long) {
            val end = now + ms
            while (true) {
                val l = laters.filter { it.at <= end }.minWithOrNull(compareBy({ it.at }, { it.order })) ?: break
                laters.remove(l); now = maxOf(now, l.at); l.go()
            }
            now = end
        }
    }

    // ---------- one case at a time ----------

    @Test fun withThePenAwayNothingWaits() {
        val d = Desk(); val did = ArrayList<String>()
        d.pen.run { did += "run" }; d.pen.before { did += "before" }
        assertEquals(listOf("run", "before"), did)
    }

    @Test fun atTheLiftWhatGoesBeforeTheLineIsDoneAndTheRestFollows() {
        val d = Desk(); val did = ArrayList<String>()
        d.pen.down()
        d.pen.run { did += "a" }; d.pen.before { did += "word" }; d.pen.run { did += "b" }
        repeat(20) { d.pass(16); d.pen.moved() }
        assertEquals(emptyList<String>(), did)
        d.pen.up(); assertEquals(listOf("word"), did)
        d.pass(1); assertEquals(listOf("word", "a", "b"), did)
    }

    @Test fun thePenComingBackStopsTheRest() {
        val d = Desk(); val did = ArrayList<String>()
        d.pen.down()
        // the next line starts while the first piece of work is going on
        d.pen.run { did += "a"; d.pen.down() }; d.pen.run { did += "b" }
        d.pen.up(); d.pass(200)
        assertEquals(listOf("a"), did)
        d.pen.up(); d.pass(1); assertEquals(listOf("a", "b"), did)
    }

    @Test fun laterIsNeverAtOnce() {
        val d = Desk(); val did = ArrayList<String>()
        d.pen.later { did += "a" }; assertEquals(0, did.size); d.pen.run { did += "b" }; assertEquals("nor does what follows overtake it", 0, did.size)
        d.pass(1); assertEquals(listOf("a", "b"), did)
        // asked for at the lift, before the line: it comes after
        d.pen.down(); d.pen.before { d.pen.later { did += "words" } }; d.pen.up(); did += "line"
        d.pass(1); assertEquals(listOf("a", "b", "line", "words"), did)
    }

    @Test fun aPenLyingStillHoldsNothingUp() {
        val d = Desk(); var did = 0
        d.pen.down(); d.pen.run { did++ }; d.pen.before { did++ }
        d.pass(PenFirst.STILL - 1); assertEquals(0, did)
        d.pass(2); assertEquals("a lift that never comes loses nothing", 2, did)
        assertFalse(d.pen.busy)
        d.pen.moved(); assertTrue("it moves again: still the same line", d.pen.busy)
    }

    @Test fun theNewestUnderAKeyIsTheOneThatCounts() {
        val d = Desk(); val did = ArrayList<Int>()
        d.pen.down(); for (i in 1..5) d.pen.run("page") { did += i }
        d.pen.run("other") { did += 9 }; d.pen.cancel("other")
        d.pen.up(); d.pass(1); assertEquals(listOf(5), did)
    }

    @Test fun flushLeavesNothing() {
        val d = Desk(); val did = ArrayList<String>()
        d.pen.down(); d.pen.run { did += "a"; d.pen.run { did += "c" } }; d.pen.run { did += "b" }; d.pen.before { did += "word" }
        d.pen.flush()
        assertEquals(setOf("word", "a", "b", "c"), did.toSet()); assertEquals("word", did[0]); assertEquals(0, d.pen.waiting)
    }

    // ---------- whatever happens ----------

    private sealed interface Move
    private data object Down : Move
    private data object Up : Move
    private data object Flush : Move
    /** Time goes by; with [moving] the pen, if it is down, moves every 8 ms of it. */
    private data class Pass(val ms: Int, val moving: Boolean) : Move
    /** Work comes in: to wait its turn, or to go before the line. [key] 0 is none. */
    private data class Ask(val before: Boolean, val key: Int) : Move
    private data class Cancel(val key: Int) : Move

    private val pass = Arb.bind(Arb.int(1..400), Arb.int(0..5)) { ms, still -> Pass(ms, still != 0) }
    private val ask = Arb.bind(Arb.int(0..1), Arb.int(0..3)) { b, k -> Ask(b == 1, k) }
    private val move: Arb<Move> = Arb.choice(Arb.constant(Down), Arb.constant(Up), pass, pass, pass, ask, ask, ask, Arb.int(1..3).map { Cancel(it) },
        Arb.int(0..9).map { if (it == 0) Flush else Up })

    @Test fun alwaysOnceInOrderAndNeverUnderTheMovingPen() = runBlocking<Unit> {
        checkAll(3000, Arb.list(move, 0..60)) { moves ->
            val d = Desk()
            // the same rules worked out the plain way, to compare with
            class Asked(val id: Int, val before: Boolean, val key: Int)
            val asked = ArrayList<Asked>(); val dropped = HashSet<Int>(); val did = ArrayList<Int>()
            var down = false; var flushing = false
            fun waits(a: Asked) = a.id !in did && a.id !in dropped
            for (m in moves) when (m) {
                Down -> { d.pen.down(); down = true }
                Up -> {
                    val due = asked.filter { it.before && waits(it) }.map { it.id }; val had = did.size; val was = down
                    down = false; d.pen.up()
                    if (was) assertEquals("before the line: all of it, in order, at the lift", due, did.drop(had))
                }
                Flush -> { down = false; flushing = true; d.pen.flush(); flushing = false; assertEquals(0, d.pen.waiting); assertTrue(asked.none(::waits)) }
                is Pass -> if (m.moving) { var left = m.ms; while (left > 0) { d.pen.moved(); val s = minOf(8, left); d.pass(s.toLong()); left -= s }; d.pen.moved() } else d.pass(m.ms.toLong())
                is Ask -> {
                    val a = Asked(asked.size, m.before, m.key)
                    val go = { assertFalse("work under the moving pen", d.pen.busy && !flushing); did += a.id }
                    val key = m.key.takeIf { it > 0 }?.let { "${m.before} $it" }
                    if (key != null) asked.filter { it.key == m.key && it.before == m.before && waits(it) }.forEach { dropped += it.id }
                    asked += a
                    if (m.before) d.pen.before(key, go) else d.pen.run(key, go)
                }
                is Cancel -> {
                    asked.filter { it.key == m.key && waits(it) }.forEach { dropped += it.id }
                    d.pen.cancel("true ${m.key}"); d.pen.cancel("false ${m.key}")
                }
            }
            d.pen.up(); d.pass(10)
            assertEquals("each is done once", did.size, did.toSet().size)
            assertEquals("all that was still wanted, and nothing else", asked.map { it.id }.filter { it !in dropped }.toSet(), did.toSet())
            for (kind in listOf(true, false)) { val o = did.filter { asked[it].before == kind }; assertEquals("in the order asked for", o.sorted(), o) }
            assertEquals(0, d.pen.waiting)
        }
    }

    @Test fun nothingWaitsLongerThanAStillPen() = runBlocking<Unit> {
        checkAll(1000, Arb.list(ask, 1..20), Arb.int(0..3000)) { asks, moving ->
            val d = Desk(); var did = 0
            d.pen.down(); for (a in asks) if (a.before) d.pen.before { did++ } else d.pen.run { did++ }
            var t = 0; while (t < moving) { d.pass(8); d.pen.moved(); t += 8 }
            assertEquals(0, did)
            d.pass(PenFirst.STILL + 1); assertEquals(asks.size, did)
        }
    }
}

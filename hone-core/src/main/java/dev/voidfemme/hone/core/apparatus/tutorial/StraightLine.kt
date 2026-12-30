package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Speed
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import kotlin.math.PI
import kotlin.math.abs

/**
 * A straight line out of two circles (voidfemme, 12/29): two arrows of one length that turn against
 * each other. What the second one draws is an ellipse until they are the same, and then it is flat.
 */
object StraightLine {
    /** The first pivot, and the one its tip is on, of a chain of just those two. */
    private fun PivotChain.pair(): Pair<ChainPivot, ChainPivot>? =
        leads().filter { !isString(it) }.map { from(it) }.filter { it.size == 2 && !it[1].folded }.maxByOrNull { it[1].id }?.let { it[0] to it[1] }

    private fun PivotChain.off(p: Pair<ChainPivot, ChainPivot>) = radius(p.second, true) - radius(p.first, true)
    private fun against(p: Pair<ChainPivot, ChainPivot>) = p.second.reverse && p.second.speed == Speed.ONE

    /** Which way the line goes: half way between the two arrows. */
    private fun PivotChain.way(p: Pair<ChainPivot, ChainPivot>) = angle(p.first, true).let { a -> a + angleDelta(a, angle(p.second, true)) / 2 }

    private fun Observation.straight(): Pair<ChainPivot, ChainPivot>? = chain?.pair()?.takeIf { against(it) && abs(chain.off(it)) <= SAME }

    /** How nearly the same is the same, dp: the ellipse is then thinner than the line that is drawn. */
    private const val SAME = 0.5f
    private const val TURN = (PI / 18).toFloat()

    private const val NOT_AGAINST = "The second pivot has to turn against the first, just as fast. Tap its number and type 1. If the dashed line is still a circle, tap its red dot."

    private fun Observation.unlike(): String? {
        val c = chain ?: return null; val p = c.pair() ?: return null
        return if (!against(p)) NOT_AGAINST else if (c.off(p) > SAME) "The second arrow is a little too long." else if (c.off(p) < -SAME) "The second arrow is a little too short." else null
    }

    val lesson = Lesson("straight", "A straight line from two circles", Stamp.BAR, listOf(
        Step("straight.place", emptySet(), "Place two pivots",
            "Drag two pivots out of the supply onto the page. Leave about three fingers between them.",
            goal = { o, _ -> (o.chain?.pivots?.size ?: 0) >= 2 },
            demo = {
                chain.add(middle, angle = 2f, length = 60f); chain.add(middle + Vec2(80f, 0f), angle = 0.6f, length = 50f)
                chain.settleNow(); frame()
            }),
        Step("straight.link", emptySet(), "Tip on a dot",
            "Drag one pivot's arrow until its tip is on the other one's red dot. The dashed line is an ellipse: what the second arrow will draw.",
            goal = { o, _ -> o.chain?.pair() != null },
            demo = {
                val (a, b) = chain.pivots.takeLast(2)
                chain.beginDrag(chain.tip(a))?.move(chain.centre(b)); chain.settleNow(); frame()
            }),
        Step("straight.same", emptySet(), "Two arrows the same",
            "Pull the second arrow's tip in or out. The nearer its length is to the first arrow's, the flatter the ellipse. It clicks where they are the same, and there it is a straight line.",
            goal = { o, _ -> !o.engine.isHeld && o.straight() != null },
            miss = { o -> o.unlike() },
            demo = {
                val (a, b) = chain.pair()!!
                chain.beginDrag(chain.tip(b))?.move(chain.centre(b) + Vec2.fromAngle(chain.angle(b)) * chain.radius(a)); chain.settleNow(); frame()
            }),
        Step("straight.draw", emptySet(), "Go round, draw straight",
            "Go round the first pivot's circle with the pen. The two arrows turn against each other: what one does sideways the other undoes, so the tip only goes to and fro. The line is four arrows long.", pen = true,
            goal = { o, _ -> o.straight() != null && o.any<Event.Ride>() },
            miss = { o -> o.unlike() },
            demo = {
                val c = chain.leadCircle(chain.leads().last())!!; val from = chain.angle(chain.leads().last())
                val pen = (0..185 step 5).map { c.c + Vec2.fromAngle(from + it * PI.toFloat() / 180f) * c.r }
                chain.startLinkedRide(pen.first())?.let { r -> for (p in pen.drop(1)) r.move(p); r.end(); tracker.note(Event.Ride(r.path)) }
                chain.settleNow(); frame()
            }),
        Step("straight.turn", emptySet(), "Point it where you want it",
            "Swing the second arrow round its dot, and keep it as long as it is. The line turns too, half as far, always with the first dot at its middle.",
            goal = { o, m ->
                val p = o.straight()
                if (p == null) false
                else {
                    val now = o.chain!!.way(p); val was = m.value ?: now.also { m.value = it }
                    // a line pointing one way points the other way as well
                    val d = abs(angleDelta(was, now)); !o.engine.isHeld && minOf(d, PI.toFloat() - d) >= TURN
                }
            },
            miss = { o -> o.unlike() },
            demo = {
                frame(); val b = chain.pair()!!.second
                chain.beginDrag(chain.tip(b))?.move(chain.centre(b) + Vec2.fromAngle(chain.angle(b) + 0.9f) * chain.radius(b)); chain.settleNow(); frame()
            }),
    ), finish = "Another pivot's tip clicks onto the dashed line, and so does an ellipse's second arrow. Then the pen goes from the curve onto the straight and off again.")
}

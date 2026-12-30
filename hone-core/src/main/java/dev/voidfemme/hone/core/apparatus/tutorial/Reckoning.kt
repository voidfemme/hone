package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.prickPoint
import kotlin.math.abs
import kotlin.math.log10

/**
 * A calculator you draw yourself (voidfemme, 12/29: "instructions on how to draw your own calculator that the pivots can
 * sit on top of and help you geometrically compute things"). The marks are left with the red tips and the instruments do
 * the reckoning on them: widths end to end add; on a line where every number stands as far along as its logarithm, the
 * same adding multiplies; and arrows tip to dot add as vectors. The goals read the marks on the page ([Drawing.marks]).
 */
object Reckoning {
    /** How near a mark counts, mm: a red tip that settled is on it, one put there by eye is within this. */
    private const val NEAR = 0.9

    private fun Observation.mm(v: Float) = v * mmPerUnit
    private fun Observation.at(p: Vec2) = drawing.marks.any { mm(it.distanceTo(p)) <= NEAR }

    private const val TAP = "Tap the reading on the thin line between the legs"
    private const val NOT_LEVEL = "The new mark is off the line of the others. Tap it again to take it away, and let the red tip settle on the mark first."

    // ---------- 1. Widths add ----------

    /** Marks this many mm from the first, in one straight line; [first] and which way they go. */
    private class Row(val first: Vec2, val along: Vec2)
    private fun Observation.row(vararg mm: Double): Row? {
        val m = drawing.marks
        for (a in m) for (b in m) {
            if (a === b || abs(mm(a.distanceTo(b)) - mm[0]) > NEAR) continue
            val u = (b - a).normalized()
            if (mm.all { at(a + u * (it / mmPerUnit).toFloat()) }) return Row(a, u)
        }
        return null
    }

    /** The two red tips stand on [a] and [b], and nothing is held. */
    private fun Observation.spans(a: Vec2, b: Vec2): Boolean {
        if (engine.isHeld || !engine.measuring) return false
        val p = engine.prickPoint(0); val q = engine.prickPoint(1)
        fun on(x: Vec2, y: Vec2) = mm(x.distanceTo(y)) <= NEAR
        return on(p, a) && on(q, b) || on(p, b) && on(q, a)
    }
    private fun Row.spot(o: Observation, mm: Double) = first + along * (mm / o.mmPerUnit).toFloat()

    val adding = Lesson("add", "1. Widths that add", Stamp.BAR, listOf(
        Step("add.first", emptySet(), "Three centimetres",
            "Drag the apparatus onto the page and pull a leg out. $TAP and type 3 cm. Then tap each red tip with the pen: it leaves a small cross.", pen = true,
            goal = { o, _ -> o.row(30.0) != null },
            miss = { o -> if (o.drawing.marks.size >= 2) "Those two aren't 3 cm apart. Tap one again to take it away, type 3 cm, and mark both tips without moving anything." else null },
            demo = {}),
        Step("add.second", emptySet(), "And four more",
            "Type 4 cm. Carry the apparatus by its red dot, up or down first and then along, until the left red tip settles on the second cross. Tap the right tip with the pen.", pen = true,
            goal = { o, _ -> o.row(30.0, 70.0) != null },
            miss = { o -> if (o.drawing.marks.size >= 3) NOT_LEVEL else null },
            demo = {}),
        Step("add.read", emptySet(), "Read the sum",
            "Carry the left red tip back to the first cross. Slide the red dot a little to one side, so that each leg moves by itself, and pull the right leg until its tip settles on the last cross. The reading is the sum.",
            goal = { o, _ -> o.row(30.0, 70.0)?.let { r -> o.spans(r.first, r.spot(o, 70.0)) } == true },
            miss = { null }, demo = {}),
        Step("add.less", emptySet(), "Take two away",
            "Type 2 cm. Put the right red tip on the last cross and tap the left one with the pen. Going back takes away: that cross is 5 cm from the first.", pen = true,
            goal = { o, _ -> o.row(30.0, 50.0, 70.0) != null },
            miss = { o -> if (o.drawing.marks.size >= 4) NOT_LEVEL else null },
            demo = {}),
    ), inOrder = true, finish = "3 and 4 is 7, less 2 is 5. The calipers carry a number from place to place, and forward adds while back takes away. In the next one the same moves multiply.",
        sketch = Sketch(crosses(0, 0f, 3f) + Mark.Line(0, Vec2(0f, 0f), Vec2(3f, 0f)) + crosses(1, 7f) + Mark.Line(1, Vec2(3f, 0f), Vec2(7f, 0f)) +
            Mark.Line(2, Vec2(0f, -1f), Vec2(7f, -1f)) + crosses(3, 5f)))

    private fun crosses(step: Int, vararg x: Float): List<Mark> = x.map { Mark.Line(step, Vec2(it, -0.5f), Vec2(it, 0.5f)) }

    // ---------- 2. A line that multiplies ----------

    /** How far along the line [n] stands, mm: 1 at its beginning and 10 at its end. */
    fun place(n: Int): Double = LONG * log10(n.toDouble())
    private const val LONG = 100.0

    /** The line from 1 to 10, with a cross at every one of [n]. Between two ways round, the one from left to right. */
    private fun Observation.scale(vararg n: Int): Row? {
        val m = drawing.marks
        for (a in m) for (b in m) {
            if (a === b || abs(mm(a.distanceTo(b)) - LONG) > NEAR) continue
            val u = (b - a).normalized()
            if (abs(u.x) > 0.01f && u.x < 0f) continue
            if (n.all { at(a + u * (place(it) / mmPerUnit).toFloat()) }) return Row(a, u)
        }
        return null
    }
    private fun Observation.ruled(): Boolean = scale()?.let { r -> val e = r.spot(this, LONG); drawing.lines.any { l -> mm(l.off(r.first)) <= NEAR && mm(l.off(e)) <= NEAR && mm(l.length) >= 0.85 * LONG } } == true
    private fun Observation.wrong(before: Int) = if (drawing.marks.size > before) "One of the crosses isn't where its number goes. Tap it again with the red tip to take it away. Is the width as typed, and did the left tip settle?" else null

    val multiplying = Lesson("times", "2. A line that multiplies", Stamp.BAR, listOf(
        Step("times.ends", emptySet(), "One and ten",
            "Drag the apparatus onto the page and pull a leg out. $TAP and type 10 cm. Tap both red tips with the pen. The left cross is 1 and the right one is 10: write the numbers under them, here and in every step.", pen = true,
            goal = { o, _ -> o.scale() != null },
            miss = { o -> if (o.drawing.marks.size >= 2) "Those two aren't 10 cm apart. If 10 cm doesn't fit on the paper, turn the tablet on its side. Then tap the crosses away and mark both tips again." else null },
            demo = {}),
        Step("times.line", emptySet(), "The line between",
            "Leave the legs where they are. The arrow's tip rests level with the red tips: put the pen on the arrow and rule from one cross to the other.", pen = true,
            goal = { o, _ -> o.ruled() },
            miss = { o -> if (o.drawing.lines.isNotEmpty()) "Draw all the way, from the one cross to the other. If the line runs above them, the pen was on the red dot: undo it and use the arrow." else null },
            demo = {}),
        Step("times.two", emptySet(), "Twice, and twice again",
            "Type 3.01 cm. That width is \"times 2\". Put the left red tip on 1 and mark the right one: 2. Carry the left tip to 2 and mark again: 4. Once more from 4: that is 8.", pen = true,
            goal = { o, _ -> o.scale(2, 4, 8) != null }, miss = { o -> o.wrong(4) }, demo = {}),
        Step("times.three", emptySet(), "Three times",
            "Type 4.77 cm, which is \"times 3\". From 1 it reaches 3, from 2 it reaches 6, and from 3 it reaches 9. Mark all three.", pen = true,
            goal = { o, _ -> o.scale(2, 3, 4, 6, 8, 9) != null }, miss = { o -> o.wrong(7) }, demo = {}),
        Step("times.rest", emptySet(), "Five and seven",
            "Going back divides. Type 3.01 cm again, put the right red tip on 10 and mark the left one: half of 10 is 5. No step reaches 7, so type 8.45 cm and mark it from 1.", pen = true,
            goal = { o, _ -> o.scale(2, 3, 4, 5, 6, 7, 8, 9) != null }, miss = { o -> o.wrong(9) }, demo = {}),
        Step("times.take", emptySet(), "Take a number",
            "Now it reckons. Type nothing: put the left red tip on 1, slide the red dot a little to one side, and pull the right leg until its tip settles on 5. The calipers hold \"times 5\".",
            goal = { o, _ -> o.scale(5)?.let { r -> o.spans(r.first, r.spot(o, place(5))) } == true }, demo = {}),
        Step("times.carry", emptySet(), "Carry it to another",
            "Carry the apparatus until the left red tip settles on 2. The right one points to the answer.",
            goal = { o, _ -> o.scale(2, 5)?.let { r -> o.spans(r.spot(o, place(2)), r.spot(o, LONG)) } == true }, demo = {}),
    ), inOrder = true, finish = "Twice 5 is 10. Any two numbers work, also the ones between the crosses. If the right tip would run past 10, open the calipers from the second number to 10 instead, put the right tip on the first number, and read the left one, times ten. People reckoned like this for more than three hundred years, first with dividers and then with slide rules.",
        sketch = Sketch(crosses(0, 0f, 10f) + Mark.Line(1, Vec2(0f, 0f), Vec2(10f, 0f)) + crosses(2, 3.01f, 6.02f, 9.03f) + crosses(3, 4.77f, 7.78f, 9.54f) + crosses(4, 6.99f, 8.45f) +
            Mark.Line(5, Vec2(0f, -1f), Vec2(6.99f, -1f)) + Mark.Line(6, Vec2(3.01f, -1.6f), Vec2(10f, -1.6f))))

    // ---------- 3. Arrows that add ----------

    /** Two linked pivots, the first and the one on its tip. */
    private fun Observation.two(): Pair<ChainPivot, ChainPivot>? { val c = chain ?: return null; return c.leads().filter { !c.isString(it) }.map { c.from(it) }.firstOrNull { it.size == 2 }?.let { it[0] to it[1] } }
    /** From the first dot to the last tip. */
    private fun Observation.sum(): Vec2? = two()?.let { (a, b) -> chain!!.tip(b, true) - a.centre.target }

    val arrows = Lesson("arrows", "3. Arrows that add", Stamp.TRIANGLE, listOf(
        Step("arrows.place", emptySet(), "Two arrows",
            "Drag two pivots onto the page. Turn and pull their arrows until they point different ways. Each arrow is a walk: so far, in that direction.",
            goal = { o, _ -> o.chain?.pivots.orEmpty().filter { !it.folded }.let { l -> l.any { a -> l.any { b -> a !== b && abs(angleDelta(o.chain!!.angle(a, true), o.chain.angle(b, true))) > 0.35f } } } },
            demo = {}),
        Step("arrows.link", emptySet(), "One after the other",
            "Pull the first arrow until its tip settles on the second pivot's red dot. Now the second walk begins where the first one ends. Either can still be changed: carry a dot, or turn the last arrow.",
            goal = { o, _ -> o.two() != null }, demo = {}),
        Step("arrows.marks", emptySet(), "Where it begins and ends",
            "Take the apparatus out and pull a leg out. Carry a red tip onto the first red dot and tap that tip with the pen. Then do the same at the tip of the last arrow.", pen = true,
            goal = { o, _ -> o.two()?.let { (a, b) -> o.at(a.centre.target) && o.at(o.chain!!.tip(b, true)) } == true },
            miss = { o -> if (o.drawing.marks.isNotEmpty()) "One cross goes on the first pivot's red dot, the other at the last arrow's tip." else null }, demo = {}),
        Step("arrows.sum", emptySet(), "The sum is an arrow",
            "Carry the two aside by the line between them. Drag out a third pivot, put its red dot on the first cross and its arrow's tip on the other. That one arrow does what the two did together.",
            goal = { o, _ -> val c = o.chain; val s = o.sum(); val two = o.two()
                c != null && s != null && two != null && c.pivots.any { p -> p !== two.first && p !== two.second && !p.folded && p.guest == null && o.mm((c.tip(p, true) - p.centre.target).distanceTo(s)) <= NEAR } },
            miss = { null }, demo = {}),
    ), inOrder = true, finish = "Link them the other way round and you end at the same place: the order doesn't matter. Two pushes on one thing add like this, and so do a boat and its river.",
        sketch = Vec2(4f, -1f).let { a -> val b = Vec2(5.5f, -4f)
            Sketch(listOf(Mark.Dot(0, Vec2(0f, 0f)), Mark.Line(0, Vec2(0f, 0f), a), Mark.Dot(1, a), Mark.Line(1, a, b), *crosses(2, 0f).toTypedArray(), Mark.Line(2, b - Vec2(0f, 0.5f), b + Vec2(0f, 0.5f)), Mark.Line(3, Vec2(0f, 0f), b))) })

    val all = listOf(adding, multiplying, arrows)
}

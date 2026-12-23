package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import dev.voidfemme.hone.core.apparatus.ApparatusConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One shape of a chapter's small picture: the step (from 0) that draws it, in the picture's own units (y down). */
sealed class Mark(val step: Int) {
    class Circle(step: Int, val c: Vec2, val r: Float) : Mark(step)
    class Line(step: Int, val a: Vec2, val b: Vec2) : Mark(step)
    /** Where the red dot goes. */
    class Dot(step: Int, val at: Vec2) : Mark(step)
}

/** A chapter's picture. [shape]: the corners of what it makes, filled in once the chapter is done. */
class Sketch(val marks: List<Mark>, val shape: List<Vec2> = emptyList())

/**
 * Constructions out of Euclid's Elements, done with the apparatus (voidfemme, 12/22: chapter by
 * chapter, only instructions). Each chapter has its own page; its steps are done in order, and
 * the goals read the circles and lines on that page ([Drawing]).
 *
 * The apparatus is both of Euclid's tools: with the arrow out it is the compass, and it keeps
 * its opening as it is carried; with a leg on two edges it is the ruler, and the thin line
 * between the legs shows where the line will go before it is drawn.
 */
object Chapters {
    // How near counts, in dp or as a share of the circle's size. Lines are aimed by eye, so these are
    // a hand's accuracy, not the engine's.
    private const val ON = 4f
    private const val LOOSE = 0.05f
    internal fun near(r: Float) = max(ON, LOOSE * r)

    private val Observation.tipDistance get() = engine.kin.tipDistance(engine.targetPose())
    private val Observation.pageShort get() = engine.bounds?.let { min(it.width, it.height) } ?: 0f
    private val Observation.pageWide get() = engine.bounds?.width ?: 0f
    /** Compass, legs in: the pen on the arrow draws a circle. */
    private val Observation.circleReady get() = mode == Mode.B && engine.compass
    private val Observation.whole get() = drawing.circles.filter { it.whole }

    /** The biggest opening that leaves room for the chapter's circles, and the smallest worth drawing. */
    private const val WIDEST = 0.24f
    private const val NARROWEST = 80f

    internal fun Drawing.through(a: Vec2, b: Vec2, by: Float) =
        lines.any { l -> l.off(a) <= by && l.off(b) <= by && l.away(a) <= 2.5f * by && l.away(b) <= 2.5f * by }

    /** The red dot rests on [from] and the thin line runs through [to]. */
    private fun Observation.aimed(from: Vec2, to: Vec2): Boolean {
        if (mode != Mode.B1 && mode != Mode.C && mode != Mode.D) return false
        val p = engine.targetPose()
        return p.pivot.distanceTo(from) <= ON &&
            Drawing.offLine(to, p.pivot, p.pivot + Vec2.fromAngle(p.angle)) <= 1.5f + 0.02f * from.distanceTo(to)
    }

    private fun Observation.onAny(places: List<Vec2>) = places.any { engine.pivot.target.distanceTo(it) <= ON }

    /** Two circles the same size, each centred on the other: the start of the first and third chapters. */
    internal class Pair2(val a: Vec2, val b: Vec2, val r: Float) {
        /** The two places they cross. */
        val tops: List<Vec2> = ((b - a).perpendicular() * (sqrt(3f) / 2f)).let { up -> val m = (a + b) * 0.5f; listOf(m - up, m + up) }
    }

    internal fun Drawing.onLine(c: Drawing.Circle) = lines.any { it.off(c.c) <= ON && it.away(c.c) <= ON && it.length >= 2.5f * c.r }

    internal fun Drawing.pairs(): List<Pair2> {
        val on = circles.filter { it.whole && onLine(it) }
        return on.flatMap { p -> on.filter { q -> q !== p && abs(p.r - q.r) <= LOOSE * p.r && abs(p.c.distanceTo(q.c) - p.r) <= near(p.r) }.map { Pair2(p.c, it.c, p.r) } }
    }

    private fun Drawing.circleAt(c: Vec2, r: Float) = circles.any { it.whole && it.c.distanceTo(c) <= near(r) && abs(it.r - r) <= LOOSE * r }

    // ---------- what went wrong, in a few words ----------

    private const val NOT_ROUND = "Not all the way round yet. Go round again, over the same circle."
    private const val OPENING_MOVED = "That circle is a different size. Undo it, set the arrow back to the first circle, and go round again."
    private const val OFF_AIM = "The line missed. Undo it and line up again."

    /** Between the edges with the arrow still out, its tip rules a second line beside yours. */
    private fun Observation.arrowOut(): String? =
        if (mode == Mode.D && engine.compass) "The arrow is out, so its tip draws a second line. Push the arrow in first." else null

    private fun Observation.missedCircle(r: Float?, place: String): String? {
        val c = drawing.circles.maxByOrNull { it.turn } ?: return null
        return when {
            drawing.circles.any { !it.whole } -> NOT_ROUND
            r != null && drawing.circles.any { abs(it.r - r) > LOOSE * r } -> OPENING_MOVED
            c.whole -> place
            else -> null
        }
    }

    // ---------- the shared first steps ----------

    private fun longLine(id: String) = Step(id, emptySet(), "Rule a long line",
        "Drag the red dot to the middle of the page. Pull one leg out to the left edge and the other to the right edge. Then put the pen on the red dot and draw along.",
        pen = true,
        goal = { o, _ -> o.drawing.lines.any { it.length >= 0.55f * o.pageWide } },
        miss = { o -> if (o.drawing.lines.isNotEmpty()) "Longer: most of the way across the page. Carry on from where you stopped." else null },
        demo = { deploy(); wall(1); wall(0); val y = pivot.y; rule(Vec2(bounds.left + 60f, y), Vec2(bounds.right - 60f, y)) })

    /**
     * [up]: how many openings the figure rises over its line. Its top point stays clear of the
     * page's edge, or there would be no room for a leg there when it comes to ruling from it.
     */
    private fun openArrow(id: String, up: Float) = Step(id, emptySet(), "Make it a compass",
        "Tap the red dot with a finger: the legs go in. Drag the dot a little and the apparatus opens. Then pull the arrow straight out, a finger's length from the dot.",
        goal = { o, _ -> o.whole.isNotEmpty() || (!o.engine.isHeld && o.circleReady && o.tipDistance >= NARROWEST && o.tipDistance <= widest(o.engine.bounds, o.drawing, up)) },
        miss = { o ->
            when {
                !o.circleReady -> null
                o.tipDistance < NARROWEST -> "A little further out."
                o.tipDistance > widest(o.engine.bounds, o.drawing, up) -> "Too far: the circles need room. Push the arrow back in a little."
                else -> null
            }
        },
        demo = { compass(min(150f, widest(bounds, lines(), up) - 4f)) })

    private const val LEG_ROOM = 60f

    private fun widest(page: WorkspaceBounds?, d: Drawing, up: Float): Float {
        val b = page ?: return 0f
        val line = d.lines.maxByOrNull { it.length }?.let { (it.a.y + it.b.y) / 2f } ?: ((b.top + b.bottom) / 2f)
        return min(WIDEST * min(b.width, b.height), (line - b.top - LEG_ROOM) / up).coerceAtLeast(NARROWEST + 12f)
    }

    private fun firstCircle(id: String, where: String) = Step(id, emptySet(), "The first circle",
        "With a finger, carry the red ring onto the line, $where. It settles there. Then put the pen on the arrow and go all the way round.",
        pen = true,
        goal = { o, _ -> o.whole.any { o.drawing.onLine(it) } },
        miss = { o -> o.missedCircle(null, "The middle of that circle is off the line. Undo it, and let the ring settle on the line first.") },
        demo = {
            val l = lines().lines.maxBy { it.length }
            val r = opening
            carry(l.a.lerp(l.b, 0.5f) + Vec2(-r / 2f, 0f)); circle()
        })

    private fun secondCircle(id: String) = Step(id, emptySet(), "The second circle",
        "Leave the arrow as it is. Carry the ring along to where the circle crosses the line, and go round again.",
        pen = true,
        goal = { o, _ -> o.drawing.pairs().isNotEmpty() },
        miss = { o -> o.missedCircle(o.whole.firstOrNull { o.drawing.onLine(it) }?.r, "The ring goes where the first circle crosses the line. Undo that circle and try from there.") },
        demo = { val c = lines().circles.first(); carry(c.c + Vec2(c.r, 0f)); circle() })

    // ---------- 1. Three equal sides (Elements I.1) ----------

    private val S3 = sqrt(3f) / 2f

    val triangle = Lesson("euclid1", "1. Three equal sides", Stamp.TRIANGLE, listOf(
        longLine("euclid1.line"),
        openArrow("euclid1.arrow", S3),
        firstCircle("euclid1.first", "near its middle"),
        secondCircle("euclid1.second"),
        Step("euclid1.aim", emptySet(), "Line up a side",
            "Push the arrow back in. Carry the red dot to where the two circles cross: it settles there. Pull one leg out sideways, a good way. Then turn the arrow with a finger until the thin line settles on the middle of one circle.",
            goal = { o, _ -> o.sides().any { (p, q) -> o.drawing.through(p, q, near(p.distanceTo(q))) || (!o.engine.isHeld && o.aimed(p, q)) } },
            miss = { o -> o.missedAim(o.drawing.pairs().flatMap { it.tops }, "Not quite through the middle yet. Turn the arrow a little more.") },
            demo = { val p = pair(); arrowIn(); carry(p.tops[0]); aim(p.a) }),
        Step("euclid1.side", emptySet(), "Rule the side",
            "Pull each leg on to the edge of the page. The slant stays. Then put the pen on the red dot and draw to the middle you lined up with.",
            pen = true,
            goal = { o, _ -> o.sides().any { (p, q) -> o.drawing.through(p, q, near(p.distanceTo(q))) } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 1) "Draw the whole way, from the crossing to the middle of the circle. If the line is off to one side, undo it and line up again." else null },
            demo = { val p = pair(); wall(1); wall(0); rule(p.tops[0], p.a) }),
        Step("euclid1.last", emptySet(), "The last side",
            "Tap the red dot, then drag it a little to open. Carry it back to the same crossing, line up with the middle of the other circle, and rule that side the same way.",
            pen = true,
            goal = { o, _ -> o.drawing.pairs().any { p -> p.tops.any { t -> o.drawing.through(t, p.a, near(p.r)) && o.drawing.through(t, p.b, near(p.r)) } } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 2) OFF_AIM else null },
            demo = { val p = pair(); reopen(); carry(p.tops[0]); aim(p.b); wall(1); wall(0); rule(p.tops[0], p.b) }),
    ), inOrder = true, finish = "Three sides, all the same length. The arrow never moved, so they had to be.",
        sketch = Vec2(0f, 0f).let { a -> val b = Vec2(1f, 0f); val t = Vec2(0.5f, -S3)
            Sketch(listOf(
                Mark.Line(0, Vec2(-1.2f, 0f), Vec2(2.2f, 0f)), Mark.Dot(2, a), Mark.Circle(2, a, 1f), Mark.Dot(3, b), Mark.Circle(3, b, 1f),
                Mark.Dot(4, t), Mark.Line(5, t, a), Mark.Dot(6, t), Mark.Line(6, t, b)), listOf(a, b, t)) })

    /** Every side still to rule in the first chapter: from a crossing of the two circles to either middle. */
    private fun Observation.sides() = drawing.pairs().flatMap { p -> p.tops.flatMap { t -> listOf(t to p.a, t to p.b) } }

    private fun Observation.missedAim(from: List<Vec2>, turn: String): String? = when {
        mode != Mode.B1 -> null
        !onAny(from) -> "The red dot isn't on the crossing. Carry it there and let it settle."
        else -> turn
    }

    // ---------- 2. A line cut in half (Elements I.10 and I.11) ----------

    /** A line short enough to have a circle at each end. */
    internal fun Drawing.short(page: WorkspaceBounds): List<Drawing.Line> = min(page.width, page.height).let { side ->
        lines.filter { l ->
            l.length in SHORTEST * side..LONGEST * side &&
                listOf(l.a, l.b).all { it.x - page.left >= ENDS_CLEAR * page.width && page.right - it.x >= ENDS_CLEAR * page.width }
        }
    }

    private fun Observation.short(): List<Drawing.Line> = engine.bounds?.let { drawing.short(it) }.orEmpty()

    private const val SHORTEST = 0.22f
    private const val LONGEST = 0.42f
    private const val ENDS_CLEAR = 0.25f

    /** The line with a circle at both ends, big enough to cross, and where they cross. */
    internal class Halving(val a: Vec2, val b: Vec2, val r: Float) {
        val mid = (a + b) * 0.5f
        val tops: List<Vec2> = run {
            val h = sqrt(max(0f, r * r - a.distanceTo(b).let { it * it } / 4f))
            val up = (b - a).normalized().perpendicular() * h
            listOf(mid - up, mid + up)
        }
    }

    internal fun Drawing.halvings(page: WorkspaceBounds): List<Halving> = short(page).flatMap { l ->
        circles.filter { it.whole && it.r > 0.52f * l.length && it.c.distanceTo(l.a) <= near(it.r) && circleAt(l.b, it.r) }.map { Halving(l.a, l.b, it.r) }
    }

    private fun Observation.halvings(): List<Halving> = engine.bounds?.let { drawing.halvings(it) }.orEmpty()

    val half = Lesson("euclid2", "2. A line cut in half", Stamp.BAR, listOf(
        Step("euclid2.line", emptySet(), "Rule a short line",
            "Drag the red dot to the middle of the page and pull a leg out to each edge. Slide the dot a little to the left with a finger. Then draw with the pen on the dot, as far again past the middle, and stop.",
            pen = true,
            goal = { o, _ -> o.short().isNotEmpty() },
            miss = { o ->
                val l = o.drawing.lines.lastOrNull()
                when {
                    l == null -> null
                    l.length > LONGEST * o.pageShort -> "Too long: each end needs room for a circle. Undo it and draw a shorter one."
                    l.length < SHORTEST * o.pageShort -> "A little longer."
                    else -> "Too near the edge. Undo it and draw one in the middle of the page."
                }
            },
            demo = {
                deploy(); wall(1); wall(0)
                val c = Vec2((bounds.left + bounds.right) / 2f, pivot.y); val h = 0.17f * min(bounds.width, bounds.height)
                drag(pivot, c - Vec2(h, 0f)); rule(pivot, c + Vec2(h, 0f))
            }),
        Step("euclid2.arrow", emptySet(), "More than half",
            "Tap the red dot, drag it a little to open, and pull the arrow out. Make the distance from dot to arrow tip more than half your line, but not longer than the line.",
            goal = { o, _ -> o.whole.isNotEmpty() || (!o.engine.isHeld && o.circleReady && o.short().any { o.tipDistance in 0.56f * it.length..1.02f * it.length }) },
            miss = { o ->
                val l = o.short().firstOrNull()?.length
                when {
                    l == null || !o.circleReady -> null
                    o.tipDistance < 0.56f * l -> "Further out: it has to reach past the middle of the line."
                    o.tipDistance > 1.02f * l -> "Not so far: no longer than the line."
                    else -> null
                }
            },
            demo = { compass(0.8f * lines().lines.first().length) }),
        Step("euclid2.first", emptySet(), "A circle at one end",
            "Carry the ring to one end of the line. It settles on the end. Go all the way round with the pen on the arrow.",
            pen = true,
            goal = { o, _ -> o.short().any { l -> o.whole.any { c -> c.r > 0.52f * l.length && min(c.c.distanceTo(l.a), c.c.distanceTo(l.b)) <= near(c.r) } } },
            miss = { o -> o.missedCircle(null, "The ring goes right on the end of the line. Undo that circle and try again.") },
            demo = { carry(lines().lines.first().a); circle() }),
        Step("euclid2.second", emptySet(), "A circle at the other end",
            "Leave the arrow as it is. Carry the ring to the other end and go round again.",
            pen = true,
            goal = { o, _ -> o.halvings().isNotEmpty() },
            miss = { o -> o.missedCircle(o.whole.firstOrNull()?.r, "The ring goes right on the other end of the line. Undo that circle and try again.") },
            demo = { carry(lines().lines.first().b); circle() }),
        Step("euclid2.aim", emptySet(), "Line up the crossings",
            "Push the arrow back in. The circles cross twice: carry the red dot to one crossing. Pull a leg out a good way, then turn the arrow with a finger until the thin line settles on the other crossing.",
            goal = { o, _ -> o.halvings().any { h -> o.drawing.through(h.tops[0], h.tops[1], near(h.r)) ||
                (!o.engine.isHeld && (o.aimed(h.tops[0], h.tops[1]) || o.aimed(h.tops[1], h.tops[0]))) } },
            miss = { o -> o.missedAim(o.halvings().flatMap { it.tops }, "Not quite through the other crossing yet. Turn the arrow a little more.") },
            demo = { val h = halving(); arrowIn(); carry(h.first); aim(h.second) }),
        Step("euclid2.cut", emptySet(), "Cut the line",
            "Pull each leg on to the edge of the page. Then put the pen on the red dot and draw from one crossing to the other.",
            pen = true,
            goal = { o, _ -> o.halvings().any { h -> o.drawing.through(h.tops[0], h.tops[1], near(h.r)) } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 1) "Draw the whole way, from one crossing to the other. If the line is off to one side, undo it and line up again." else null },
            demo = { val h = halving(); wall(1); wall(0); rule(h.first, h.second) }),
        Step("euclid2.middle", emptySet(), "Find the middle",
            "Tap the red dot, then drag it a little to open. Carry it to where the two lines cross. That is the middle of your first line.",
            goal = { o, _ -> !o.engine.isHeld && (o.mode == Mode.B || o.mode == Mode.B1) && o.halvings().any { o.engine.pivot.target.distanceTo(it.mid) <= near(it.r) } },
            miss = { null },
            demo = { reopen(); carry(lines().lines.first().let { (it.a + it.b) * 0.5f }) }),
    ), inOrder = true, finish = "Two equal halves, and the new line stands straight up from the old one. Use this any time you need a middle or a square corner.",
        sketch = Vec2(0f, 0f).let { a -> val b = Vec2(1f, 0f); val r = 0.8f; val h = sqrt(r * r - 0.25f)
            val t = Vec2(0.5f, -h); val u = Vec2(0.5f, h)
            Sketch(listOf(
                Mark.Line(0, a, b), Mark.Dot(2, a), Mark.Circle(2, a, r), Mark.Dot(3, b), Mark.Circle(3, b, r),
                Mark.Dot(4, t), Mark.Line(5, t, u), Mark.Dot(6, Vec2(0.5f, 0f)))) })

    // ---------- 3. A square (Elements I.46, with one opening of the compass) ----------

    /**
     * The square's plan from its first two circles: [p] and [q] are the third and fourth circles'
     * middles, [r] the crossing straight over [a], [d] and [e] the top corners.
     */
    internal class Plan(val a: Vec2, val b: Vec2, val size: Float, val p: Vec2) {
        val q = a + p - b
        val r = p + q - a
        val d = a + (r - a).normalized() * size
        val e = d + b - a
    }

    internal fun Drawing.plans() = pairs().flatMap { t -> t.tops.map { Plan(t.a, t.b, t.r, it) } }
    internal fun Drawing.has(p: Vec2, s: Float) = circleAt(p, s)

    val square = Lesson("euclid3", "3. A square", Stamp.SQUARE, listOf(
        longLine("euclid3.line"),
        openArrow("euclid3.arrow", 2f * S3),
        firstCircle("euclid3.first", "a little left of its middle"),
        secondCircle("euclid3.second"),
        Step("euclid3.third", emptySet(), "The third circle",
            "Leave the arrow as it is. Carry the ring to where the two circles cross, above the line, and go round.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.has(it.p, it.size) } },
            miss = { o -> o.missedCircle(o.drawing.pairs().firstOrNull()?.r, "The ring goes where the first two circles cross. Undo that circle and try from there.") },
            demo = { carry(plan().p); circle() }),
        Step("euclid3.fourth", emptySet(), "The fourth circle",
            "The new circle crosses the first one twice: on the line, and up to the left. Carry the ring to the one up on the left and go round.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.has(it.p, it.size) && o.drawing.has(it.q, it.size) } },
            miss = { o -> o.missedCircle(o.drawing.pairs().firstOrNull()?.r, "The ring goes where the third circle crosses the first one, away from the line. Undo that circle and try from there.") },
            demo = { carry(plan().q); circle() }),
        Step("euclid3.up", emptySet(), "Straight up",
            "Push the arrow in. Carry the red dot to the highest crossing, where the last two circles meet. Pull a leg out, and turn the arrow until the thin line settles on the middle of the first circle. Pull both legs to the edges and rule from crossing to middle.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.has(it.q, it.size) && o.drawing.has(it.p, it.size) && o.drawing.through(it.r, it.a, near(it.size)) } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 1) OFF_AIM else null },
            demo = { val p = plan(); arrowIn(); carry(p.r); aim(p.a); wall(1); wall(0); rule(p.r, p.a) }),
        Step("euclid3.fifth", emptySet(), "The last circle",
            "Tap the red dot, drag it a little to open, and pull the arrow out. Put the ring on the middle of the first circle and pull the arrow out to that circle: it settles at the same size. Then carry the ring up to where the new line crosses the circle, and go round.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.through(it.r, it.a, near(it.size)) && o.drawing.has(it.d, it.size) } },
            miss = { o -> o.missedCircle(o.drawing.pairs().firstOrNull()?.r, "The ring goes where the upright line crosses the first circle. Undo that circle and try from there.") },
            demo = { val p = plan(); compass(90f); carry(p.a); opening(p.size + 3f); carry(p.d); circle() }),
        Step("euclid3.top", emptySet(), "The top",
            "The ring is on the third corner. Push the arrow in. The fourth corner is up on the right, where the last circle crosses the second. Pull a leg out past it and turn the arrow until the thin line settles there. Pull both legs to the edges and rule across.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.has(it.d, it.size) && o.drawing.through(it.d, it.e, near(it.size)) } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 2) "That line isn't the top. Undo it, and line up the two top corners." else null },
            demo = { val p = plan(); arrowIn(); carry(p.d); aim(p.e); wall(1); wall(0); rule(p.d, p.e) }),
        Step("euclid3.side", emptySet(), "The last side",
            "Tap the red dot, then drag it a little to open. Carry it to the fourth corner, line up with the middle of the second circle, straight below, and rule that side.",
            pen = true,
            goal = { o, _ -> o.drawing.plans().any { o.drawing.through(it.r, it.a, near(it.size)) && o.drawing.through(it.d, it.e, near(it.size)) && o.drawing.through(it.e, it.b, near(it.size)) } },
            miss = { o -> o.arrowOut() ?: if (o.drawing.lines.size > 3) OFF_AIM else null },
            demo = { val p = plan(); reopen(); carry(p.e); aim(p.b); wall(1); wall(0); rule(p.e, p.b) }),
    ), inOrder = true, finish = "Four equal sides and four square corners, from one opening of the compass.",
        sketch = Vec2(0f, 0f).let { a -> val pl = Plan(a, Vec2(1f, 0f), 1f, Vec2(0.5f, -S3))
            Sketch(listOf(
                Mark.Line(0, Vec2(-1.4f, 0f), Vec2(2.2f, 0f)), Mark.Dot(2, a), Mark.Circle(2, a, 1f), Mark.Dot(3, pl.b), Mark.Circle(3, pl.b, 1f),
                Mark.Dot(4, pl.p), Mark.Circle(4, pl.p, 1f), Mark.Dot(5, pl.q), Mark.Circle(5, pl.q, 1f),
                Mark.Dot(6, pl.r), Mark.Line(6, pl.r, a), Mark.Dot(7, pl.d), Mark.Circle(7, pl.d, 1f),
                Mark.Dot(8, pl.d), Mark.Line(8, pl.d, pl.e), Mark.Dot(9, pl.e), Mark.Line(9, pl.e, pl.b)), listOf(a, pl.b, pl.e, pl.d)) })

    val all = listOf(triangle, half, square)

    // ---------- the demos' hand: the same moves the instructions ask for, on the rig ----------

    private fun Rig.lines() = drawing()
    private val Rig.opening get() = engine.kin.tipDistance(engine.targetPose())

    private fun Rig.pair(): DemoPair {
        val p = lines().pairs().first()
        val (a, b) = listOf(p.a, p.b).sortedBy { it.x }
        return DemoPair(a, b, p.tops.sortedBy { it.y })
    }

    private class DemoPair(val a: Vec2, val b: Vec2, val tops: List<Vec2>)

    private fun Rig.plan(): Plan = pair().let { Plan(it.a, it.b, it.a.distanceTo(it.b), it.tops[0]) }

    private fun Rig.halving(): Pair<Vec2, Vec2> {
        val l = lines().lines.first()
        val h = Halving(l.a, l.b, lines().circles.first().r)
        return h.tops.sortedBy { it.y }.let { it[0] to it[1] }
    }

    /** Pulls leg [i] out to the page's edge. */
    private fun Rig.wall(i: Int) { val g = legGrab(i); drag(g, g + legOut(i) * 3000f) }

    /** Slides the dot to [from] with a finger, then draws to [to] with the pen on it. */
    private fun Rig.rule(from: Vec2, to: Vec2) {
        if (pivot.distanceTo(from) > ApparatusConfig.TOUCH_TAP_SLOP) drag(pivot, from)
        drag(pivot, to, InputDevice.STYLUS)
    }

    /** Away with a tap if anything is out, open again with a small drag, and the arrow out until its tip is [reach] from the dot. */
    private fun Rig.compass(reach: Float) {
        reopen()
        opening(reach)
    }

    /** Everything in with a tap, open again with a small drag. */
    private fun Rig.reopen() {
        if (engine.deployed) tap(pivot)
        if (engine.mode == Mode.A) drag(pivot, pivot + Vec2(0f, 30f))
    }

    private fun Rig.arrowIn() { val t = tip(); drag(t, t - (t - pivot).normalized() * (opening + 200f)) }

    private fun Rig.opening(reach: Float) { val t = tip(); drag(t, t + (t - pivot).normalized() * (reach - opening)) }

    /** Carries the ring to [to] with a finger, landing a few dp off as a finger does: it has to settle. */
    private fun Rig.carry(to: Vec2) { if (pivot.distanceTo(to) > ApparatusConfig.TOUCH_TAP_SLOP) drag(pivot, to + Vec2(4f, -3f)) }

    /** Pen on the arrow, once round. */
    private fun Rig.circle() {
        val c = pivot; val t = tip(); val r = t.distanceTo(c); val a0 = (t - c).angle()
        dragPath(t, (1..122).map { k -> c + Vec2.fromAngle(a0 + (2 * PI * k / 118).toFloat()) * r }, InputDevice.STYLUS)
    }

    /** A leg out, then the arrow turned with a finger until the thin line runs through [at], give or take [Rig.aimError]. */
    private fun Rig.aim(at: Vec2) {
        pullLeg(1, 60f)
        val want = (at - pivot).let { it + it.normalized().perpendicular() * aimError }.angle()
        // either leg will do: the shorter way round
        val now = engine.targetPose().angle
        var d = want - now
        while (d > PI / 2) d -= PI.toFloat()
        while (d < -PI / 2) d += PI.toFloat()
        val t = tip() - pivot
        dragPath(pivot + t, (1..60).map { k -> pivot + t.rotate(d * k / 60f) })
    }
}

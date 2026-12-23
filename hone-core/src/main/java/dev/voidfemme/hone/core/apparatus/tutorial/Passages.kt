package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.WorkspaceBounds
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.halvings
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.has
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.near
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.onLine
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.pairs
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.plans
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.short
import dev.voidfemme.hone.core.apparatus.tutorial.Chapters.through

/** What a passage is about: a part of the drawn figure, where it is now, in the [Drawing]'s own coordinates. */
sealed class About {
    /** A point; the passage's text is its letter. */
    class Point(val at: Vec2) : About()
    /** A circle: its middle and how far its edge is from it. */
    class Circle(val c: Vec2, val r: Float) : About()
    /** A straight line. */
    class Line(val a: Vec2, val b: Vec2) : About()
    /** The figure so far: its points by their letters, which the text uses. */
    class Figure(val points: Map<String, Vec2>) : About()
}

/**
 * One piece of text, tied to the figure. [after]: the step whose drawing brings it in. [id] stays
 * the same while the figure is the same, so whoever shows it knows what is new and what has gone.
 */
class Passage(val id: String, val after: String, val text: String, val about: About)

/**
 * What Euclid says about the figure, tied to the figure as the person draws it: a historical
 * lesson they illustrate by accident.
 *
 * The words are our own paraphrase, after Books One, Three and Four of the Elements, with
 * Euclid's letters where the construction has his points. Everything is worked out from the
 * [Drawing] alone: a circle that is undone takes its words with it, and a page opened again has
 * them all. [Passage.text] names points by the letters of the [About.Point] passages, as single
 * capitals or runs of them (AB); [names] finds them, for showing them like the letters.
 */
object Passages {
    /** The passages that [chapter]'s drawing calls for now, in reading order. [page]: the page it is on, in the drawing's coordinates. */
    fun on(chapter: String, drawing: Drawing, page: WorkspaceBounds): List<Passage> = when (chapter) {
        "euclid1" -> triangle(drawing, page)
        "euclid2" -> half(drawing, page)
        "euclid3" -> square(drawing, page)
        else -> emptyList()
    }

    private val NAME = Regex("\\b[A-E]{1,2}\\b")

    /** Whether [word] (punctuation and all) is the name of a point or a line. "A" is only one where it can't be the article. */
    fun names(word: String, next: String?): Boolean {
        if (NAME.find(word) == null) return false
        // "A line is...": the article is followed by an ordinary word and is never followed by a mark or an end
        return word != "A" || next == null || next in AFTER_POINT
    }

    private val AFTER_POINT = setOf("to", "and", "as", "is", "passes", "at")

    // ---------- shared ----------

    /** Across the line from a to b, on the side that is up the page. */
    private fun up(a: Vec2, b: Vec2): Vec2 = (b - a).normalized().perpendicular().let { if (it.y > 0f) it * -1f else it }

    private fun along(id: String, after: String, l: Drawing.Line, text: String) =
        Passage(id, after, text, if (l.a.x <= l.b.x) About.Line(l.a, l.b) else About.Line(l.b, l.a))

    private fun letter(chapter: String, name: String, after: String, at: Vec2) =
        Passage("$chapter.$name", after, name, About.Point(at))

    /** The first line the drawing needs: long enough across the page. */
    private fun Drawing.long(page: WorkspaceBounds) = lines.firstOrNull { it.length >= 0.55f * page.width }

    /** The story so far: every paragraph whose step is drawn, up to the first that isn't. */
    private fun story(chapter: String, letters: List<Passage>, told: List<Triple<String, String, Boolean>>): List<Passage> {
        val points = letters.mapNotNull { l -> (l.about as? About.Point)?.let { l.text to it.at } }.toMap()
        return told.takeWhile { it.third }.mapIndexed { i, (after, text, _) -> Passage("$chapter.story${i + 1}", after, text, About.Figure(points)) }
    }

    // ---------- 1. Three equal sides: Book One, 1 ----------

    private fun triangle(d: Drawing, page: WorkspaceBounds): List<Passage> {
        val id = "euclid1"
        val first = d.circles.firstOrNull { it.whole && d.onLine(it) }
            ?: return listOfNotNull(d.long(page)?.let { along("$id.along", "$id.line", it,
                "A line is length without width. A straight one lies evenly from end to end.") })
        // the circle drawn first is round A, and the next round B, whichever way the second went
        val pair = d.pairs().firstOrNull { it.a == first.c } ?: d.pairs().firstOrNull()
        val a = pair?.a ?: first.c
        val r = pair?.r ?: first.r
        val l = d.lines.first { d.onLine(Drawing.Circle(a, r, 1f)) && it.off(a) <= near(r) && it.length >= 2.5f * r }
        val b = pair?.b ?: (a + (l.b - l.a).normalized().let { if (it.x < 0f) it * -1f else it } * r)
        val v = up(a, b)
        val out = ArrayList<Passage>()
        out += letter(id, "A", "$id.first", a)
        out += Passage("$id.roundA", "$id.first", "Grant this much: with any middle and any reach, a circle can be drawn.",
            About.Circle(a, r))
        if (pair == null) return out
        // C is the crossing the sides are drawn from; until there is one, the upper
        fun side(c: Vec2, end: Vec2) = d.through(c, end, near(r))
        val tops = pair.tops.sortedByDescending { (it - a).dot(v) }
        val c = tops.maxBy { t -> listOf(a, b).count { side(t, it) } }
        out += letter(id, "B", "$id.second", b)
        out += Passage("$id.roundB", "$id.second", "From the middle of a circle, it is equally far to every part of the edge.",
            About.Circle(b, r))
        out += letter(id, "C", "$id.second", c)
        val drawn = listOf("A" to a, "B" to b).filter { side(c, it.second) }.map { it.first }
        // whichever side comes first in the drawing is the one told first
        val one = if (drawn.size == 2) listOf("A" to a, "B" to b).minBy { (_, end) -> d.lines.indexOfFirst { it.off(c) <= near(r) && it.off(end) <= near(r) } }.first
            else drawn.firstOrNull() ?: "A"
        val two = if (one == "A") "B" else "A"
        out += story(id, out, listOf(
            Triple("$id.second", "This is how Euclid's Elements begins, some 2,300 years ago. He is given the line AB and nothing else. A circle round A, a circle round B, and they cross at C.", true),
            Triple("$id.side", "C$one is as long as AB, he says, for both run from $one to the edge of the same circle.", drawn.isNotEmpty()),
            Triple("$id.last", "C$two is as long as AB for the same reason. And things equal to the same thing are equal to each other. So all three sides are equal, which is what he set out to make.", drawn.size == 2)))
        return out
    }

    // ---------- 2. A line cut in half: Book One, 10 and 11 ----------

    private fun half(d: Drawing, page: WorkspaceBounds): List<Passage> {
        val id = "euclid2"
        val h = d.halvings(page).firstOrNull()
        val l = (if (h != null) d.short(page).firstOrNull { it.a == h.a && it.b == h.b } else null) ?: d.short(page).firstOrNull() ?: return emptyList()
        // A is the left end from the start: nothing drawn later changes that
        val (a, b) = listOf(l.a, l.b).sortedBy { it.x }
        val v = up(a, b)
        val out = ArrayList<Passage>()
        out += letter(id, "A", "$id.line", a)
        out += letter(id, "B", "$id.line", b)
        fun at(p: Vec2) = d.circles.firstOrNull { it.whole && it.r > 0.52f * l.length && it.c.distanceTo(p) <= near(it.r) }
        val ca = at(a); val cb = at(b)
        if (ca == null && cb == null) {
            out += along("$id.along", "$id.line", l, "The ends of a line are points. Here is AB, to be cut in two.")
            return out
        }
        // the circle drawn first says the one thing, the other the next
        val order = listOfNotNull(ca?.let { "A" to it }, cb?.let { "B" to it }).sortedBy { d.circles.indexOf(it.second) }
        order.forEachIndexed { i, (n, c) ->
            out += Passage("$id.round$n", if (i == 0) "$id.first" else "$id.second",
                if (i == 0) "Every point on this edge is the same distance from $n." else "The same reach again, now measured from $n.",
                About.Circle(c.c, c.r))
        }
        if (h == null) return out
        val (c, e) = h.tops.sortedByDescending { (it - a).dot(v) }
        val cut = d.through(c, e, near(h.r))
        out += letter(id, "C", "$id.second", c)
        out += letter(id, "E", "$id.second", e)
        if (cut) out += letter(id, "D", "$id.cut", h.mid)
        out += story(id, out, listOf(
            Triple("$id.second", "To halve a line, Euclid stands a triangle on it, both its sides the same, and splits that down the middle. Your circles hold his triangle: C is as far from A as it is from B. So is E, underneath.", true),
            Triple("$id.cut", "So the line CE keeps an equal distance from both ends all the way down. It meets AB at D, and AD is as long as DB.", cut),
            Triple("$id.cut", "And when one line stands on another with the same corner on either side, he says, each corner is a right angle.", cut)))
        return out
    }

    // ---------- 3. A square: Book One, 46 ----------

    private fun square(d: Drawing, page: WorkspaceBounds): List<Passage> {
        val id = "euclid3"
        val first = d.circles.firstOrNull { it.whole && d.onLine(it) }
            ?: return listOfNotNull(d.long(page)?.let { along("$id.along", "$id.line", it,
                "Grant that a straight line can join any two points, and be carried on as far as you like.") })
        // the plan with most of it drawn; before there is a choice, the upper crossing, with A the first circle
        val plan = d.plans().maxByOrNull { p ->
            var n = if (p.a == first.c) 1 else 0
            if (p.p.y < p.a.y) n += 2
            if (d.has(p.p, p.size)) n += 4
            if (d.has(p.p, p.size) && d.has(p.q, p.size)) n += 8
            if (d.through(p.r, p.a, near(p.size))) n += 16
            n
        }
        val a = plan?.a ?: first.c
        val r = plan?.size ?: first.r
        val out = ArrayList<Passage>()
        out += letter(id, "A", "$id.first", a)
        out += Passage("$id.roundA", "$id.first", "The middle of a circle is the one point equally far from all of its edge.",
            About.Circle(a, r))
        if (plan == null) return out
        val by = near(r)
        val third = d.has(plan.p, r)
        val fourth = third && d.has(plan.q, r)
        val upright = fourth && d.through(plan.r, a, by)
        val fifth = upright && d.has(plan.d, r)
        val top = fifth && d.through(plan.d, plan.e, by)
        val side = top && d.through(plan.e, plan.b, by)
        out += letter(id, "B", "$id.second", plan.b)
        out += Passage("$id.roundB", "$id.second", "This circle measures from B to A, just as the first measures from A to B.",
            About.Circle(plan.b, r))
        if (third) out += Passage("$id.round3", "$id.third", "Circles are equal when it is equally far from middle to edge.",
            About.Circle(plan.p, r))
        if (fourth) out += Passage("$id.round4", "$id.fourth", "Go on like this, and six circles fit exactly round the first.",
            About.Circle(plan.q, r))
        if (upright) out += letter(id, "C", "$id.up", plan.r)
        if (fifth) out += letter(id, "D", "$id.fifth", plan.d)
        if (top) out += letter(id, "E", "$id.top", plan.e)
        out += story(id, out, listOf(
            Triple("$id.second", "Near the end of his first book, Euclid asks for a square on a given line. Here the line is AB.", true),
            Triple("$id.up", "First he stands a line on one end of it. AC makes a right angle with AB.", upright),
            Triple("$id.fifth", "Along it he marks off AD, as long as AB.", fifth),
            Triple("$id.top", "From D he draws DE beside AB. However far you carry those two on, they never meet.", top),
            Triple("$id.side", "BE closes it. Four equal sides and four right angles: that, he says, is what we shall call a square.", side)))
        return out
    }
}

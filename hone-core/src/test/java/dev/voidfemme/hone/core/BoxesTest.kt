package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Boxes that are partly done or dropped, and how the ones above and under them follow, as in vimwiki. */
class BoxesTest {
    private var at = 0
    private fun word(t: String): DocWord {
        val n = at++
        val st = Fake.word(listOf("help", "nail", "hug", "mile")[n % 4], Fake.Style(originX = 100.0 + 260.0 * n, baseY = 300.0, xh = 40.0, seed = n + 1)).strokes
        return (Doc.capture(st).single() as DocWord).copy(text = WordText(t, "en-US", 0.0))
    }
    /** A line for each of [s], set in by the tabs it starts with. */
    private fun page(vararg s: String) = Doc.empty("d").copy(paragraphs = s.map { l ->
        val t = l.trimStart('\t'); Paragraph(Regex("^-? ?\\[.]").find(t)?.let { m -> listOf(word(m.value)) + t.drop(m.value.length).trim().split(' ').map { word(it) } } ?: t.split(' ').map { word(it) }, indent = l.length - t.length) })
    /** The boxes' signs, in order. */
    private fun Doc.signs() = todos().joinToString("") { it.state.sign.toString() }
    private fun Doc.set(n: Int, s: BoxState) = withBox(todos()[n].box.id, s)

    @Test fun eachSignIsReadAsItsState() {
        assertEquals(" .oOX-", page("[ ] a", "[.] b", "[o] c", "[O] d", "[x] e", "[-] f").signs())
        assertEquals(" .oOX-", page("- [ ] a", "- [.] b", "- [o] c", "- [O] d", "- [X] e", "- [-] f").signs())
        assertTrue("round brackets say something else", page("(o) a").let { it.copy(paragraphs = listOf(Paragraph(listOf(word("(o)"), word("a"))))) }.todos().isEmpty())
    }

    @Test fun theOneAboveFollows() {
        var d = page("[ ] all", "\t[ ] a", "\t[ ] b", "\t[ ] c", "\t[ ] d", "[ ] apart")
        val seen = ArrayList<String>()
        for (n in 1..4) { d = d.set(n, BoxState.DONE); seen.add(d.signs()) }
        assertEquals(listOf(".X    ", "oXX   ", "OXXX  ", "XXXXX "), seen)
        assertEquals("OXXX  ", d.set(4, BoxState.OPEN).signs())
    }

    @Test fun whatIsUnderOneGoesWithIt() {
        val d = page("[ ] all", "\t[ ] a", "\t\t[ ] deep", "\t[-] b", "[ ] apart")
        val done = d.set(0, BoxState.DONE)
        assertEquals("one that was dropped stays so", "XXX- ", done.signs())
        assertEquals("     ", done.set(0, BoxState.OPEN).signs())
        assertEquals("---- ", d.set(0, BoxState.DROPPED).signs())
        // two levels up
        assertEquals("XXX- ", d.set(2, BoxState.DONE).signs())
    }

    @Test fun droppedCountsAsDoneForTheOneAbove() {
        val d = page("[ ] all", "\t[ ] a", "\t[ ] b")
        assertEquals("o- ", d.set(1, BoxState.DROPPED).signs())
        assertEquals("X-X", d.set(1, BoxState.DROPPED).set(2, BoxState.DONE).signs())
        assertEquals("---", d.set(1, BoxState.DROPPED).set(2, BoxState.DROPPED).signs())
    }

    @Test fun aLineSetInLessEndsWhatIsUnderIt() {
        val d = page("[ ] one", "words", "\t[ ] under the words", "[ ] two", "\tplain", "\t[ ] under two")
        assertEquals(" X  ", d.set(1, BoxState.DONE).signs())
        assertEquals("  XX", d.set(3, BoxState.DONE).signs())
    }

    @Test fun allThatChangedCanBePutBack() {
        val d = page("[ ] all", "\t[X] a", "\t[ ] b")
        val t = d.set(0, BoxState.DONE)
        assertEquals("XXX", t.signs())
        assertEquals(" X ", t.withBoxes(t.boxesChanged(d)).signs())
        assertEquals(2, t.boxesChanged(d).size)
    }

    @Test fun listsKnowThem() {
        assertEquals(listOf(true, true, false, false), page("[ ] a", "[o] b", "[X] c", "[-] d").todos().map { it.open })
        val open = GatherSpec(); val all = GatherSpec(GatherSpec.What.ALL); val ticked = GatherSpec(GatherSpec.What.TICKED)
        assertTrue(open.wants(BoxState.HALF)); assertFalse(open.wants(BoxState.DROPPED)); assertTrue(all.wants(BoxState.DROPPED))
        assertFalse(ticked.wants(BoxState.HALF)); assertFalse(ticked.wants(BoxState.DROPPED)); assertTrue(ticked.wants(BoxState.DONE))
    }

    @Test fun theBoxShowsHowFar() {
        fun parts(s: BoxState): Int {
            val d = page("[ ] a").set(0, s)
            val f = Flow.place(d.toFlow(), d.words.flatMap { w -> w.group.strokes }.associateBy { it.id }, d.rawFrames(), FlowSettings(width = 2000.0, xHeight = 40.0), 40.0, 1.2)
            return f.strokes.count { it.tags[Tags.DECO] == Deco.PART }
        }
        assertEquals(listOf(0, 1, 2, 3, 0, 1), BoxState.entries.map { parts(it) })
        val dropped = page("[ ] a").set(0, BoxState.DROPPED).toFlow()
        assertTrue("its words are faint", (dropped.single() as FlowBlock.Paragraph).items.all { (it as FlowItem.Word).look.muted })
    }

    @Test fun aLevelLineThroughABoxDropsIt() {
        fun ink(vararg p: Pair<Double, Double>) = Fake.word("hug", Fake.Style(originX = 0.0, baseY = 0.0, xh = 40.0, seed = 5)).strokes.first().let { s ->
            s.withPoints(p.toList().zipWithNext().flatMap { (a, b) -> (0..8).map { a.first + (b.first - a.first) * it / 8 to a.second + (b.second - a.second) * it / 8 } }.mapIndexed { i, (x, y) -> dev.voidfemme.ink.InkPoint(x.toFloat(), y.toFloat(), 0.5f, 0f, 0f, i * 8L) }) }
        val box = Box(0.0, 0.0, 50.0, 60.0)
        val line = ink(-5.0 to 32.0, 55.0 to 29.0)
        assertTrue(MarginMarks.drops(listOf(line), box)); assertTrue("it is over the box", MarginMarks.ticks(line, box))
        assertFalse("a tick", MarginMarks.drops(listOf(ink(8.0 to 28.0, 20.0 to 52.0, 60.0 to 0.0)), box))
        assertFalse("a cross", MarginMarks.drops(listOf(ink(5.0 to 5.0, 45.0 to 55.0), ink(45.0 to 5.0, 5.0 to 55.0)), box))
        assertFalse("a scribble", MarginMarks.drops(listOf(ink(5.0 to 30.0, 45.0 to 32.0, 5.0 to 34.0, 45.0 to 36.0)), box))
    }
}

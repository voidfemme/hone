package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Taking an item out of a numbered list, putting one in, or moving one: the numbers you
 * wrote stay in their places down the list and the items move past them. A number is only
 * written for you where none of yours fits (the end of a list that grew).
 */
class ListShiftTest {

    private val FAKES = listOf("help", "gully", "phylum", "glyph", "hymn", "yelp", "hill", "gap", "lully", "mule")

    /** Each inner list a paragraph; words labelled with what the test wrote. */
    private fun doc(paragraphs: List<List<String>>): Doc {
        val out = ArrayList<InkStroke>()
        var k = 0
        paragraphs.forEachIndexed { li, ws ->
            var x = 100.0
            ws.forEachIndexed { wi, _ ->
                val ink = FAKES[k++ % FAKES.size]
                out.addAll(Fake.word(ink, Fake.Style(originX = x, baseY = 300.0 + li * 120.0, xh = 40.0, seed = li * 10 + wi)).strokes)
                x += Fake.normalized(ink).first.maxOf { it.x } * 40.0 + 50.0
            }
        }
        val labels = paragraphs.flatten().iterator()
        val items = Doc.capture(out).map { if (it is DocWord) it.copy(text = WordText(labels.next(), "en-US", 0.0, confirmed = true)) else it }
        var d = Doc.empty("d").insert(Where.End, items)
        var n = 0
        for (ws in paragraphs.dropLast(1)) { n += ws.size; d = d.breakBefore(d.words[n].id) }
        return d
    }

    private fun texts(d: Doc) = d.paragraphs.map { p -> p.items.filterIsInstance<DocWord>().map { it.text?.text } }

    /** The ink a word shows, as points (stroke ids differ on a moved number). */
    private fun ink(w: DocWord) = w.main.map { s -> s.points.map { it.x to it.y } }

    private fun marker(d: Doc, p: Int) = d.paragraphs[p].items[0] as DocWord

    private fun list(n: Int) = doc((1..n).map { listOf("$it.", "item$it") })

    /** A word the app wrote for you (as ↵ at a list item's end does). */
    private fun typedByApp(w: DocWord) = w.copy(main = w.main.map { s -> s.withPoints(s.points, s.tags + (Tags.AUTO_MARKER to "1")) })

    @Test fun takingAnItemOutMovesTheNumbersUp() {
        val d = list(4)
        val two = marker(d, 1)
        val three = marker(d, 2)
        val gone = d.remove(d.paragraphs[1].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertEquals(listOf(listOf("1.", "item1"), listOf("2.", "item3"), listOf("3.", "item4")), texts(s.doc))
        // your own "2." (from the item taken out) and "3." moved down to the items now there
        assertEquals(ink(two), ink(marker(s.doc, 1)))
        assertEquals(ink(three), ink(marker(s.doc, 2)))
        // nothing to write in: every number is yours
        assertTrue(s.toWrite.isEmpty())
        // the "4." is left over and goes
        assertEquals(3, s.doc.paragraphs.size)
    }

    @Test fun takingTheFirstItemOutStillStartsAtOne() {
        val d = list(3)
        val one = marker(d, 0)
        val gone = d.remove(d.paragraphs[0].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertEquals(listOf(listOf("1.", "item2"), listOf("2.", "item3")), texts(s.doc))
        assertEquals(ink(one), ink(marker(s.doc, 0)))
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun takingTheLastItemOutChangesNothing() {
        val d = list(3)
        val gone = d.remove(d.paragraphs[2].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertSame(gone, s.doc)
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun puttingAnItemInMovesTheNumbersDownAndOnlyTheLastIsWritten() {
        val d = list(4)
        val three = marker(d, 2)
        val four = marker(d, 3)
        // ↵ after item 2: a new item with the "3." the app wrote for you
        val nw = typedByApp(doc(listOf(listOf("3."))).words[0])
        val added = d.insert(Where.After(d.paragraphs[1].items.last().id), listOf(nw)).breakBefore(nw.id)
        val s = added.shiftListNumbers(d)
        // the new item gets your "3.", item3 your "4."; item4 needs a "5.", which you never wrote
        assertEquals(ink(three), ink(marker(s.doc, 2)))
        assertEquals(ink(four), ink(marker(s.doc, 3)))
        assertEquals(listOf("3.", "4.", "4."), (2..4).map { marker(s.doc, it).text?.text })
        assertEquals(listOf(marker(s.doc, 4).id to "5."), s.toWrite)
        // the moved numbers are marked as placed by the app, so writing your own after one drops it
        assertTrue(Lists.placedByApp(marker(s.doc, 2)))
        assertTrue(!Lists.typedByApp(marker(s.doc, 2)))
    }

    @Test fun aNumberYouWroteInTheMiddlePushesTheRestDown() {
        val d = list(3)
        val three = marker(d, 2)
        // you wrote a new "2." item between 1 and 2 yourself
        val mine = doc(listOf(listOf("2.", "new"))).paragraphs[0].items
        val added = d.insert(Where.After(d.paragraphs[0].items.last().id), mine).breakBefore(mine[0].id)
        val s = added.shiftListNumbers(d)
        // yours stays; the old 2 takes the "3." ink, the old 3 needs a "4."
        assertEquals(mine[0].id, marker(s.doc, 1).id)
        assertEquals(ink(three), ink(marker(s.doc, 2)))
        assertEquals("item2", s.doc.paragraphs[2].items.filterIsInstance<DocWord>()[1].text?.text)
        assertEquals(listOf(marker(s.doc, 3).id to "4."), s.toWrite)
    }

    @Test fun itemsAddedAtTheEndKeepTheNumbersYouWrote() {
        val d = list(3)
        val mine = doc(listOf(listOf("7.", "seven"))).paragraphs[0].items
        val added = d.insert(Where.End, mine).breakBefore(mine[0].id)
        val s = added.shiftListNumbers(d)
        assertSame(added, s.doc)
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun aListTheEditDidntTouchIsLeftAsYouWroteIt() {
        val d = doc(listOf(listOf("1.", "a"), listOf("2.", "b"), listOf("5.", "c"), listOf("text", "here")))
        val edited = d.remove(setOf(d.paragraphs[3].items[1].id))
        val s = edited.shiftListNumbers(d)
        assertSame(edited, s.doc)
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun movingAnItemKeepsTheNumbersInTheirPlaces() {
        val d = list(3)
        val inks = (0..2).map { ink(marker(d, it)) }
        // item3 dragged to the top
        val moved = d.copy(paragraphs = listOf(d.paragraphs[2]) + d.paragraphs.take(2))
        val s = moved.shiftListNumbers(d)
        assertEquals(listOf("item3", "item1", "item2"), s.doc.paragraphs.map { (it.items[1] as DocWord).text?.text })
        assertEquals(inks, (0..2).map { ink(marker(s.doc, it)) })
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun aListSplitOffAnotherKeepsItsNumbers() {
        val d = list(4)
        // item 2 no longer a list item (its number rubbed out)
        val split = d.remove(setOf(marker(d, 1).id))
        val s = split.shiftListNumbers(d)
        assertEquals(listOf("3.", "4."), (2..3).map { marker(s.doc, it).text?.text })
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun aSubListCountsOnItsOwn() {
        // 1. a / (in) 1. x, 2. y, 3. z / 2. b
        val d = doc(listOf(listOf("1.", "a"), listOf("1.", "x"), listOf("2.", "y"), listOf("3.", "z"), listOf("2.", "b")))
            .withIndent(1, 1).withIndent(2, 1).withIndent(3, 1)
        val gone = d.remove(d.paragraphs[1].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertEquals(listOf("1.", "1.", "2.", "2."), (0..3).map { marker(s.doc, it).text?.text })
        assertEquals(listOf(0, 1, 1, 0), s.doc.paragraphs.map { it.indent })
    }

    @Test fun letteredListsShiftToo() {
        val d = doc(listOf(listOf("a)", "one"), listOf("b)", "two"), listOf("c)", "three")))
        val gone = d.remove(d.paragraphs[0].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertEquals(listOf("a)", "b)"), (0..1).map { marker(s.doc, it).text?.text })
    }

    @Test fun yourNumbersAreUsedBeforeOnesTheAppWrote() {
        // the "3." on item3 was written by the app; every other number is yours
        val d0 = list(4)
        val app3 = typedByApp(marker(d0, 2))
        val d = d0.update(app3.id) { app3 }
        // item 1 taken out: the numbers that fit are all yours, so nothing is written
        val gone = d.remove(d.paragraphs[0].items.map { it.id }.toSet())
        val s = gone.shiftListNumbers(d)
        assertEquals(listOf("1.", "2.", "3."), (0..2).map { marker(s.doc, it).text?.text })
        assertTrue(s.toWrite.isEmpty())
    }

    @Test fun movedNumbersHaveStrokeIdsOfTheirOwn() {
        val d = list(4)
        val nw = typedByApp(doc(listOf(listOf("2."))).words[0])
        val added = d.insert(Where.After(d.paragraphs[0].items.last().id), listOf(nw)).breakBefore(nw.id)
        val s = added.shiftListNumbers(d)
        val ids = s.doc.words.flatMap { it.main + it.minor }.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val wordIds = s.doc.words.map { it.id }
        assertEquals(wordIds.size, wordIds.toSet().size)
    }

    @Test fun writingYourOwnNumberAfterAMovedOneDropsTheMovedOne() {
        val d = list(3)
        val nw = typedByApp(doc(listOf(listOf("2."))).words[0])
        val added = d.insert(Where.After(d.paragraphs[0].items.last().id), listOf(nw)).breakBefore(nw.id)
        val s = added.shiftListNumbers(d).doc
        // the new item shows your "2." moved there; you write "2." after it anyway
        val yours = doc(listOf(listOf("2."))).words[0]
        val written = s.insert(Where.After(marker(s, 1).id), listOf(yours))
        val clean = written.dropDoubledMarkers()
        assertEquals(yours.id, marker(clean, 1).id)
    }

    @Test fun anEditOutsideAnyListChangesNothing() {
        val d = doc(listOf(listOf("just", "words"), listOf("more")))
        val e = d.remove(setOf(d.words[0].id))
        assertSame(e, e.shiftListNumbers(d).doc)
    }
}

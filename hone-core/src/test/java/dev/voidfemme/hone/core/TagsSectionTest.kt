package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tags section: typed and written tags together, in export and search. */
class TagsSectionTest {
    private fun written(text: String?): DocWord {
        val w = Doc.capture(Fake.word("help", Fake.Style(originX = 100.0, baseY = 300.0, xh = 40.0)).strokes).filterIsInstance<DocWord>().first()
        return if (text == null) w else w.copy(text = WordText(text, "en-US", 0.0, confirmed = true))
    }

    private fun doc(typed: List<String>, head: List<DocWord>, body: String = "hello"): Doc {
        val items = Doc.capture(Fake.word("help", Fake.Style(originX = 100.0, baseY = 300.0, xh = 40.0)).strokes)
            .map { if (it is DocWord) it.copy(text = WordText(body, "en-US", 0.0, confirmed = true)) else it }
        return Doc.empty("d").insert(Where.End, items).copy(meta = DocMeta("Plan", typed, "", head))
    }

    @Test fun typedAndWrittenTagsJoinOnce() {
        val d = doc(listOf("work", "#Ideas"), listOf(written("ideas,"), written("#Later"), written(null), written("work")))
        assertEquals(listOf("work", "Ideas", "Later"), d.allTags())
    }

    @Test fun splitsTypedLines() {
        assertEquals(listOf("a", "b c", "d"), DocTags.split("a, b c #d"))
    }

    @Test fun tagsLeadMarkdownAsFrontMatter() {
        val d = doc(listOf("work"), listOf(written("later")))
        val md = d.toMarkdown(html = false, frontMatter = true)
        assertTrue(md, md.startsWith("---\ntitle: Plan\ntags: [work, later]\n---\n\nhello"))
        assertFalse(d.toMarkdown(html = false).contains("---"))
    }

    @Test fun noTagsNoFrontMatterWithoutATitle() {
        val d = doc(emptyList(), emptyList()).copy(meta = DocMeta())
        assertEquals("hello\n", d.toMarkdown(html = false, frontMatter = true))
    }

    @Test fun plainTextGetsATagsLine() {
        assertEquals("Tags: work, later\n\nhello", doc(listOf("work"), listOf(written("later"))).toPlainTextWithTags())
        assertEquals("hello", doc(emptyList(), emptyList()).toPlainTextWithTags())
    }

    @Test fun tagsDontJoinTheBody() {
        assertEquals("hello", doc(listOf("work"), listOf(written("later"))).toPlainText())
    }

    @Test fun webPageCarriesTags() {
        val html = Site.page("T", "<svg/>", "x", emptyList(), "Book", Site.Colours("#fff", "#000", "#00f"), listOf("a", "b"))
        assertTrue(html.contains("<meta name=\"keywords\" content=\"a, b\">"))
        assertTrue(html.contains("<span>#a</span>"))
    }
}

package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Test

class FindTest {
    private val FAKES = listOf("help", "gully", "phylum", "glyph", "hymn", "yelp", "hill", "gap", "lully", "mule")

    private fun doc(vararg texts: String): Doc {
        val out = ArrayList<InkStroke>()
        var x = 100.0
        texts.forEachIndexed { i, _ ->
            val ink = FAKES[i % FAKES.size]
            out.addAll(Fake.word(ink, Fake.Style(originX = x, baseY = 300.0, xh = 40.0, seed = i)).strokes)
            x += Fake.normalized(ink).first.maxOf { it.x } * 40.0 + 50.0
        }
        val labels = texts.iterator()
        val items = Doc.capture(out).map { if (it is DocWord) it.copy(text = WordText(labels.next(), "en-US", 0.0)) else it }
        return Doc.empty("d").insert(Where.End, items)
    }

    @Test fun wholeWordsIgnoringPunctuationAndCase() {
        val d = doc("An", "item,", "another", "Item.", "items", "(item)")
        val ms = Find.all(d, "item")
        assertEquals(listOf(1, 3, 5), ms.map { m -> d.words.indexOfFirst { it.id == m.ids[0] } })
        assertEquals(listOf("thing,", "thing.", "(thing)"), ms.map { Find.replaced(it, "thing") })
        assertEquals(1, Find.all(d, "Item", matchCase = true).size)
    }

    @Test fun phrasesAndUnreadWords() {
        var d = doc("make", "Devin", "breakfast.", "make", "breakfast")
        assertEquals(1, Find.all(d, "Devin breakfast").size)
        assertEquals("cook lunch.", Find.replaced(Find.all(d, "devin breakfast")[0], "cook lunch"))
        // a word not read yet can't match
        d = d.update(d.words[1].id) { (it as DocWord).copy(text = null) }
        assertEquals(0, Find.all(d, "Devin").size)
        assertEquals(2, Find.all(d, "make").size)
        // punctuation inside a phrase doesn't match across it
        assertEquals(0, Find.all(doc("one,", "two"), "one two").size)
    }
}

class PictureTest {
    @Test fun aPictureLaysOutLikeADrawingAndExportsAsAnImage() {
        val pic = DocFigure.picture("cat.png", 400.0, 300.0)
        assertEquals("cat.png", pic.imageFile)
        val d = Doc.empty("d").insert(Where.EndNewParagraph, listOf(pic))
        val shown = HashMap<Long, dev.voidfemme.ink.InkStroke>()
        pic.strokes.forEach { shown[it.id] = it }
        val r = Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 1000.0, xHeight = 20.0), 20.0, 1.2)
        val frame = r.strokes.single { it.tags[Tags.KIND] == Tags.PICTURE }
        val xs = frame.points.map { it.x }; val ys = frame.points.map { it.y }
        // keeps its shape
        assertEquals(400.0 / 300.0, ((xs.max() - xs.min()) / (ys.max() - ys.min())).toDouble(), 0.01)
        assertEquals("![](images/cat.png)", d.toMarkdown(imageTo = { "images/$it" }).trim())
    }
}

class LinksTest {
    @Test fun kindsOfLink() {
        assertEquals(Links.Kind.DOC, Links.kind(WordStyle.docLink("doc-000002")))
        assertEquals(Links.Kind.PLACE, Links.kind(WordStyle.docLink("doc-000002", 42L)))
        assertEquals("doc-000002", WordStyle.linkedDoc(WordStyle.docLink("doc-000002", 42L)))
        assertEquals(42L, WordStyle.linkedWord(WordStyle.docLink("doc-000002", 42L)))
        assertEquals(Links.Kind.WEB, Links.kind("example.com"))
        assertEquals("https://example.com", Links.address("example.com"))
        assertEquals(Links.Kind.FILE, Links.kind("content://com.android.externalstorage.documents/document/x"))
        assertEquals(Links.Kind.MAIL, Links.kind("mailto:someone@example.org"))
        assertEquals(Links.Kind.MAP, Links.kind("geo:45.52,-122.68"))
        assertEquals(Links.Kind.OTHER, Links.kind("matrix:u/someone:example.org"))
        assertEquals("geo:45.52,-122.68", Links.address("geo:45.52,-122.68"))
        assertEquals("page-two.html", Site.fileName("Page Two!", "doc-1"))
    }
}

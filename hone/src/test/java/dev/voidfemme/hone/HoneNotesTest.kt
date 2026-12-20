package dev.voidfemme.hone

import dev.voidfemme.hone.core.WordStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HoneNotesTest {
    private val dir = File("src/main/assets/notes")

    @Test fun linkWordsCarryTheLink() {
        val w = HoneNotes.words("See [[wiki|The Index]] now.")
        assertEquals(listOf("See", "The", "Index", "now."), w.map { it.first })
        assertNull(w[0].second)
        assertEquals(WordStyle.docLink("hone-notes-wiki"), w[1].second)
        assertEquals(w[1].second, w[2].second)
        assertNull(w[3].second)
    }

    @Test fun headingsListsAndTitle() {
        val (title, lines) = HoneNotes.parse("title: T\n# Big\n\n## Small\n- item\nplain")
        assertEquals("T", title)
        assertEquals(listOf(1, 2, 0, 0), lines.map { it.level })
        assertEquals("-", lines[2].words.first().first)
    }

    @Test fun everyPageExistsAndItsLinksGoSomewhere() {
        for (slug in HoneNotes.slugs) {
            val f = File(dir, "$slug.txt")
            assertTrue("missing $slug", f.isFile)
            val text = f.readText()
            assertTrue("$slug is not plain ASCII", text.all { it.code < 128 })
            val (title, lines) = HoneNotes.parse(text)
            assertTrue("$slug has no title", !title.isNullOrBlank())
            assertTrue("$slug is empty", lines.isNotEmpty())
            for (l in lines) for ((_, link) in l.words) if (link != null) {
                val target = WordStyle.linkedDoc(link)!!.removePrefix("hone-notes-")
                assertTrue("$slug links to missing $target", target in HoneNotes.slugs)
            }
        }
        assertEquals(HoneNotes.slugs.size, dir.listFiles { f -> f.name.endsWith(".txt") }!!.size)
    }

    @Test fun theHubLinksToEveryOtherPage() {
        val linked = HoneNotes.parse(File(dir, "hub.txt").readText()).second
            .flatMap { l -> l.words.mapNotNull { it.second } }.map { WordStyle.linkedDoc(it)!!.removePrefix("hone-notes-") }.toSet()
        assertEquals((HoneNotes.slugs - "hub").toSet(), linked)
    }
}

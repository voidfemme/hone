package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfUpdateTest {

    @Test fun entriesKeepLineNumbersAndFlagNonSettings() {
        val e = Conf.entries("# head\n\nletter-size = 14   # dp\nnonsense\nink = #112233\n")
        assertEquals(listOf(3, 4, 5), e.map { it.line })
        assertEquals("letter-size", e[0].key); assertEquals("14", e[0].value)
        assertEquals("", e[1].key)
        assertEquals("#112233", e[2].value)
    }

    @Test fun updateKeepsCommentsAndOrder() {
        val text = "# my settings\nglide = on    # I like it\n\n# spacing\nmargins=2.5\n"
        val out = Conf.update(text, listOf("margins" to "3", "glide" to "off"))
        assertEquals("# my settings\nglide = off    # I like it\n\n# spacing\nmargins= 3\n", out)
    }

    @Test fun updateAppendsMissingKeysWithComments() {
        val out = Conf.update("glide = on\n", listOf("glide" to "on", "ruled-lines" to "off"), mapOf("ruled-lines" to "notebook lines"), newHeader = "added")
        assertTrue(out, out.endsWith("\n# added\nruled-lines = off   # notebook lines\n"))
        assertEquals("on", Conf.parse(out)["glide"])
        assertEquals("off", Conf.parse(out)["ruled-lines"])
    }

    @Test fun updateIsStableWhenNothingChanges() {
        val text = Conf.update("", listOf("a" to "1", "bb" to "2"))
        assertEquals(text, Conf.update(text, listOf("a" to "1", "bb" to "2")))
    }
}

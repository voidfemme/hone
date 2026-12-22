package dev.voidfemme.hone.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ListNumberTest {
    private fun m(t: String) = Lists.marker(t)

    @Test fun aOneReadAsALetterStartsTheList() {
        assertEquals("1.", Lists.repairNumber("t.", null))
        assertEquals("1)", Lists.repairNumber("l)", null))
        assertEquals("1.", Lists.repairNumber("I.", null))
    }

    @Test fun anItemAfterANumberedOneTakesTheNextNumber() {
        assertEquals("4.", Lists.repairNumber("a.", m("3.")))
        assertEquals("10.", Lists.repairNumber("y.", m("9.")))
    }

    @Test fun otherWordsAreLeftAlone() {
        assertEquals("a.", Lists.repairNumber("a.", null))       // not shaped like a 1, no list going
        assertEquals("2.", Lists.repairNumber("2.", m("1.")))     // already a number
        assertEquals("to", Lists.repairNumber("to", m("1.")))     // no mark after it
        assertEquals("it.", Lists.repairNumber("it.", m("1.")))   // a word
        assertEquals("b)", Lists.repairNumber("b)", m("a)")))     // a lettered list's own marker
    }
}

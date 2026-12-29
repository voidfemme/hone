package dev.voidfemme.hone

import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import kotlin.math.cos
import kotlin.math.sin

/** Words beside a drawing keep to their side of it when the tablet is turned (voidfemme, 12/29). */
class GoRoundPageTest : Drawers() {
    private fun turn(way: String) { RuntimeEnvironment.setQualifiers(way); screen.configurationChange(); idle(800) }
    private fun sides(when_: String) {
        val f = page.shownWords.first { it.drawing }.box; val ws = page.shownWords.filter { !it.drawing }
        assertTrue("$when_: ${ws.map { it.box }} beside $f", ws.isNotEmpty() && ws.all { it.box.right < f.left })
    }

    @Test fun bulletsStayLeftOfAFlower() {
        given("milk eggs"); page.caretAtEnd(); page.paragraphBreak(); given("bread"); page.caretAtEnd(); page.paragraphBreak(); given("salt")
        page.selectAll(); press("text"); idle(300); pressIn("bulleted list"); idle(500); press("text"); idle(300); page.selection = emptySet(); idle(300)
        // a flower beside them: past the middle upright, short of it sideways
        press("draw"); ink(*(0..60).map { val a = 2 * Math.PI * it / 60; val r = 80 + 22 * cos(5 * a); onPage(((420 + r * cos(a)) * d).toFloat(), ((130 + r * sin(a)) * d).toFloat()) }.toTypedArray())
        wait("the flower") { figures.size == 1 && !page.waiting }; penAway(); idle(600)
        sides("upright"); picture("round-upright")
        turn(SIDEWAYS); sides("sideways"); assertTrue(page.shownWords.first { it.drawing }.box.centerX() < page.surface.width / 2f); picture("round-sideways")
        turn(UPRIGHT); sides("upright again")
    }
}

package dev.voidfemme.hone

import android.widget.EditText
import dev.voidfemme.hone.core.Box
import dev.voidfemme.hone.core.FlowResult
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Numbers are learned digit by digit, never as words, and their digits match each other on the page (voidfemme, 1/1). */
class NumbersTest : Drawers() {
    private val files get() = org.robolectric.RuntimeEnvironment.getApplication().filesDir
    private val old = "2024\tdoc-000009\t0.1,0.2;0.3,0.4|0.5,0.6;0.7,0.8"
    override fun before(prefs: Prefs) { File(files, "words.tsv").writeText("# text\nquay\tdoc-000002\t0.1,0.2;0.3,0.4;0.5,0.6;0.7,0.8\n$old\n\u2014\tdoc-000004\t${line(0.0, -0.5, 1.0, -0.5)}\n")
        // put by by the version before, which couldn't yet do more with it
        File(files, "words-aside.tsv").writeText("$comma\n")
        File(files, "library.tsv").writeText("# char\nth\tCURSIVE\t1\tdoc-000003\t${line(0.0, -2.0, 0.1, 0.0)}\t${line(-0.3, -1.3, 0.4, -1.3)}|${line(0.6, -2.0, 0.7, 0.0)}\n") }
    private fun line(x0: Double, y0: Double, x1: Double, y1: Double) = (0..8).joinToString(";") { "${x0 + (x1 - x0) * it / 8},${y0 + (y1 - y0) * it / 8}" }
    private val comma get() = "ill,\tdoc-000004\t${line(0.0, -1.0, 0.1, 0.0)}|${line(0.5, -2.0, 0.6, 0.0)}|${line(1.0, -2.0, 1.1, 0.0)}|${line(1.6, -0.1, 1.5, 0.35)}"

    private fun <T> work(f: () -> T): T { var r: Result<T>? = null; page.library.run(f) { r = it }; wait("the work") { r != null }; return r!!.getOrThrow() }
    private fun wordList() = work { page.library.wordList().map { it.first } }
    private fun setAside() = File(files, "words-aside.tsv").let { if (it.isFile) dev.voidfemme.hone.core.Packed.read(it).lines().filter { l -> l.isNotBlank() } else emptyList() }

    /** Strokes of digits (1, 4 in two, 7, 0), each from its own place and as tall as it is given, in letters. */
    private fun shape(c: Char): List<List<Pair<Float, Float>>> = when (c) {
        '1' -> listOf(listOf(.0f to 1f, .02f to .5f, .04f to 0f))
        '4' -> listOf(listOf(.1f to 1f, 0f to .4f, .25f to .36f, .5f to .38f), listOf(.4f to .8f, .38f to .4f, .4f to 0f))
        '7' -> listOf(listOf(0f to .95f, .25f to 1f, .5f to .97f, .3f to .5f, .2f to 0f))
        else -> listOf(listOf(.25f to 1f, .05f to .8f, 0f to .5f, .08f to .1f, .25f to 0f, .45f to .2f, .5f to .5f, .42f to .85f, .27f to .99f))
    }
    private fun lines(from: Pair<Float, Float>, unit: Float, vararg ds: Triple<Char, Float, Float>): List<List<Pair<Float, Float>>> {
        var x = from.first
        return ds.flatMap { (c, tall, up) -> val h = tall * unit
            shape(c).map { s -> s.zipWithNext().flatMap { (a, b) -> (0..5).map { k -> x + (a.first + (b.first - a.first) * k / 6) * h to from.second - up * unit - (a.second + (b.second - a.second) * k / 6) * h } } + (x + s.last().first * h to from.second - up * unit - s.last().second * h) }
                .also { x += (if (c == '1') .25f else .7f) * h } }
    }

    private fun laid(): Pair<FlowResult, List<InkStroke>> {
        val l = HonePage::class.java.getDeclaredField("laid").apply { isAccessible = true }.get(page)!!
        fun <T> of(n: String) = @Suppress("UNCHECKED_CAST") (l.javaClass.getDeclaredField(n).apply { isAccessible = true }.get(l) as T)
        return of<FlowResult>("flow") to of<List<InkStroke>>("strokes")
    }
    /** Each digit of the page's only word as it shows, the 4's two strokes as one. */
    private fun digits(): List<Box> { val mine = words.single().group.strokes.map { it.id }; val b = mine.map { id -> Box.of(laid().second.single { it.id == id }.points.map { p -> dev.voidfemme.hone.core.Vec(p.x.toDouble(), p.y.toDouble()) })!! }
        return listOf(b[0], b[1].union(b[2]), b[3], b[4]) }

    @Test fun aNumberOnThePageIsMatchedAndLearnedByItsDigits() {
        page.settings.holdWords = 0; val x = page.settings.docXhDp * d
        for (s in lines(onPage(6 * x, 8 * x), x, Triple('1', 1.5f, 0f), Triple('4', 2.3f, .3f), Triple('7', 1.7f, -.2f), Triple('0', 1.9f, 0f))) ink(*s.toTypedArray())
        idle(3000); picture("numbers-as-written"); assertEquals("one number", 1, words.size); penAway()
        page.selectAll(); idle(500); press("word"); idle(300); (reach("what it says") as EditText).let { it.requestFocus(); it.setText("1470"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }
        wait("it learned") { words.single().text?.text == "1470" && work { page.library.libraryStats() }.keys.containsAll(listOf("1", "4", "7", "0")) }; idle(3000)
        assertTrue("nothing under words", wordList().none { it.any { c -> c.isDigit() } })
        val b = digits(); picture("numbers-tidied")
        assertEquals("equally tall ${b.map { it.height }}", b.minOf { it.height }, b.maxOf { it.height }, 0.05 * b[0].height); assertEquals("on one line", b.minOf { it.maxY }, b.maxOf { it.maxY }, 0.05 * b[0].height)

        press("page"); idle(300); press("paper"); idle(300); pressIn("grid"); idle(3000); press("close"); idle(500); picture("numbers-grid")
        val settings = HonePage::class.java.getDeclaredMethod("flowSettings", Double::class.java).apply { isAccessible = true }.invoke(page, page.surface.width.toDouble() / 1) as dev.voidfemme.hone.core.FlowSettings
        val cell = settings.grid!! * settings.xHeight
        val at = digits().map { (it.centerX - settings.start) / cell }; for (a in at) assertEquals("in the middle of its square: $at", 0.5, a - kotlin.math.floor(a), 0.06)
        assertEquals("one after another", listOf(1, 1, 1), at.zipWithNext { p, q -> Math.round(q - p).toInt() })
    }

    @Test fun numbersKeptBeforeLeaveTheListAndTheirInkIsPutBy() {
        assertEquals(setOf("quay", "ill"), wordList().toSet()); assertEquals(listOf(old), setAside())
        val ill = work { page.library.wordSamplesOf("ill") }.single(); assertEquals("its comma is cut off", 3, ill.strokes.size); assertTrue(ill.strokes.flatten().all { it.x < 1.3 })
        assertEquals("and kept by itself", setOf(",", "\u2014", "th"), work { page.library.libraryStats() }.keys)
        press("hand"); idle(300); press("words"); wait("the words") { find("words: quay, 1") != null }; assertNull(find("words: 2024, 1")); picture("numbers-words")
        // a number can't be moved there either
        press("words: quay, 1"); wait("it") { find("sample 1 of quay, form 1") != null }; pressIn("sample 1 of quay, form 1"); pressIn("move what is picked"); (reach("really is") as EditText).let { it.requestFocus(); it.setText("1999"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }; idle(300); assertEquals(setOf("quay", "ill"), wordList().toSet())
        // written there by hand, it leaves its digits
        press("write a new word"); idle(200); (reach("what it says") as EditText).setText("14")
        val pad = reach("write here with the pen") as Pad; val (l, t) = at(pad, 0f, 0f)
        for (s in lines(l + 80 * d to t + pad.base, 48 * d, Triple('1', 1.8f, 0f), Triple('4', 1.8f, 0f))) ink(*s.toTypedArray())
        pressIn("find the letters in it"); wait("the slider") { find("strokes of 14") != null }; idle(3000); picture("numbers-slider")
        pressIn("keep the letters as they are now"); wait("it kept") { find("write here with the pen") != null }
        assertEquals(setOf("1", "4", ",", "\u2014", "th"), work { page.library.libraryStats() }.keys); pressIn("done writing examples"); idle(300)
        wait("the words") { find("words: quay, 1") != null }; assertEquals(setOf("quay", "ill"), wordList().toSet())
        // the words are written out again, and the ink put by is still there, once
        work { page.library.writeOut() }; assertTrue(dev.voidfemme.hone.core.Packed.read(File(files, "words.tsv")).lines().none { it.startsWith("2024") }); assertEquals(listOf(old), setAside())
    }

    @Test fun punctuationIsCutOffAWordAndTwoLettersAreParted() {
        // written by hand with a comma: the word is kept without it, the comma among the letters, where the old one is
        press("hand"); idle(300); press("words"); wait("the words") { find("write a new word") != null }; press("write a new word"); idle(200); (reach("what it says") as EditText).setText("ll,")
        fun pad(): Triple<Float, Float, Float> { val p = reach("write here with the pen") as Pad; val (l, t) = at(p, 0f, 0f); return Triple(l + 80 * d, t + p.base, 48 * d) }
        fun stroke(x0: Float, y0: Float, x1: Float, y1: Float) { val (l, t, u) = pad(); ink(*(0..8).map { k -> l + (x0 + (x1 - x0) * k / 8) * u to t - (y0 + (y1 - y0) * k / 8) * u }.toTypedArray()) }
        stroke(0f, 1.9f, .05f, 0f); stroke(.6f, 1.9f, .65f, 0f); stroke(1.2f, .15f, 1.1f, -.35f)
        pressIn("find the letters in it"); wait("the slider") { find("strokes of ll,") != null }; idle(3000); picture("punctuation-slider")
        pressIn("keep the letters as they are now"); wait("it kept") { find("write here with the pen") != null }; pressIn("done writing examples"); wait("it under its word") { find("words: ll, 1") != null }; assertTrue("its examples show", find("write another ll") != null); picture("punctuation-words")
        val ll = work { page.library.wordSamplesOf("ll") }.single(); assertEquals(2, ll.strokes.size); assertTrue(work { page.library.wordSamplesOf("ll,") }.isEmpty())
        val l = work { page.library.samplesOf("l") }; assertEquals(2, l.size); assertTrue("they are that word's", l.all { it.of == ll.id && it.word == "ll" }); assertEquals(2, work { page.library.samplesOf(",") }.size)
        // a letter that is really two is shared out on the slider, and is those two letters, not a word
        press("letters"); wait("the letters") { find("letters: th, 1") != null }; press("letters: th, 1"); idle(300)
        pressIn(views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("sample 1 of th") }); pressIn("part it into its letters")
        wait("the slider") { find("strokes of th") != null }; idle(200); Thread.sleep(400); idle(3000); picture("two-letters-slider"); assertEquals("until it is kept nothing changes", 1, work { page.library.samplesOf("th") }.size)
        pressIn("keep the letters as they are now"); wait("both letters") { work { page.library.libraryStats() }.let { it["t"] == 1 && it["h"] == 1 && "th" !in it } }; assertFalse("th" in wordList())
        wait("the first of them") { find("write another t") != null }; picture("two-letters-kept")
        // and so is one written there
        press("write a new letter"); idle(200); (reach("which letter it is") as EditText).setText("li"); stroke(0f, 1.9f, .05f, 0f); stroke(.6f, 1f, .65f, 0f); pressIn("keep this letter")
        wait("the slider") { find("strokes of li") != null }; pressIn("keep the letters as they are now"); wait("both") { work { page.library.libraryStats() }.let { it["l"] == 3 && it["i"] == 1 } }; assertFalse("li" in wordList())
        // or moved to a name of two
        pressIn("done writing examples"); press("letters: l, 3"); idle(500); pressIn(views().mapNotNull { it.contentDescription?.toString() }.first { it.startsWith("sample 1 of l") }); pressIn("move what is picked")
        (reach("really is") as EditText).let { it.requestFocus(); it.setText("il"); it.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE) }
        wait("the slider") { find("strokes of il") != null }; pressIn("leave the letters as they were".takeIf { find(it) != null } ?: "back to the examples"); idle(300); assertEquals("left as it was", 3, work { page.library.samplesOf("l") }.size)
    }

    @Test fun theListsSayThatTheyAreBeingRead() {
        press("hand"); idle(300); val hold = java.util.concurrent.CountDownLatch(1); page.library.run({ hold.await() }, urgent = true) {}
        fun says() = views().filterIsInstance<android.widget.TextView>().any { it.isShown && it.text.startsWith("Reading the letters") }
        press("letters"); idle(200); assertTrue(says()); picture("letters-reading"); hold.countDown(); wait("the letters") { find("letters: th, 1") != null }; wait("its examples") { !says() && views().any { it.contentDescription?.startsWith("sample 1 of") == true } }
    }

    @Test fun anApostropheMakesItAnotherWord() {
        press("hand"); idle(300); press("words"); wait("the words") { find("write a new word") != null }
        for (said in listOf("ill", "i'll")) {
            press("write a new word"); idle(200); (reach("what it says") as EditText).setText(said)
            val p = reach("write here with the pen") as Pad; val (l, t) = at(p, 0f, 0f); val u = 48 * d
            fun stroke(x0: Float, y0: Float, x1: Float, y1: Float) = ink(*(0..8).map { k -> l + 80 * d + (x0 + (x1 - x0) * k / 8) * u to t + p.base - (y0 + (y1 - y0) * k / 8) * u }.toTypedArray())
            stroke(0f, 1f, .05f, 0f); if ("'" in said) stroke(.45f, 1.9f, .4f, 1.5f); stroke(.9f, 1.9f, .95f, 0f); stroke(1.5f, 1.9f, 1.55f, 0f)
            pressIn("find the letters in it"); wait("the slider") { find("strokes of $said") != null }; pressIn("keep the letters as they are now"); wait("it kept") { find("write here with the pen") != null }; pressIn("done writing examples"); idle(500)
        }
        wait("both") { wordList().toSet() == setOf("quay", "ill", "i'll") }; assertEquals(2, work { page.library.wordSamplesOf("ill") }.size)
    }
}

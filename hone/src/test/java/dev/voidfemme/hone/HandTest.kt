package dev.voidfemme.hone

import android.view.inputmethod.EditorInfo
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** **hand**: reading, tidying, the letters and words collected, practice and the graphs. */
class HandTest : Drawers() {
    private fun put(name: String, text: String) { val f = reach(if (find("$name, typed") != null) "$name, typed" else name) as EditText; f.setText(text); f.onEditorAction(EditorInfo.IME_ACTION_DONE); idle(200) }
    private fun open(part: String) { if (find("letter edges") == null) { press("hand"); idle(300) }; press(part); idle(300) }
    private fun names(start: String) = views().filter { it.width > 0 }.mapNotNull { it.contentDescription?.toString() }.filter { it.startsWith(start) }
    private fun <T> work(f: () -> T): T { var r: Result<T>? = null; page.library.run(f) { r = it }; wait("the work") { r != null }; return r!!.getOrThrow() }
    private fun samples(c: String) = work { page.library.samplesOf(c).size }

    /** "minimum" in one line of humps, joined, with its dots. */
    private fun minimum(shift: Float = 0f) { val pad = key("write here with the pen"); val (l, t) = at(pad, 0f, 0f); minimumAt(l, t + pad.height / 2f + 20 * d, shift) }
    private fun minimumAt(l: Float, line: Float, shift: Float = 0f) {
        val t = 0f; val base = line
        val humps = listOf(3, 1, 2, 1, 3, 2, 3); val pts = ArrayList<Pair<Float, Float>>(); var x = 40f + shift; val dots = ArrayList<Float>()
        humps.forEachIndexed { i, n ->
            if (n == 1) dots.add(x + 6)
            repeat(n) { for (k in 0..6) { val a = Math.PI * k / 6; pts.add(l + (x + 7 - 7 * Math.cos(a).toFloat()) * d to t + base - (38 * Math.sin(a).toFloat()) * d) }; x += 14 }
            if (i < humps.lastIndex) { pts.add(l + (x + 6) * d to t + base + 1); x += 12 }
        }
        ink(*pts.toTypedArray())
        for (q in dots) ink(l + q * d to t + base - 58 * d, l + (q + 1.5f) * d to t + base - 57 * d)
    }
    private fun practise(shift: Float = 0f) {
        minimum(shift); press("find the letters in it"); wait("the letters") { find("keep these letters") != null }; idle(300)
    }

    @Test fun practiceTeachesLettersAndTheyAreLookedAfter() {
        open("practice"); picture("hand-practice"); press("practice words"); idle(400); picture("practice")
        practise(); picture("practice-looked")
        // a letter's end moved by its dot
        val w = key("letters of minimum") as InkBounds
        val before = work { samplesNow() }
        val (x, y) = at(w, 0f, 0f); val at = views().filterIsInstance<InkBounds>().first().let { v -> v.dots()[0] }
        val i0 = (0..999).first { w.x(it) == at.first && w.y(it) == at.second }
        val f = finger().down(x + at.first to y + at.second); for (j in 1..4) f.to(x + w.x(i0 + j) to y + w.y(i0 + j)); f.up(); idle(200)
        assertNotEquals("the end moved", at.first, w.dots()[0].first)
        press("keep these letters"); wait("them kept") { work { samplesNow() } > before }; idle(300)
        // three more goes at the same word, so there are averages
        repeat(3) { press("another line to copy"); idle(100); (views().filterIsInstance<Pad>().single()); while (find("minimum") == null && page.activity.window.decorView.let { views().filterIsInstance<android.widget.TextView>().none { v -> v.text == "minimum" } }) { press("another line to copy"); idle(32) }
            practise(it * 2f + 2f); press("keep these letters"); wait("the next line") { find("find the letters in it") != null }; idle(200) }
        press("done practising"); idle(300)

        open("letters"); wait("the letters") { names("letters: m").isNotEmpty() }; idle(200)
        press(names("letters: m")[0]); wait("its samples") { names("sample 1 of m").isNotEmpty() }; idle(200); picture("hand-letters")
        val had = samples("m"); assertTrue("$had", had >= 4)
        pressIn(names("sample 1 of m")[0]); idle(200); picture("hand-letters-picked")
        pressIn("the word it came from"); wait("the word") { find("ends of m") != null }; idle(200); reach("ends of m"); picture("hand-letter-word")
        val e = key("ends of m") as InkBounds; val (ex, ey) = at(e, 0f, 0f); val end = e.dots()[1]
        finger().down(ex + end.first to ey + end.second).to(ex + end.first - 12 * d to ey + end.second).up(); idle(200)
        pressIn("keep these ends"); wait("it cut again") { names("sample 1 of m").isNotEmpty() && find("keep these ends") == null }; assertEquals(had, samples("m"))
        // deleted, and put back (each time once the list shows it too: it is made again after the samples have changed, and lets go of what is picked)
        idle(300); pressIn(names("sample 1 of m")[0]); pressIn("delete what is picked"); wait("one fewer") { samples("m") == had - 1 && find("put back what was deleted") != null }; idle(300)
        press("put back what was deleted"); wait("it back") { samples("m") == had && find("put back what was deleted") == null }; idle(300)
        // moved, merged
        pressIn(names("sample 1 of m")[0]); pressIn("move what is picked"); put("really is", "w"); wait("it moved") { samples("w") == 1 && names("letters: w").isNotEmpty() }; idle(300)
        press(names("letters: m")[0]); wait("m again") { names("sample 2 of m").isNotEmpty() }; idle(200)
        val now = samples("m"); val two = names("sample").filter { " of m" in it }.take(2); assertEquals(2, two.size)
        pressIn(two[0]); val form = two[0].substringAfter("form ").take(1); names("sample").filter { " of m" in it && "form $form" in it }.drop(1).firstOrNull()?.let {
            pressIn(it); pressIn("merge what is picked into one"); wait("them merged") { samples("m") == now - 1 }; idle(300) }
        pressIn("where they disagree"); wait("the heat") { names("sample").isNotEmpty() }; idle(300); assertEquals("on", page.get("letters-heat-map")); picture("hand-letters-heat")
        pressIn("size of the shapes: xl"); idle(300); assertEquals("xl", page.get("letters-size"))
        val pair = names("written alike: ")[0]; pressIn(pair); idle(300); val (a, b) = pair.removePrefix("written alike: ").split(" and "); assertTrue(b in work { page.library.lookAlikes(a) })
        put("two letters written alike", "qg"); idle(200); assertTrue("g" in work { page.library.lookAlikes("q") })
        pressIn("learn as you write"); pressIn("work out the averages again"); idle(200); pressIn("export your letters"); idle(300)

        press("words"); idle(300); wait("the words") { names("words: minimum").isNotEmpty() }; idle(200); picture("hand-words")
        val nw = work { page.library.wordSamplesOf("minimum").size }
        pressIn(names("sample 1 of minimum")[0]); pressIn("delete what is picked"); wait("one fewer") { work { page.library.wordSamplesOf("minimum").size } == nw - 1 }; idle(300)
        wait("the key to put it back") { find("put back what was deleted") != null }; press("put back what was deleted"); wait("it back") { work { page.library.wordSamplesOf("minimum").size } == nw }; idle(300)
        pressIn(names("sample 1 of minimum")[0]); pressIn("move what is picked"); put("really is", "minimal"); wait("it moved") { work { page.library.wordSamplesOf("minimal").size } == 1 }; idle(300)
        put("a word for the list", "honing"); wait("it listed") { names("take out of the word list: honing").isNotEmpty() }; pressIn("take out of the word list: honing")
        wait("it taken out") { names("take out of the word list: honing").isEmpty() }
        val o = page.get("word-list-only"); pressIn("only words in the list"); assertNotEquals(o, page.get("word-list-only"))

        press("letters"); idle(300)
        pressIn("forget the style history"); idle(100); press("forget the style history")
        pressIn("forget all letters and words"); assertTrue("asked first", samples("m") > 0); pressIn("forget all letters and words"); wait("none left") { samples("m") == 0 }
    }
    private fun samplesNow() = page.library.libraryStats().values.sum()
    private fun InkBounds.dots(): List<Pair<Float, Float>> = handles()

    @Test fun lettersFromAPageLeadBackToItAndMendIt() {
        // a page teaches only letters that are sure, so practice comes first
        open("practice"); press("practice words"); idle(400); practise(); press("keep these letters"); wait("them kept") { work { samplesNow() } > 0 }; idle(300); press("done practising"); idle(300)
        val had = samples("m"); val home = page.document.id
        val (l, t) = onPage(0f, 0f); minimumAt(l, t + 220 * d); wait("the word") { words.isNotEmpty() }; idle(2500)
        assertEquals("one word", 1, words.size)
        fun choose() { finger().down(page.shownWords[0].box.let { onPage(it.centerX(), it.centerY()) }).also { idle(500) }.up(); idle(300) }
        choose(); press("word"); idle(300); put("what it says", "minimum"); wait("it learned") { samples("m") > had }; idle(500)
        assertEquals("minimum", words[0].text?.text)
        if (find("rebuild it from your letters") == null) { if (find("word") == null) choose(); press("word"); idle(300) }
        press("rebuild it from your letters"); wait("it rebuilt") { words[0].repaired != null }; idle(400); picture("hand-rebuilt")
        choose(); press("word"); idle(300)
        press("undo repair"); idle(300); assertNull(words[0].repaired)
        page.openNew("Elsewhere"); wait("another page") { page.document.id != home && page.document.words.isEmpty() }; idle(400)
        open("letters"); wait("the letters") { names("letters: m").isNotEmpty() }; idle(200); press(names("letters: m")[0]); idle(400)
        val mine = work { page.library.templates().filter { it.char == "m" }.mapIndexed { f, v -> page.library.samplesOfVariant(v).indexOfFirst { it.source == home }.let { k -> "sample ${k + 1} of m, form ${f + 1}".takeIf { k >= 0 } } }.filterNotNull().first() }
        pressIn(names(mine)[0]); pressIn("the word it came from"); wait("the word") { find("ends of m") != null }; idle(200)
        pressIn("open the page with its word"); wait("its page") { page.document.id == home && words.size == 1 }
    }

    @Test fun readingsEdgesAndReadingNow() {
        given("alpha beta")
        pull("hand", 1); assertTrue(page.showText); idle(300); picture("hand-readings"); pull("hand", 1); assertFalse(page.showText)
        pull("hand", 2); assertTrue(page.showLetters); idle(600); picture("hand-edges"); pull("hand", 2); assertFalse(page.showLetters)
        pull("hand", 0); idle(300)
    }

    @Test fun everySettingForReadingAndTidying() {
        open("tidying"); picture("hand-tidying")
        fun flip(name: String, key: String) { val was = page.get(key); pressIn(name); assertNotEquals(name, was, page.get(key)) }
        flip("tidy after a pause", "clean-after-pause"); flip("read after a pause", "read-after-pause"); flip("spelling helps guess", "spell-guess"); flip("google's reader", "ml-kit")
        for ((n, k, v) in listOf(Triple("baseline", "cleanup.baseline", "0.3"), Triple("slant", "cleanup.slant", "0.4"), Triple("size", "cleanup.size", "0.2"), Triple("smoothness", "cleanup.smoothing", "0.1"),
            Triple("spacing", "cleanup.spacing", "0.6"), Triple("pressure", "cleanup.pressure", "0.7"), Triple("share of your history", "history-share", "0.25"), Triple("how fast old writing fades", "history-half-life", "20"),
            Triple("words held back", "hold-words", "3"), Triple("held for", "hold-pause-ms", "4000"), Triple("wait for dots and crosses", "dot-wait-ms", "900"))) {
            put(n, v); assertEquals(n, v.toDouble(), page.get(k)!!.toDouble(), 0.001) }
        put("a slant you choose", "12"); assertEquals("12", page.get("slant-by-hand")); put("a slant you choose", "off"); assertEquals("off", page.get("slant-by-hand")); put("a word gap you choose", "1.2"); assertEquals("1.2", page.get("word-gap-by-hand"))
        for (o in listOf("direction", "dtw", "elastic")) { pressIn("how words are matched: $o"); assertEquals(o, page.get("word-recognizer")) }
        for (o in listOf("history", "blend", "page")) { val f = names("toward").first(); if (key(f) is EditText) put(f, o) else pressIn("toward: $o"); assertEquals(o, page.get("pull-toward")) }
        pressIn("update the recognition models")
    }

    @Test fun yourOwnReturnMark() {
        open("practice"); press("practice your return mark"); idle(400); val pad = key("write here with the pen"); val (x, y) = at(pad)
        press("keep this return mark"); assertEquals(0, page.library.learnedReturns.size)
        repeat(2) { n -> ink(x + 40 * d to y - 40 * d, x + 42 * d to y, x + 20 * d to y + 8 * d, x - 60 * d to y + 10 * d); press("keep this return mark"); wait("it kept") { page.library.learnedReturns.size == n + 1 }; idle(200) }
        picture("practice-return"); press("forget your return marks"); wait("them gone") { page.library.learnedReturns.isEmpty() }; press("done practising")
    }

    @Test fun graphsOfTheWriting() {
        open("practice"); press("open the graphs"); idle(400)
        minimum(); idle(300); picture("hand-graphs")
        press("graphs of speed"); assertEquals("speed", page.get("analysis-graphs")); press("graphs of position"); assertEquals("position", page.get("analysis-graphs"))
        press("16 harmonics"); assertEquals("16", page.get("analysis-harmonics")); picture("hand-graphs-16")
        put("seconds shown, typed", "8"); assertEquals(8.0, page.get("analysis-window")!!.toDouble(), 0.01)
        press("clear the graphs"); press("done with the graphs"); idle(300); assertNull(find("clear the graphs"))
    }

    @Test fun theRecogniserIsTried() {
        press("settings"); idle(300); press("machine"); idle(300); pressIn("try the recogniser on a drawing"); idle(400)
        val card = views().filterIsInstance<TryCard>().single(); var asked = ""
        card.read = { tag, ink, _ -> asked = tag; "circle, from ${ink.size}" }
        val pad = key("write here with the pen"); press("try: shapes")
        ink(*(0..24).map { val a = 2 * Math.PI * it / 24; at(pad).let { (x, y) -> x + 60 * d * Math.cos(a).toFloat() to y + 60 * d * Math.sin(a).toFloat() } }.toTypedArray())
        wait("an answer") { views().filterIsInstance<android.widget.TextView>().any { it.text == "circle, from 1" } }; assertEquals("zxx-Zsym-x-shapes", asked); picture("hand-try")
        press("clear the drawing"); press("done trying"); idle(200); assertNull(find("try: shapes"))
    }

    @Test @Config(qualifiers = SIDEWAYS, fontScale = 1.5f) fun sidewaysLargeAtNight() {
        page.setNight(true); given("alpha beta")
        for (x in listOf("tidying", "letters", "words", "practice")) { open(x); picture("sideways-hand-$x") }
        press("practice words"); idle(400); minimum(); picture("sideways-practice"); press("find the letters in it"); wait("the letters") { find("keep these letters") != null }; picture("sideways-practice-looked"); press("done practising")
        open("practice"); press("open the graphs"); idle(300); picture("sideways-graphs"); assertNotNull(find("done with the graphs"))
    }
}

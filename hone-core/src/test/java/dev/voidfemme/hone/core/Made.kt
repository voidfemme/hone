package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map

/**
 * Made-up strokes, words and documents for the tests that say what must hold for every case
 * (`checkAll`). What is made shrinks: lists get shorter and numbers smaller until the case that
 * fails is as plain as it can be. Every word gets an id of its own each time.
 */
object Made {
    /** The words [Fake] can write. */
    val INKS = listOf("help", "gully", "hymn", "plum", "lily", "hue", "nil", "mug", "glyph", "ye")

    /** One word to come: which ink, what it is said to read, and how it is set. */
    data class W(val ink: String, val text: String?, val size: Double = 1.0, val style: WordStyle = WordStyle.NONE)

    /** One paragraph to come. */
    data class P(val words: List<W>, val blank: Int = 0, val indent: Int = 0)

    private val written = HashMap<String, List<InkStroke>>()
    private const val XH = 40.0

    /** [ink] as strokes at the origin, with new ids. */
    fun strokes(ink: String): List<InkStroke> =
        written.getOrPut(ink) { Fake.word(ink, Fake.Style(originX = 0.0, baseY = 100.0, xh = XH)).strokes }.map { InkStroke(it.points, it.color, it.width, tags = it.tags) }

    fun word(w: W): DocWord {
        val (dots, main) = strokes(w.ink).let { all -> all.drop(1) to all.take(1) }
        return DocWord(Doc.newId(), main, dots, Fake.metrics(Fake.Style(originX = 0.0, baseY = 100.0, xh = XH)),
            text = w.text?.let { WordText(it, "en-US", 0.0, confirmed = true) }, size = w.size, style = w.style)
    }

    fun doc(ps: List<P>): Doc = Doc("made", 0L, ps.filter { it.words.isNotEmpty() }.map { p -> Paragraph(p.words.map(::word), p.blank, p.indent) })

    /** A drawing: a circle of radius [r]. */
    fun figure(r: Double, wrap: Wrap = Wrap.BLOCK) = DocFigure(Doc.newId(), listOf(Fake.circle(r, r, r, mapOf(Tags.KIND to Tags.DOODLE))), wrap)

    // ---------- what checkAll draws from ----------

    val points: Arb<InkPoint> = Arb.bind(Arb.int(-2000..4000), Arb.int(-2000..4000), Arb.int(0..100), Arb.int(0..100_000)) { x, y, p, t ->
        InkPoint(x / 2f, y / 2f, p / 100f, 0f, 0f, t.toLong())
    }

    /** A stroke that goes on in time, from one point to [longest]. */
    fun stroke(longest: Int = 40): Arb<InkStroke> = Arb.list(points, 1..longest).map { ps ->
        InkStroke(ps.mapIndexed { i, p -> p.copy(timeMs = 1000L + 8 * i) }, 0xff000000.toInt(), 3f)
    }

    val style: Arb<WordStyle> = Arb.bind(Arb.int(0..15), Arb.element(null, 0xffcc0000.toInt()), Arb.element(null, 0xffffee00.toInt()), Arb.element(null, null, "doc:other", "https://example.org")) { bits, ink, high, link ->
        WordStyle(bold = bits and 1 != 0, italic = bits and 2 != 0, underline = bits and 4 != 0, strike = bits and 8 != 0, ink = ink, highlight = high, link = link)
    }

    /** Plain words: nothing among them starts a list, a heading or a box. */
    val word: Arb<W> = Arb.bind(Arb.element(INKS), Arb.element("one", "two", "three", "stone", "river", "a", null)) { i, t -> W(i, t) }

    /** Words in any style and size. */
    val styledWord: Arb<W> = Arb.bind(word, Arb.element(1.0, 1.0, 0.7, 1.5, 2.0), style) { w, s, st -> w.copy(size = s, style = st) }

    fun paragraph(of: Arb<W> = word, words: IntRange = 1..8): Arb<P> =
        Arb.bind(Arb.list(of, words), Arb.element(0, 0, 0, 1, 2), Arb.element(0, 0, 0, 1, 3)) { ws, b, i -> P(ws, b, i) }

    /** What a document is made of; [doc] makes the document, with new ids. Use this when the test needs two alike. */
    fun plan(of: Arb<W> = word, paragraphs: IntRange = 1..6, words: IntRange = 1..8): Arb<List<P>> = Arb.list(paragraph(of, words), paragraphs)

    fun docs(of: Arb<W> = word, paragraphs: IntRange = 1..6, words: IntRange = 1..8): Arb<Doc> = plan(of, paragraphs, words).map(::doc)

    /** An item or a place picked by number, whatever the length: `list.at(n)`. */
    fun <T> List<T>.at(n: Int): T = this[Math.floorMod(n, size)]
}

package dev.voidfemme.hone

import dev.voidfemme.hone.core.Aligner
import dev.voidfemme.hone.core.Form
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.LetterMatch
import dev.voidfemme.hone.core.LetterStatus
import dev.voidfemme.hone.core.Letters
import dev.voidfemme.hone.core.SampleText
import dev.voidfemme.hone.core.WordAlignment
import dev.voidfemme.hone.core.WordInk
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Collecting samples of your handwriting: something to copy, the check of where each letter
 * starts and ends in what you wrote, moving those boundaries, and keeping the result. No
 * interface: capture the ink with an InkCanvas (as [HonePage] does) and hand it to [check].
 *
 * Everything here is called on the screen thread, and answers on it.
 */
class Practice(private val engine: Engine, private val rnd: Random = Random(System.currentTimeMillis())) {

    /** What there is to copy. */
    enum class Kind { WORDS, PUNCTUATION, SENTENCES, NUMBERS }

    /** One word of what you wrote: its ink and its letters, whose boundaries can move. */
    class Word internal constructor(val ink: WordInk, val text: String, private val found: MutableList<LetterMatch>) {
        /** Each letter with the ink points it covers (start until end). */
        val letters: List<LetterMatch> get() = found
        /** Letters of the text not found in the ink. */
        val missing: List<Char> get() = found.filter { it.status == LetterStatus.MISSING }.map { it.char }

        // distance along the ink, where a pen lift costs nothing: a boundary moves on to the
        // next stroke as easily as along this one
        private val arc = DoubleArray(ink.size).also { a ->
            for (i in 1 until ink.size) a[i] = a[i - 1] + if (ink.strokeStart[i]) 0.0 else ink.points[i].dist(ink.points[i - 1])
        }

        /** The ink points the boundary before letter [letter] (1 or more) may sit at. */
        fun range(letter: Int): IntRange {
            val before = found[letter - 1]
            val after = found[letter]
            val lo = before.start + if (before.status == LetterStatus.MISSING) 0 else 1
            val hi = after.end - if (after.status == LetterStatus.MISSING) 0 else 1
            // a letter not found at the end of the word starts one past its last point: only real points
            return maxOf(0, lo)..minOf(hi, ink.size - 1)
        }

        /**
         * Moves the boundary before letter [letter] to the ink nearest ([x], [y]), in the
         * ink's own coordinates. It follows the stroke through loops and crossings instead of
         * jumping to another pass of the line. False when it has nowhere to go.
         */
        fun moveBoundary(letter: Int, x: Double, y: Double): Boolean {
            if (letter !in 1 until found.size || ink.size == 0) return false
            val r = range(letter)
            if (r.first > r.last) return false
            val cur = found[letter].start.coerceIn(0, ink.size - 1)
            val i = r.minBy { j -> hypot(ink.points[j].x - x, ink.points[j].y - y) + 0.5 * abs(arc[j] - arc[cur]) }
            found[letter - 1] = settle(found[letter - 1].copy(end = i))
            found[letter] = settle(found[letter].copy(start = i))
            return true
        }

        /** A letter given ink is found (you checked it by eye); one left with none is missing. */
        private fun settle(l: LetterMatch): LetterMatch = when {
            l.end > l.start && l.status == LetterStatus.MISSING -> l.copy(status = LetterStatus.WEAK)
            l.end <= l.start -> l.copy(status = LetterStatus.MISSING, end = l.start)
            else -> l
        }

        internal fun alignment() = WordAlignment(text, found.toList(), emptyList(), 0.0)
    }

    /** The words checked so far, in order. */
    val words: List<Word> get() = checked
    private val checked = ArrayList<Word>()
    /** Whether a check is still going. [accept] waits for it. */
    var checking = false
        private set

    private var counts: Map<String, Int> = emptyMap()
    private val sentences = ArrayList<String>()
    private var text = ""
    private var strokes: List<InkStroke> = emptyList()
    private val gen = AtomicInteger()   // a newer check makes older ones stop and be ignored

    /** Loads how many samples there are of each letter, which [next] picks sentences by. */
    fun refresh(done: () -> Unit = {}) = engine.run({ engine.libraryStats() }, name = "engine.library_stats") { r ->
        r.getOrNull()?.let { counts = it }
        done()
    }

    /** Something to copy. [index] counts up for as long as you like; a sentence is made fresh each time, for the letters you have fewest of. */
    fun next(kind: Kind, index: Int): String = when (kind) {
        Kind.WORDS -> PROMPTS[index.mod(PROMPTS.size)]
        Kind.PUNCTUATION -> SYMBOL_PROMPTS[index.mod(SYMBOL_PROMPTS.size)]
        Kind.NUMBERS -> NUMBER_PROMPTS[index.mod(NUMBER_PROMPTS.size)]
        Kind.SENTENCES -> SampleText.next(rnd, { c -> counts[c.toString()] ?: 0 }, sentences.takeLast(12)).also { sentences.add(it) }
    }

    /**
     * Finds each letter of [text] in [ink]. [word] is called as each word is ready (its index,
     * how many there will be), so its boundaries can be moved while the rest are worked out.
     * [done] gets false when the ink couldn't be measured (writing bigger helps).
     */
    fun check(ink: List<InkStroke>, text: String, word: (Int, Int) -> Unit = { _, _ -> }, done: (Boolean) -> Unit) {
        val g = gen.incrementAndGet()
        checked.clear()
        this.text = text
        strokes = ink.toList()
        if (strokes.isEmpty()) { checking = false; done(false); return }
        checking = true
        val snapshot = strokes
        engine.run({
            engine.alignPromptWords(snapshot, text, { gen.get() != g }) { k, n, r ->
                if (gen.get() != g) return@alignPromptWords
                checked.add(Word(r.first, r.second.text, r.second.letters.toMutableList()))
                word(k, n)
            }
        }, urgent = true, name = "engine.sample_check") { res ->
            if (gen.get() != g) return@run
            checking = false
            done(res.getOrNull() != null)
        }
    }

    /** Forgets what was checked, to write it again. A check still going stops. */
    fun clear() {
        gen.incrementAndGet()
        checking = false
        checked.clear()
        strokes = emptyList()
    }

    /**
     * Keeps the letters (and whole words) as checked, with the boundaries where you left them.
     * [done] gets how many samples were added, or null when it failed or nothing was checked.
     */
    fun accept(done: (Int?) -> Unit) {
        if (checking || checked.isEmpty()) return done(null)
        val parts = checked.map { it.ink to it.alignment() }
        val line = text
        val all = strokes
        engine.run({
            var n = 0
            for ((ink, a) in parts) {
                val marks = ink.marks ?: emptyList()
                val letters = Aligner.samples(ink, a, Form.CURSIVE, "prompt", acceptWeak = true, marks = marks)
                // whole-word samples are single words of letters (they're for rebuilding words)
                val oneWord = a.text.isNotEmpty() && a.text.none { it.isWhitespace() || Letters.isSymbol(it) }
                val word = if (a.missingCount == 0 && oneWord) listOf(WordLibrary.sample(ink, a.text, "prompt", marks)) else emptyList()
                n += engine.addSamples(letters) + engine.addWordSamples(word)
            }
            // every accepted line is also kept whole, ink with timing and the text, for later
            val (ink, a) = if (parts.size == 1) parts[0] else Aligner.joinParts(parts, line, parts[0].first.metrics)
            engine.recordSample(line, all, a, ink)
            n
        }, name = "engine.sample_accept") { res ->
            if (res.isSuccess) clear()
            done(res.getOrNull())
        }
    }

    /** Whether [ink] already counts as your return mark, and how many of yours are kept. [xHeight]: the letter size, px. */
    fun checkReturn(ink: List<InkStroke>, xHeight: Double, done: (Boolean, Int) -> Unit) = engine.run({
        engine.loadReturns()
        Gestures.isReturn(ink, xHeight, engine.learnedReturns) to engine.learnedReturns.size
    }, name = "engine.return_check") { res -> res.getOrNull()?.let { done(it.first, it.second) } }

    /** Keeps [ink] as one more of your return marks; [done] gets how many there are. */
    fun keepReturn(ink: List<InkStroke>, done: (Int) -> Unit) =
        engine.run({ engine.addReturn(ink) }, name = "engine.return_add") { res -> done(res.getOrDefault(0)) }

    companion object {
        /** Every lowercase letter of both alphabets, plus joins worth having (о→л, о→м, в→я...). */
        val PROMPTS = listOf(
            "minimum", "молоко", "the", "что", "quick", "съешь", "brown", "мягких", "fox", "французских",
            "jumps", "булок", "over", "выпей", "lazy", "чаю", "dog", "щука", "hello", "жизнь",
            "awkward", "олень", "pajamas", "ёлка", "rhythm", "ящик", "vexing", "шум", "jinx", "эхо",
            "quiz", "цвет", "bevy", "фильм", "glyph", "объём", "and", "вяз", "with", "мама",
            "zebra", "лампа", "kayak", "тишина", "fuzzy", "мыло", "sixth", "привет", "own", "домой",
        )

        /**
         * Lines with every punctuation mark of English and Russian and the symbols of code
         * and maths, in context (after words, inside brackets, between numbers), so each is
         * learned where it really sits. Short enough to write on one line.
         */
        val SYMBOL_PROMPTS = listOf(
            "Hello, world! How are you?",
            "Привет, мир! Как дела?",
            "«Да», — сказал он. „Нет“…",
            "“Quotes,” ‘single’, 'plain'",
            "and \"double\": fine.",
            "Wait... really?! ¿Sí? ¡Sí!",
            "print(\"x = 1\");",
            "if (a <= b) { c++; }",
            "a[i] = b * 2 + c / 3 - 4;",
            "x² + y³ = r¹ · 2",
            "#include <stdio.h> @user",
            "$5.99 & 10% off",
            "€3, £2, ₽100",
            "50°C ± 2 ≈ 48–52",
            "№ 7, § 3: ok; next — go",
            "~/notes_2026.md | less",
            "C:\\path\\to\\file",
            "3 × 4 ÷ 2 ≠ 5 → ∞",
            "a ≤ b ≥ c, x ← y ↑ ↓",
            "√2, π, ∑, ∫, ∆, Δ",
            "f(x) = {1; 2} ^ n",
            "`code` and ´accent´",
            "‹one› ‚low‘ hy‐phen − 1",
            "Ёлки-палки, ура!",
            "Съешь же ещё этих булок,",
            "да выпей чаю.",
            "The quick brown fox.",
            "0 1 2 3 4 5 6 7 8 9",
        )

        /**
         * Numbers as you write them: every digit, numbers of several digits (each digit's own
         * strokes, a 4 or a 7 often two), list numbers ("1." "10."), and numbers among symbols.
         */
        val NUMBER_PROMPTS = listOf(
            "0 1 2 3 4 5 6 7 8 9",
            "1. 2. 3. 4. 5.",
            "6. 7. 8. 9. 10.",
            "11) 12) 13) 20)",
            "10 25 47 100 365",
            "7 77 777 4 44 444",
            "3.14 2.718 1,000",
            "12:30 7:45 23:59",
            "2026-12-14",
            "1st 2nd 3rd 4th",
            "(555) 123-4567",
            "1/2 3/4 5/8",
            "x = 42, y = -17",
            "1984 1066 2001",
            "$12.50 €8 ₽300 99%",
            "86 68 89 98 69",
            "№ 42, § 7, # 13",
        )

        /** Letters that are often written the same way in both alphabets, to offer as look-alikes (see [Engine.setLookAlike]). */
        val LOOK_ALIKES = listOf(
            "a" to "а", "c" to "с", "e" to "е", "o" to "о", "p" to "р", "x" to "х", "y" to "у",
            "A" to "А", "B" to "В", "C" to "С", "E" to "Е", "H" to "Н", "K" to "К", "M" to "М", "O" to "О", "P" to "Р", "T" to "Т", "X" to "Х",
            // in cursive
            "m" to "т", "u" to "и", "n" to "п", "g" to "д",
        )
    }
}

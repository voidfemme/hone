package dev.voidfemme.hone

import dev.voidfemme.hone.core.Aligner
import dev.voidfemme.hone.core.Gestures
import dev.voidfemme.hone.core.Recording
import dev.voidfemme.hone.core.SampleText
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Collecting samples of your handwriting: something to copy, the check of where each letter
 * starts and ends in what you wrote, setting that right, and keeping the result. No
 * interface: capture the ink with an InkCanvas (as [HonePage] does) and hand it to [check].
 *
 * Everything here is called on the screen thread, and answers on it.
 */
class Practice(private val engine: Engine, private val rnd: Random = Random(System.currentTimeMillis())) {

    /** What there is to copy. */
    enum class Kind { WORDS, PUNCTUATION, SENTENCES, NUMBERS }

    /** One word of what you wrote, with its strokes shared out among its letters. Both can be changed until it is kept. */
    class Word internal constructor(val bench: Engine.Bench) {
        val text: String get() = bench.word.text
        var recording: Recording = bench.recording
        /** Letters that weren't found, and haven't been put in their place since. They aren't kept. */
        var missing: Set<Int> = bench.guessed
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
                if (r != null) { checked.add(Word(r)); word(k, n) }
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
        val parts = checked.map { Triple(it.bench, it.recording, it.missing) }
        val line = text
        val all = strokes
        engine.run({
            var n = 0
            for ((b, r, missing) in parts) engine.keep(b, r, missing)?.let { n += it.added + if (it.word.id.isNotEmpty()) 1 else 0 }
            // every accepted line is also kept whole, ink with timing and the text, for later
            val inks = parts.mapNotNull { (b, r, _) -> val a = engine.lettersOf(b, r); b.ink?.first?.let { i -> a?.let { i to it } } }
            if (inks.isNotEmpty()) { val (ink, a) = if (inks.size == 1) inks[0] else Aligner.joinParts(inks, line, inks[0].first.metrics); engine.recordSample(line, all, a, ink) }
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

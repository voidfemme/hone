package dev.voidfemme.hone.core

import kotlin.random.Random

/**
 * Lines to write as samples: short public-domain lines (English and Russian), and
 * generated nonsense, including code and maths, so every letter, join, pen lift and
 * symbol turns up in context. [next] picks lines that cover what your library has least of.
 */
object SampleText {

    /** Short lines from public-domain writing (all published long before 1929). */
    val ENGLISH = listOf(
        "To be, or not to be:", "All the world's a stage,", "Brevity is the soul of wit.",
        "What's in a name?", "Out, damned spot!", "Et tu, Brute?", "Lord, what fools these mortals be!",
        "Call me Ishmael.", "It was the best of times,", "Reader, I married him.",
        "Hope is the thing with feathers", "I'm Nobody! Who are you?",
        "Water, water, every where,", "Once upon a midnight dreary,", "Quoth the Raven \"Nevermore.\"",
        "Tyger Tyger, burning bright,", "O Captain! my Captain!", "I celebrate myself,",
        "Do I contradict myself?", "Simplify, simplify.",
        "In the beginning was the Word,", "Let there be light:", "Be still, and know that I am God.",
        "Consider the lilies of the field,", "Jesus wept.", "Blessed are the meek:",
        "The truth shall make you free.", "Ask, and it shall be given you;",
    )

    val RUSSIAN = listOf(
        "Я помню чудное мгновенье:", "Мороз и солнце; день чудесный!", "Мой дядя самых честных правил,",
        "Буря мглою небо кроет,", "Что день грядущий мне готовит?", "Белеет парус одинокой",
        "Выхожу один я на дорогу;", "Умом Россию не понять,", "Люблю грозу в начале мая,",
        "Краткость — сестра таланта.", "Карету мне, карету!", "Счастливые часов не наблюдают.",
        "А судьи кто?", "Кто виноват? Что делать?",
        "В начале было Слово,", "Да будет свет.", "Блаженны кроткие,", "Иисус прослезился.",
    )

    // ---- nonsense ----
    private val adjEn = listOf("quiet", "zesty", "brown", "jagged", "velvet", "fuzzy", "quick", "waxen", "hazy", "jolly", "vexed", "lazy", "pale", "giddy", "wry")
    private val nounEn = listOf("fox", "quill", "jackal", "zephyr", "kettle", "wyvern", "bishop", "oxen", "sphinx", "yak", "jumper", "gnome", "lynx", "badger", "quiz")
    private val nounsEn = listOf("foxes", "quills", "kettles", "wyverns", "sphinxes", "gnomes", "lynxes", "badgers", "jugs", "boxes")
    private val verbEn = listOf("jumps", "whistles", "quivers", "zigzags", "hums", "vanishes", "glows", "waltzes", "frowns", "yawns")
    private val verbBaseEn = listOf("jump", "whistle", "quiver", "zigzag", "hum", "vanish", "glow", "waltz", "frown", "yawn")
    private val advEn = listOf("quickly", "lazily", "vividly", "boldly", "gently", "wryly", "joyfully", "oddly", "barely")
    private val nameEn = listOf("Quinn", "Zara", "Jove", "Wyatt", "Xena", "Kip", "Vera", "Hal", "Bex")
    private val excl = listOf("Hush", "Look", "Wait", "Yikes", "Oh dear", "Quick", "Help")

    private val nounRu = listOf("кот", "ёж", "жук", "щегол", "хорёк", "шмель", "юнга", "филин", "чиж", "ящер", "цирюльник", "эльф")
    private val verbRu = listOf("спит", "поёт", "ждёт", "шуршит", "жужжит", "щурится", "мечтает", "пыхтит", "фыркает", "шьёт")
    private val advRu = listOf("тихо", "щедро", "ужасно", "весело", "хитро", "гордо", "въедливо", "нежно", "чуть-чуть")
    private val exclRu = listOf("Тише", "Смотри", "Ой", "Ура", "Эй", "Беги", "Жуть")

    private val vars = listOf("x", "y", "n", "i", "k", "val", "sum", "acc")
    private val funcs = listOf("f", "g", "max", "len", "sqrt", "map", "abs")

    private fun <T> Random.pick(list: List<T>) = list[nextInt(list.size)]
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /** One line of nonsense: English, Russian, or code and maths. */
    fun nonsense(rnd: Random, kind: Int = rnd.nextInt(3)): String = when (kind) {
        0 -> when (rnd.nextInt(5)) {
            0 -> "The ${rnd.pick(adjEn)} ${rnd.pick(nounEn)} ${rnd.pick(verbEn)} ${rnd.pick(advEn)}."
            1 -> "${rnd.pick(nameEn)} saw ${rnd.nextInt(2, 99)} ${rnd.pick(nounsEn)}, ${rnd.pick(advEn)}!"
            2 -> "Why does the ${rnd.pick(nounEn)} ${rnd.pick(verbBaseEn)}?"
            3 -> "\"${rnd.pick(excl)}!\" said the ${rnd.pick(nounEn)}."
            else -> "${cap(rnd.pick(nounEn))} #${rnd.nextInt(1, 40)}: ${rnd.pick(adjEn)} & ${rnd.pick(adjEn)}"
        }
        1 -> when (rnd.nextInt(4)) {
            0 -> "${cap(rnd.pick(nounRu))} ${rnd.pick(verbRu)} ${rnd.pick(advRu)}."
            1 -> "«${rnd.pick(exclRu)}!» — сказал ${rnd.pick(nounRu)}."
            2 -> "Где ${rnd.pick(nounRu)}? ${cap(rnd.pick(nounRu))} ${rnd.pick(verbRu)}…"
            else -> "№ ${rnd.nextInt(1, 99)}: ${rnd.pick(nounRu)} ${rnd.pick(verbRu)}; ${rnd.pick(nounRu)} тоже."
        }
        else -> {
            val v = rnd.pick(vars); val w = rnd.pick(vars); val n = rnd.nextInt(2, 64)
            when (rnd.nextInt(7)) {
                0 -> "$v = ${rnd.pick(funcs)}($w, $n);"
                1 -> "if ($v <= $n) { $w++; }"
                2 -> "$v[$n] := $n * $w - 1"
                3 -> "$n% of $${rnd.nextInt(1, 99)}.${rnd.nextInt(10, 99)} ≈ ${rnd.nextInt(1, 50)}"
                4 -> "~/${rnd.pick(nounEn)}_$n.md | less"
                5 -> "$v² + $w ≥ $n → ∞?"
                else -> "\"${rnd.pick(nounEn)}\" != '${rnd.pick(nounEn)}' // ${rnd.pick(advEn)}"
            }
        }
    }

    /**
     * The next line to write: of a handful of candidates (quotes and nonsense), the one
     * whose characters your library has fewest samples of ([have] counts them).
     */
    fun next(rnd: Random, have: (Char) -> Int, avoid: Collection<String> = emptyList()): String {
        val candidates = ArrayList<String>()
        repeat(4) { candidates.add(rnd.pick(ENGLISH)) }
        repeat(3) { candidates.add(rnd.pick(RUSSIAN)) }
        repeat(6) { candidates.add(nonsense(rnd)) }
        return candidates.filter { it !in avoid }.ifEmpty { candidates }.maxBy { line ->
            val chars = line.filter { !it.isWhitespace() }.toSet()
            chars.sumOf { 1.0 / (1 + have(it)) } / kotlin.math.sqrt(line.length.toDouble()) + rnd.nextDouble() * 0.05
        }
    }
}

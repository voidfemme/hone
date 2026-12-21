package dev.voidfemme.hone.core

/**
 * Whole-word recognition against your own writings of a word ([WordLibrary]): "which of the
 * words I've written does this ink look like?". The reader asks it two things: which of your
 * words to add to the readings ([nearest]) and how far the ink is from a reading
 * ([distance], which becomes part of that reading's score).
 *
 * To add a recognizer: implement this, give it a [name] and register it in [WordRecognizers].
 * It then shows up as a value of the `word-recognizer` line in hone.conf. To improve one in
 * place, change its parameters (each implementation keeps them in one object at the top of
 * its file) and bump [version].
 *
 * Training: the samples live in [WordLibrary]. A confirmed word is added there, and every
 * recognizer follows [WordLibrary.version] on its own, so there's nothing to call. A recognizer
 * keeps only what it needs per sample (a few dozen numbers), made on first use.
 */
interface WordRecognizer {
    /** The value in hone.conf. */
    val name: String

    /** Changes whenever scores change, so anything kept from an older version isn't trusted. */
    val version: Int

    /** How close a word has to look for [nearest] to offer it. Distances differ per method, so each has its own. */
    val near: Double

    /** Multiplies [distance] into a score like an alignment's (see Reader.WORD_SCALE). */
    val scoreScale: Double

    /** Words with enough samples to be recognized; [text] as stored. */
    fun has(text: String): Boolean

    /** Your words [ink] looks most like: up to [max], none further than [within], nearest first. */
    fun nearest(ink: WordInk, max: Int = 3, within: Double = near): List<Pair<String, Double>>

    /** How far [ink] is from your writings of [text] (smaller is closer), or null when [text] has too few samples. */
    fun distance(ink: WordInk, text: String): Double?
}

object WordRecognizers {
    /** Used when hone.conf names none, or one that doesn't exist. */
    const val DEFAULT = "elastic"

    /** All of them, in the order hone.conf lists. */
    val names = listOf("elastic", "direction", "dtw")

    fun create(name: String, lib: WordLibrary, use: (WordSample) -> Boolean = { true }): WordRecognizer = when (name) {
        "dtw" -> WordMatch.Index(lib, use)
        "elastic" -> ElasticMsm.Index(lib, use)
        else -> DirectionEdit.Index(lib, use)
    }
}

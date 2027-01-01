package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import dev.voidfemme.hone.core.Recording
import dev.voidfemme.hone.core.WordLibrary
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind

/**
 * One example of a word with its strokes on a slider ([StrokeSlider]), and under it each of its
 * letters as it comes out. A letter and its word are one thing here: whatever changes for the one
 * changes for the other, and for its neighbours. [done] is told whether it was kept.
 */
@SuppressLint("ViewConstructor")
class CutDesk(private val page: HonePage, private val bench: Engine.Bench, private val open: (String, Long?) -> Unit, private val done: (Boolean) -> Unit) : LinearLayout(page.activity) {
    private val keys = Parts.keys(context, emptyList()); private val chosen = LinearLayout(context).apply { orientation = VERTICAL }; private val letters = Parts.keys(context, emptyList())
    private val slider = StrokeSlider(context, "strokes of ${bench.word.text}", bench.recording, bench.unsure, bench.focus, page.host::say, { page.feel?.cue(Cue(CueKind.RATIO, listOf(1.0))) }) { show() }
    private val cards = HashMap<Int, Pair<Any?, View>>()
    private val said get() = bench.recording.letters

    init {
        orientation = VERTICAL
        addView(Parts.words(context, bench.word.text, 28f, heavy = true))
        if (bench.note.isNotEmpty()) addView(Parts.note(context, bench.note))
        addView(keys)
        addView(slider, LayoutParams(-1, Parts.px(context, 384f)))
        addView(chosen)
        addView(Parts.words(context, if (bench.alone) "the letter" else "its letters", 15f, heavy = true).apply { setPadding(0, Parts.px(context, 16f), 0, 0) })
        addView(letters)
        addView(Parts.note(context, HOW))
        show()
    }

    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = WordKey(context, word, name, lit) { act() }
    private fun fill(into: ViewGroup, vs: List<View>) { into.removeAllViews(); vs.forEach { into.addView(it) } }

    private fun show() {
        val r = slider.now; val p = slider.picked
        fill(keys, listOfNotNull(key("keep it", "keep the letters as they are now") { keep() }, key("undo", "undo the last change to the letters") { if (slider.canUndo) slider.undo() else page.host.say("There is nothing to undo.") },
            key("as it was", "the letters as they were") { slider.asItWas() }, bench.docId?.let { id -> key("open its page", "open the page with its word") { open(id, bench.wordId) } },
            if (slider.canUndo) Sure(context, "leave it", "leave the letters as they were") { done(false) } else key("back", "back to the examples") { done(false) }))
        chosen.removeAllViews()
        if (p in 0 until r.pieces) {
            val whose = r.owners(p).sorted().joinToString(" and ") { said[it].toString() }
            chosen.addView(Parts.words(context, if (whose.isEmpty()) "chosen: a stretch without a letter" else "chosen: $whose", 13f, quiet = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            chosen.addView(Parts.keys(context, listOf(key("sooner", "the chosen stroke was written sooner") { slider.shift(-1) }, key("later", "the chosen stroke was written later") { slider.shift(1) },
                key("take out", "take the chosen stroke out") { slider.takeOut() }, key("cut in two", "cut the chosen stretch in two") { slider.cutInTwo() }, key("join", "join it to the stretch before") { slider.join() })))
            if (!bench.alone) chosen.addView(Parts.keys(context, listOf<View>(Parts.words(context, "belongs to", 13f, quiet = true).apply { minHeight = Parts.px(context, 48f); gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(Parts.px(context, 12f), 0, 0, 0) }) +
                said.mapIndexed { i, c -> key(c.toString(), "belongs to letter ${i + 1}, $c", { i in r.owners(p) }) { slider.tie(p, i) }.exactly() }))
        }
        // only the letters that came out otherwise are drawn again
        val high = Ui.dp(context, 88f)
        fill(letters, said.indices.map { i ->
            val now = r.letter(i); val had = cards[i]
            if (had != null && had.first == now) had.second.also { (it as? Follows)?.follow() }
            else (if (now == null) Parts.words(context, "no ${said[i]}", 15f, quiet = true).apply { minHeight = Parts.px(context, 48f); setPadding(Parts.px(context, 12f), Parts.px(context, 12f), Parts.px(context, 12f), 0) }
                else ShapeCard(context, "letter ${i + 1}, ${said[i]}", listOf(now.first) + now.second, null, high, { chosenLetter(i) }, { slider.now.body(i)?.let { slider.pick(if (slider.picked == it) -1 else it) } }, said[i].toString())).also { cards[i] = now to it }
        })
    }
    private fun chosenLetter(i: Int) = slider.picked.let { it >= 0 && it == slider.now.body(i) }

    private fun keep() {
        val r: Recording = slider.now; val skip = bench.guessed intersect slider.unsure
        page.library.run({ page.library.keep(bench, r, skip) }, urgent = true) { x ->
            val k = x.getOrNull() ?: return@run if (x.isFailure) page.host.failed("That couldn't be kept.") else page.host.wrong("There is too little ink to keep.")
            val parts = listOfNotNull(k.changed.takeIf { it > 0 }?.let { "$it ${n(it)} changed with it" }, k.added.takeIf { it > 0 }?.let { "$it new ${n(it)}" }, k.gone.takeIf { it > 0 }?.let { "$it ${n(it)} taken out" })
            val left = skip.map { said[it] }.joinToString(" and "); val note = if (left.isEmpty()) "" else " Not $left: slide where it begins first."
            val digits = if (bench.word.text.length < 2 || WordLibrary.bare(bench.word.text) == bench.word.text && WordLibrary.isForm(bench.word.text)) "" else if (bench.word.text.any { it.isDigit() }) " Numbers are kept digit by digit, under letters."
                else if (bench.asWord && skip.isEmpty()) " The word is kept as ${WordLibrary.bare(bench.word.text)}, without its punctuation." else ""
            page.host.say("Kept" + (if (parts.isEmpty()) "." else ": ${parts.joinToString(", ")}.") + digits + note)
            done(true)
        }
    }
    private fun n(i: Int) = if (i == 1) "letter" else "letters"

    companion object {
        /** How the slider is used, in the words that stand beside it. */
        const val HOW = "Slide a red circle to where one letter ends; it clicks where you lifted the pen. Slide a stroke sideways to change when it was written, pull it up to an earlier letter to add it there, or down and out to remove it. Tap one for more."
    }
}

/**
 * Examples written by hand, for a letter or a word that is there already or for a new one: what
 * it says, and a place to write it, as often as you like. A letter is kept as it is written; of a
 * word (or of more than one letter) the letters are shown first ([look], with what it says and how many were kept before it).
 */
@SuppressLint("ViewConstructor")
class WriteDesk(private val page: HonePage, private val letter: Boolean, said: String, private var kept: Int, private val look: (Engine.Bench, String, Int) -> Unit, private val done: (String?) -> Unit) : LinearLayout(page.activity) {
    private val what = FieldRow(context, if (letter) "which letter it is" else "what it says", { said }, { null }).apply { setText(said); keeps = true; hint = if (letter) "a letter" else "a word"; setHintTextColor(Ui.theme.labels) }
    private val pad = Pad(context, page.settings, if (letter) 64f else 48f).also { it.width(Ui.dp(context, page.settings.strokeWidthDp) * 2) }
    private val count: TextView = Parts.words(context, "", 13f, quiet = true).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
    /** What [s] is kept under here, to go back to: a word without its punctuation. Null for what has gone elsewhere: a number is only its digits, and two letters are a word. */
    private fun under(s: String) = if (letter) s.takeUnless { WordLibrary.isSeveral(it) } else WordLibrary.bare(s).takeIf { WordLibrary.isForm(it) }
    private var last: String? = if (kept > 0) under(said) else null

    init {
        orientation = VERTICAL
        addView(Parts.words(context, if (said.isEmpty()) (if (letter) "a new letter" else "a new word") else "another $said", 28f, heavy = true))
        addView(what)
        addView(Parts.note(context, if (letter) "Write it with the pen: small letters between the two lines, tall ones above, tails below." else "Write it with the pen, as you always do. Then you see where each letter begins."))
        addView(pad.tall(if (letter) 256f else 224f))
        tell()
        addView(Parts.keys(context, listOf(if (letter) WordKey(context, "keep it", "keep this letter") { keep() } else WordKey(context, "look at it", "find the letters in it") { find() },
            WordKey(context, "take back", "take the last stroke back") { pad.back() }, WordKey(context, "clear", "clear what is written") { pad.clear() }, WordKey(context, "done", "done writing examples") { done(last) }, count)))
    }

    /** What it is and its ink, if both are there. */
    private fun ready(): String? {
        val s = what.text.toString().trim()
        if (s.isEmpty() || s.any { it.isWhitespace() }) { page.host.needs(Spot.of(what), if (s.isEmpty()) "Say what it is first." else "One word at a time."); return null }
        if (pad.strokes.isEmpty()) { page.host.needs(Spot.of(pad), "Write it with the pen first."); return null }
        what.finish(); return s
    }
    private fun again(s: String) { under(s)?.let { last = it }; kept++; pad.clear(); tell() }
    private fun tell() { count.text = if (kept == 0) "" else "$kept kept"; count.setPadding(Parts.px(context, 12f), Parts.px(context, 16f), 0, 0) }

    private fun keep() {
        val s = ready() ?: return; if (WordLibrary.isSeveral(s)) { page.host.say("More than one letter is a word: it goes under words."); return find() }
        val ink = pad.strokes; val base = pad.base.toDouble(); val high = pad.letter.toDouble()
        page.library.run({ page.library.keepLetter(ink, s, base, high) }, urgent = true) { r -> if (r.getOrDefault(false)) again(s) else page.host.failed("That couldn't be kept.") }
    }
    private fun find() {
        val s = ready() ?: return; val ink = pad.strokes; val was = kept
        page.library.run({ page.library.benchOf(ink, s) }, urgent = true) { r ->
            val b = r.getOrNull() ?: return@run page.host.wrong("The letters couldn't be found. Writing it larger helps.")
            if (isAttachedToWindow && kept == was) look(b, s, was)
        }
    }
}

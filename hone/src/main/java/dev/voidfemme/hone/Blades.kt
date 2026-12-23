package dev.voidfemme.hone

import android.content.ClipboardManager
import android.graphics.RectF
import android.view.View
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocWord

/** Which blade is out, where, and what is on it. */
class Blades(private val page: HonePage, private val blade: Blade, private val fingers: PageFingers, private val covered: () -> Boolean,
             private val type: () -> Unit, private val tick: () -> Unit, private val changed: () -> Unit) {
    private val c = page.activity
    private val text = TextKeys(page, changed)
    enum class Kind { WORDS, DRAWINGS, BOTH, CURSOR, REWRITE }

    /** The cursor was just put somewhere by a finger: its keys are wanted until writing goes on. */
    var cursorAsked = false
    /** Where the words being rewritten are, in the document's px. */
    private var rewriteAt = RectF()

    private val words: List<DocWord> get() = page.selectedItems().filterIsInstance<DocWord>()
    private val figures: List<DocFigure> get() = page.selectedItems().filterIsInstance<DocFigure>()
    private fun key(word: String, name: String = word, lit: () -> Boolean = { false }, act: () -> Unit) = BladeKey(word, view = { WordKey(c, word, name, lit) { act(); changed() } })
    private fun again(word: String, name: String, act: () -> Unit) = BladeKey(word, view = { RepeatKey(c, word, name, tick) { act(); changed() } })
    private fun keysOf(v: List<View>) = Parts.keys(c, v)

    /** Called whenever something may have changed: the right one comes out, or none. */
    fun update() {
        val kind = when {
            covered() || fingers.choosing -> null
            page.rewriting != null -> Kind.REWRITE
            page.selection.isNotEmpty() -> { val w = words.isNotEmpty(); val f = figures.isNotEmpty(); if (w && f) Kind.BOTH else if (w) Kind.WORDS else if (f) Kind.DRAWINGS else null }
            cursorAsked && page.cursor != null -> Kind.CURSOR
            else -> null
        }
        if (page.selection.isNotEmpty() || !page.hasCaret) cursorAsked = false
        if (kind == null) return blade.hide()
        blade.show(kind, page.selection, above = kind == Kind.CURSOR || kind == Kind.REWRITE) { when (kind) {
            Kind.WORDS, Kind.BOTH -> wordKeys()
            Kind.DRAWINGS -> drawingKeys()
            Kind.CURSOR -> cursorKeys()
            Kind.REWRITE -> rewriteKeys()
        } }
        moved()
    }

    /** The page moved: the blade goes with it, in the same frame. */
    fun moved() {
        when (blade.kind) {
            null -> if (cursorAsked && page.cursor != null) update()   // the cursor is laid out now
            Kind.CURSOR -> page.cursor?.let { c -> blade.at(RectF(c).apply { inset(0f, -Ui.dp(this@Blades.c, 12f)) }) }
            Kind.REWRITE -> blade.at(RectF(rewriteAt).apply { offset(0f, -page.scrolled) })
            else -> {
                val r = RectF()
                for (w in page.shownWords) if (w.key in page.selection) { if (r.isEmpty) r.set(w.box) else r.union(w.box) }
                if (r.isEmpty) return
                blade.at(r); rewriteAt = RectF(r).apply { offset(0f, page.scrolled) }
            }
        }
    }

    // ---------------------------------------------------------------- words

    private fun copy() = key("copy") { page.copySelection() }
    private fun cut() = key("cut") { page.copySelection(); page.deleteSelection() }
    private fun delete() = key("delete", "delete the selection") { page.deleteSelection() }

    private fun wordKeys(): List<BladeKey> = listOf(copy(), cut(), delete()) + text.marks().map { v -> BladeKey("", view = { v }) } + listOf(
        BladeKey("ink", part = { listOf(keysOf(text.inks())) }), BladeKey("mark", part = { listOf(keysOf(text.highlights())) }),
        BladeKey("word", part = ::word), BladeKey("more", part = ::more))

    private fun said(ws: List<DocWord>) = ws.joinToString(" ") { it.text?.text ?: "" }.trim()

    /** What the words were read as, and their ink. */
    private fun word(): List<View> {
        val ws = words; if (ws.isEmpty()) return emptyList()
        fun put(t: String) = page.correct(ws, t) { wrong -> if (wrong != null) page.host.say(wrong); changed() }
        val out = ArrayList<View>()
        out.add(Parts.note(c, "What it says. A space cuts a word in two.").apply { setPadding(0, Parts.px(c, 8f), 0, 0) })
        out.add(FieldRow(c, "what it says", { said(ws) }, { put(it); null }))
        val alts = if (ws.size == 1) page.alternates(ws[0]) else emptyList()
        out.add(keysOf(listOfNotNull(if (said(ws).isEmpty()) null else text.key("right", "that is right") { put(said(ws)) }) +
            alts.map { a -> WordKey(c, a, "it says: $a") { put(a) } }))
        out.add(keysOf(listOfNotNull(
            text.key("write again", "write it again by hand") { page.startRewrite(ws); changed() },
            if (ws.size > 1) text.key("join into one", "join into one word") { page.joinSelection(ws); changed() } else null,
            text.key("repair", "repair its letters") { page.repairSelection(false) },
            text.key("rebuild", "rebuild it from your letters") { page.repairSelection(true) },
            if (ws.any { it.repaired != null }) text.key("undo repair") { page.undoRepair(); changed() } else null)))
        val one = ws.singleOrNull()?.text?.text
        if (one != null) {
            val holder = keysOf(emptyList()); out.add(holder)
            fun tell() = page.library.run({ page.library.dictionaryState().first }) { r ->
                val on = r.getOrNull().orEmpty().any { it.equals(dev.voidfemme.hone.core.WordDictionary.norm(one), true) || it.equals(one, true) }
                holder.removeAllViews()
                holder.addView(WordKey(c, if (on) "take out of the word list" else "add to the word list") {
                    page.library.run({ page.library.setDictionaryWord(one, !on) }) { page.host.say(if (on) "“$one” is out of the word list." else "“$one” is in the word list."); if (blade.openPart == "word") blade.fill() } })
            }
            tell()
        }
        page.selectedTypedWords().takeIf { it.isNotEmpty() }?.let { typed ->
            out.add(Parts.note(c, "Set in")); out.add(keysOf(text.fonts("set in", { f -> typed.all { w -> (w.main.firstOrNull()?.tags?.get(dev.voidfemme.hone.core.Tags.FONT) ?: "hand") == f } }) { page.refont(typed, it) }))
        }
        return out
    }

    private fun size() = listOf(text.key("larger", "make it larger") { page.resize(page.selectedItems(), 1.15); changed() }, text.key("smaller", "make it smaller") { page.resize(page.selectedItems(), 1 / 1.15); changed() })
    private fun more(): List<View> {
        val first = { page.document.words.firstOrNull { it.id in page.target() }?.id }
        return listOf(
            keysOf(size() + text.key("select all") { page.selectAll(); changed() }),
            keysOf(text.rest() + text.paragraph()),
            keysOf(listOf(text.key("new paragraph here", "start a new paragraph here") { first()?.let { page.startParagraph(it) }; changed() },
                text.key("join the paragraph above", "join to the paragraph above") { first()?.let { page.joinParagraph(it) }; changed() })),
            keysOf(HonePage.WRAPS.map { (a, b) -> text.key("$a $b", "wrap in $a $b") { page.wrapSelection(words, a, b) } } + text.key("unwrap", "take the brackets off") { page.unwrapSelection(words); changed() }))
    }

    // ---------------------------------------------------------------- drawings

    private fun drawingKeys(): List<BladeKey> = listOf(copy(), cut(), delete(), BladeKey("more", part = { listOf(keysOf(size() + text.key("select all") { page.selectAll(); changed() })) }))

    // ---------------------------------------------------------------- the cursor

    private fun lineY() = page.cursor?.centerY() ?: 0f
    private fun cursorKeys(): List<BladeKey> = listOf(
        again("back", "cursor back") { page.nudgeCaret(-1) }, again("on", "cursor on") { page.nudgeCaret(1) },
        again("delete back", "delete behind the cursor") { page.deleteAtCaret(true) }, again("delete on", "delete ahead of the cursor") { page.deleteAtCaret(false) },
        key("return") { page.paragraphBreak() },
        key("type", "type with the keyboard") { type() },
        key("paste") { paste() },
        BladeKey("lines", part = { listOf(Parts.note(c, "Empty lines round this one").apply { setPadding(0, Parts.px(c, 8f), 0, 0) },
            keysOf(listOf(text.key("add above", "add an empty line above") { page.emptyLineAt(lineY(), false); changed() }, text.key("add below", "add an empty line below") { page.emptyLineAt(lineY(), true); changed() },
                text.key("take away above", "take away the empty line above") { page.removeEmptyLineAt(lineY(), false); changed() }, text.key("take away below", "take away the empty line below") { page.removeEmptyLineAt(lineY(), true); changed() }))) }),
        key("select all") { page.selectAll() })

    /** Copied ink, or, when there is none, text copied from anywhere. */
    fun paste() {
        if (page.canPaste) return page.pasteInk()
        val said = c.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString().orEmpty()
        if (said.isBlank()) page.host.say("Nothing has been copied.") else page.enqueueTyped(said)
    }

    // ---------------------------------------------------------------- writing it again

    private fun rewriteKeys() = listOf(key("done", "done writing it again") { page.finishRewrite() }, key("leave it as it was") { page.cancelRewrite() })
}

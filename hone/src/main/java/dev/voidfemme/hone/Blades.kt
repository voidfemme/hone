package dev.voidfemme.hone

import android.content.ClipboardManager
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import dev.voidfemme.hone.core.apparatus.Calipers
import dev.voidfemme.hone.core.DocFigure
import dev.voidfemme.hone.core.DocWord
import dev.voidfemme.hone.core.Examples
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.frameOf
import dev.voidfemme.hone.core.apparatus.LengthUnit
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.layerOf
import dev.voidfemme.hone.core.layers

/** Which blade is out, where, and what is on it. */
class Blades(private val page: HonePage, private val blade: Blade, private val fingers: PageFingers, private val covered: () -> Boolean,
             private val type: () -> Unit, private val tick: () -> Unit, private val look: (Boolean, String) -> Unit, private val changed: () -> Unit) {
    private val c = page.activity
    private val text = TextKeys(page, changed)
    private val tables = TableKeys(page, changed)
    private val machine = MachineKeys(page, tick, { askedNoMore() }, changed)
    private val gather = GatherKeys(page, changed)
    private fun link() = LinkKeys(page, page.selectedItems().mapTo(LinkedHashSet()) { it.id }) { blade.open(null); changed() }.views()
    enum class Kind { WORDS, TODO, DRAWINGS, BOTH, CURSOR, CELL, REWRITE, WIDTH, SPEED, MACHINE, SHELF, LINES, CONTROL, GATHER, READ, KEPT, SEVERAL, FRAMES }

    /** Something is to be typed for the instrument: the calipers' width, or a pivot's speed. */
    private var asked: Kind? = null
    private var pivot: ChainPivot? = null
    fun askWidth() { asked = Kind.WIDTH; ask() }
    fun askSpeed(p: ChainPivot) { asked = Kind.SPEED; pivot = p; ask() }
    /** The keys of a folded chain on the page, or (null) of the ones on the rail. */
    fun askMachine(p: ChainPivot?) { if (asked == Kind.MACHINE && pivot !== p) blade.hide(); asked = if (p == null) Kind.SHELF else Kind.MACHINE; pivot = p; update() }
    private fun ask() {
        update()
        // ready to type at once
        field?.let { f -> f.post { f.requestFocus(); f.selectAll(); c.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(f, 0) } }
    }
    /** Nothing more is to be typed. */
    fun askedNoMore() { asked = null; pivot = null; field = null }

    /** The cursor was tapped or held: its keys are wanted, until it is tapped again, put somewhere else, or writing goes on. */
    var cursorAsked = false
    val cursorOut get() = cursorAsked && page.cursor != null
    fun cursorTapped() { cursorAsked = !cursorAsked; changed() }
    fun cursorLeft() { if (cursorAsked) { cursorAsked = false; changed() } }
    /** The cross: what the blade is out for is let go, and nothing is done to it. */
    fun putAway() {
        when (blade.kind) {
            null -> return
            Kind.REWRITE -> page.cancelRewrite()
            Kind.WIDTH, Kind.SPEED, Kind.MACHINE, Kind.SHELF -> askedNoMore()
            Kind.LINES -> page.endTableEdit()
            Kind.CONTROL -> page.selectedControl = null
            Kind.GATHER -> page.openGather = null
            Kind.FRAMES -> page.closeFrames()
            Kind.READ, Kind.KEPT -> page.readKey = null
            Kind.CURSOR, Kind.CELL -> cursorAsked = false
            else -> page.selection = emptySet()
        }
        changed()
    }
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
            asked == Kind.WIDTH && page.caliperWidth().isEmpty() || (asked == Kind.SPEED || asked == Kind.MACHINE) && page.pivots.chain.pivots.none { it === pivot } || asked == Kind.MACHINE && pivot?.machine == null || asked == Kind.SHELF && !page.trials.shelfShown -> { askedNoMore(); null }
            asked != null -> asked
            page.frames != null -> Kind.FRAMES
            page.tableEdit != null || page.tableAdding != null -> Kind.LINES
            page.selectedControl != null -> Kind.CONTROL
            page.openGather != null && page.selection.isEmpty() && page.gatherList() != null -> Kind.GATHER
            page.readKey != null -> if (page.readKept() != null) Kind.KEPT else Kind.READ
            page.selection.isNotEmpty() -> { val w = words.isNotEmpty(); val f = figures.isNotEmpty(); if (w && page.gatherOffers().isNotEmpty()) Kind.TODO else if (w && f) Kind.BOTH else if (w) Kind.WORDS else if (figures.size > 1) Kind.SEVERAL else if (f) Kind.DRAWINGS else null }
            cursorAsked && page.cursor != null -> if (page.caretTable() != null) Kind.CELL else Kind.CURSOR
            else -> null
        }
        if (page.selection.isNotEmpty() || !page.hasCaret) cursorAsked = false
        if (kind == null) return blade.hide()
        if (kind == Kind.GATHER && gather.turned()) blade.hide()   // a list of another kind has other keys
        blade.show(kind, if (kind == asked) pivot else if (kind == Kind.CONTROL) page.selectedControl else if (kind == Kind.GATHER) page.openGather else if (kind == Kind.FRAMES) page.frames else if (kind == Kind.READ || kind == Kind.KEPT) page.readKey else page.selection, above = kind in setOf(Kind.CURSOR, Kind.CELL, Kind.REWRITE, Kind.WIDTH, Kind.SPEED)) { when (kind) {
            Kind.WORDS, Kind.BOTH, Kind.TODO -> wordKeys()
            Kind.DRAWINGS -> drawingKeys()
            Kind.SEVERAL -> listOf(joinKey()) + drawingKeys().filter { it.word != "motion" }   // what moves is said for each by itself
            Kind.CURSOR -> cursorKeys()
            Kind.CELL -> listOf(BladeKey("table", part = tables::part)) + cursorKeys()
            Kind.LINES -> tables.lineKeys()
            Kind.CONTROL -> ControlKeys(page, changed).keys()
            Kind.GATHER -> gather.keys()
            Kind.FRAMES -> FrameKeys(page, changed).keys()
            Kind.REWRITE -> rewriteKeys()
            Kind.READ, Kind.KEPT -> ReadKeys(page, changed).keys()
            Kind.WIDTH -> widthKeys()
            Kind.SPEED -> speedKeys()
            Kind.MACHINE -> pivot?.let { machine.placed(it) }.orEmpty()
            Kind.SHELF -> machine.shelf()
        } }
        moved()
    }

    /** The page moved: the blade goes with it, in the same frame. */
    fun moved() {
        when (blade.kind) {
            null -> if (cursorAsked && page.cursor != null) update()   // the cursor is laid out now
            Kind.LINES -> (page.tableEdit?.let { page.candidateRect(it) } ?: page.tableAdding?.let { page.tableRect(it) })?.let { blade.at(it) }
            Kind.CONTROL -> page.selectedControl?.let { page.controlRect(it) }?.let { blade.at(it) }
            Kind.GATHER -> page.gatherList()?.let { l -> val keys = l.words.mapTo(HashSet()) { it.group.key }; page.shownWords.filter { it.key in keys }.map { it.box }.takeIf { it.isNotEmpty() }?.let { bs -> blade.at(RectF(bs[0]).apply { bs.forEach { union(it) } }) } }
            // room beside the drawing for what its other frames reach
            Kind.FRAMES -> page.framesRect()?.let { blade.at(it.apply { inset(0f, -Ui.dp(this@Blades.c, 48f)) }) }
            Kind.READ, Kind.KEPT -> page.read()?.let { r -> blade.at(readBox(page, r.locus).apply { if (r.key.endsWith("legs")) inset(0f, -Ui.dp(this@Blades.c, 64f)) }) }
            Kind.CURSOR, Kind.CELL -> (page.looseCaret()?.apply { top -= Ui.dp(this@Blades.c, 10f); bottom += Ui.dp(this@Blades.c, 24f) } ?: page.cursor)?.let { c -> blade.at(RectF(c).apply { inset(0f, -Ui.dp(this@Blades.c, 12f)) }) }
            Kind.SHELF -> page.shelfRect()?.let { blade.at(RectF(0f, it.top - page.surface.top, 1f, it.bottom - page.surface.top)) }
            Kind.WIDTH, Kind.SPEED, Kind.MACHINE -> {
                val a = page.active; val d = c.resources.displayMetrics.density
                val on = if (asked == Kind.WIDTH) a.engine.currentPose().let { listOf(a.engine.readingSpot(it, 30f, 8f)?.at ?: it.pivot) }
                    else pivot?.let { p -> page.pivots.chain.let { listOf(it.numberAt(p), p.centre.value, it.tip(p)) } + (if (asked == Kind.MACHINE) page.trials.machines.reach(p) else emptyList()) } ?: return
                val r = Ui.dp(c, 20f)
                blade.at(RectF(on.minOf { it.x } * d - r, on.minOf { it.y } * d - r, on.maxOf { it.x } * d + r, on.maxOf { it.y } * d + r).apply { offset(-page.surface.left.toFloat(), -page.surface.top.toFloat()) })
            }
            Kind.REWRITE -> blade.at(RectF(rewriteAt).apply { offset(-page.scrolledAcross, -page.scrolled) })
            else -> {
                val r = RectF()
                for (w in page.shownWords) if (w.key in page.selection) { if (r.isEmpty) r.set(w.box) else r.union(w.box) }
                if (r.isEmpty) return
                // room for a drawing's two handles
                if (blade.kind == Kind.DRAWINGS || blade.kind == Kind.SEVERAL) r.inset(0f, -Ui.dp(c, 44f))
                // and for the ends of what is selected, which hang above and below it
                else if (page.looseEnds() != null) r.inset(0f, -Ui.dp(c, 26f))
                blade.at(r); rewriteAt = RectF(r).apply { offset(page.scrolledAcross, page.scrolled) }
            }
        }
    }

    // ---------------------------------------------------------------- words

    private fun copy() = key("copy") { page.copySelection() }
    private fun cut() = key("cut") { page.copySelection(); page.deleteSelection() }
    private fun delete() = key("delete", "delete the selection") { page.deleteSelection() }

    private fun wordKeys(): List<BladeKey> = (if (page.gatherOffers().isNotEmpty()) listOf(BladeKey("gather", part = gather::make)) else emptyList()) + listOf(copy(), cut(), delete()) + text.shortMarks().map { v -> BladeKey("", view = { v }) } + listOf(
        BladeKey("ink", part = { listOf(keysOf(text.inks())) }), BladeKey("mark", part = { listOf(keysOf(text.highlights())) }),
        BladeKey("link", part = ::link), BladeKey("word", part = ::word), BladeKey("forms", part = ::forms), BladeKey("more", part = ::more))

    private fun said(ws: List<DocWord>) = ws.joinToString(" ") { it.text?.text ?: "" }.trim()

    /** What the words were read as, and their ink. */
    private fun word(): List<View> {
        val ws = words; if (ws.isEmpty()) return emptyList()
        fun put(t: String) = page.correct(ws, t) { wrong -> if (wrong != null) page.host.wrong(wrong); changed() }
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
        // an emoji is only ever yours to define: its drawing is kept when you say so here
        val signs = ws.filter { it.text?.text?.trim()?.let(dev.voidfemme.hone.core.Emoji::isEmoji) == true }
        if (signs.isNotEmpty() && signs.size == ws.size) {
            val holder = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }; out.add(holder)
            val names = signs.map { it.text!!.text!!.trim() }.distinct()
            page.library.run({ names.map { it to page.library.emojiKept(it) } }) { r ->
                val had = r.getOrNull().orEmpty()
                holder.removeAllViews()
                holder.addView(Parts.note(c, if (had.any { it.second > 0 }) "Yours so far: " + had.joinToString(", ") { (t, n) -> "$t $n" } + "."
                    else "Keep it, and Hone knows this drawing as ${names.joinToString(" ")} from now on."))
                holder.addView(keysOf(listOf(text.key("keep as emoji", "keep this drawing as ${names.joinToString(" ")}") { page.keepEmoji(signs) { changed(); if (blade.openPart == "word") blade.fill() } })))
            }
        }
        val one = ws.singleOrNull()?.text?.text?.takeIf { signs.isEmpty() }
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

    /** Your other writings of the words, and of their letters: a few to see here, and keys to all of them. */
    private fun forms(): List<View> {
        val said = words.mapNotNull { it.text?.text?.trim()?.takeIf { t -> t.isNotEmpty() } }.distinct()
        if (said.isEmpty()) return listOf(Parts.note(c, "It hasn't been read yet. Say what it is under word.").apply { setPadding(0, Parts.px(c, 8f), 0, 0) })
        val into = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }; val e = page.library
        e.run({
            val names = e.wordList().map { it.first }
            val found = said.take(MOST).map { w -> w to Examples.wordsLike(names, w).map { it to e.wordSamplesOf(it) } }
            val stats = e.libraryStats(); found to Examples.lettersIn(stats.keys, said.joinToString("")).map { it to stats.getValue(it) }
        }, urgent = true) { r ->
            val (found, letters) = r.getOrNull() ?: return@run page.host.failed("Couldn't read the examples collected.")
            fun head(t: String) = into.addView(Parts.words(c, t, 15f, heavy = true).apply { setPadding(0, Parts.px(c, 8f), 0, 0) })
            head("word-forms")
            val have = found.flatMap { it.second }.distinctBy { it.first }
            if (said.size == 1) have.firstOrNull()?.let { (w, ss) -> into.addView(keysOf(ss.takeLast(6).reversed().mapIndexed { i, s -> ShapeCard(c, "example ${i + 1} of $w", s.strokes, null, Ui.dp(c, 64f), { false }, { look(false, w) }) })) }
            if (have.isNotEmpty()) into.addView(keysOf(have.map { (w, ss) -> WordKey(c, "$w ${ss.size}", "word-forms: $w, ${ss.size}") { look(false, w) }.exactly() }))
            found.filter { it.second.isEmpty() }.takeIf { it.isNotEmpty() }?.let { l -> into.addView(Parts.note(c, "None yet of " + l.joinToString(", ") { "“${it.first}”" } + ".")) }
            head("letter-forms")
            into.addView(if (letters.isEmpty()) Parts.note(c, "None yet.") else keysOf(letters.map { (l, n) -> WordKey(c, "$l $n", "letter-forms: $l, $n") { look(true, l) }.exactly() }))
        }
        return listOf(into)
    }

    private fun size() = listOf(text.key("larger", "make it larger") { page.resize(page.selectedItems(), 1.15); changed() }, text.key("smaller", "make it smaller") { page.resize(page.selectedItems(), 1 / 1.15); changed() })
    private fun more(): List<View> {
        val first = { page.document.words.firstOrNull { it.id in page.target() }?.id }
        return listOf(
            keysOf(size() + text.key("select all") { page.selectAll(); changed() }),
            keysOf(text.rest() + text.paragraph()),
            if (page.document.meta.page == null) keysOf(emptyList()) else keysOf(listOf(
                text.key("the whole box", "select the whole box of text") { first()?.let { page.document.frameOf(it) }?.let { page.selectFrame(it.id) }; changed() },
                text.key("box wider") { first()?.let { page.widenFrame(it, 2.0) }; changed() }, text.key("box narrower") { first()?.let { page.widenFrame(it, -2.0) }; changed() },
                text.key("margin to margin", "box from margin to margin") { first()?.let { page.frameToMargins(it) }; changed() })),
            keysOf(listOf(text.key("new paragraph here", "start a new paragraph here") { first()?.let { page.startParagraph(it) }; changed() },
                text.key("join the paragraph above", "join to the paragraph above") { first()?.let { page.joinParagraph(it) }; changed() })),
            keysOf(HonePage.WRAPS.map { (a, b) -> text.key("$a $b", "wrap in $a $b") { page.wrapSelection(words, a, b) } } + text.key("unwrap", "take the brackets off") { page.unwrapSelection(words); changed() }))
    }

    // ---------------------------------------------------------------- drawings

    private fun joinKey() = key("join", "join them") { page.joinDrawings(figures) }
    private fun drawingKeys(): List<BladeKey> = (if (page.settings.tries(Trial.INK)) listOf(key("make pivots", "make pivots that draw this") { if (!page.trials.machines.ofInk(page.selectedLines())) page.host.needs(Spot.SELECT, "Select one line whose ends meet, such as a loop or an outline.") }) else emptyList()) + listOf(copy(), cut(), delete(),
        BladeKey("colour", part = ::colour), BladeKey("turn", part = ::turn), BladeKey("place", part = ::place), BladeKey("layer", part = ::layer), BladeKey("link", part = ::link),
        BladeKey("motion", part = ::motion),
        BladeKey("more", part = { listOf(keysOf(size() + text.key("select all") { page.selectAll(); changed() }),
            keysOf(listOf(text.key("join into one", "join the drawings into one") { if (figures.size < 2) page.host.needs(Spot.SELECT, "Select two or more drawings to join them.") else page.joinDrawings(figures); changed() },
                text.key("split", "split into its drawings") { figures.singleOrNull()?.let { page.splitDrawing(it) } ?: page.host.needs(Spot.SELECT, "Select one drawing to split it."); changed() }))) }))

    /** What makes a drawing move: frames of its own that a flick plays, or something that it follows. */
    private fun motion(): List<View> = listOfNotNull(
        if (figures.size != 1 || figures[0].imageFile != null) null else keysOf(listOf(text.key("frames", "its frames") { figures.singleOrNull()?.let { page.openFrames(it) }; changed() })),
        if (figures.size != 1 || figures[0].imageFile != null) null else Parts.note(c, "Draw it again and again, a little further each time. A flick plays it."),
        FollowPart(page, { figures }, changed))

    private fun inkOf(f: DocFigure): Set<Int?> = dev.voidfemme.hone.core.Fills.recoloured(f).mapTo(HashSet()) { it.tags[Tags.INK]?.toIntOrNull() }
    /** The compass is out, for a colour that isn't among the keys. It stays out from one drawing to the next. */
    private var picking = false
    private fun colour(): List<View> {
        fun lit(v: Int?) = figures.isNotEmpty() && figures.all { inkOf(it) == setOf(v) }
        val get = { figures.firstOrNull()?.let { inkOf(it).firstOrNull() } ?: Ui.theme.doodleInk }
        val set = { v: Int -> page.colourFigures(figures, HexColor.withAlpha(v, 0xff)); changed() }
        var picker: ColourPicker? = null
        val another = ColourKey(c, "another", "pick another colour", { picker?.now ?: get() }, { picking }) { picking = !picking; blade.fill(); changed() }
        val field = ColourField(page, "another", { picker?.now ?: get() }) { set(it); picker?.follow() }
        if (picking) picker = ColourPicker(page, get, set, field = field) { another.invalidate(); field.follow() }.apply { onOut = { page.pickingColour = it } }
        return listOfNotNull(keysOf(HonePage.INKS.map { (v, name) -> InkKey(c, name.lowercase(), "drawing: ${name.lowercase()}", { v ?: Ui.theme.doodleInk }, { lit(v) }) { page.colourFigures(figures, v); changed() } } + another), picker)
    }

    /** Turning and sizing by keys and by figures; the two handles on the drawing do the same by hand. */
    private fun turn(): List<View> {
        if (figures.size != 1) return listOf(Parts.note(c, "Select one drawing to turn it."))
        fun by(a: Double) { figures.singleOrNull()?.let { page.rotateFigure(it, a) }; changed() }
        fun typed(name: String, get: () -> String, set: (Double) -> String?) = LinearLayout(c).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(Parts.words(c, name.shown()), LinearLayout.LayoutParams(0, -2, 1f))
            addView(FieldRow(c, name, get, { v -> val n = v.trimEnd('%', '°', ' ').toDoubleOrNull(); (if (n == null) "a number" else set(n)).also { if (it != null) page.host.say("That wants $it.") } }, numbers = true), LinearLayout.LayoutParams(Parts.px(c, 88f), -2))
        }
        return listOf(
            keysOf(listOf(text.key("quarter left", "turn a quarter left") { by(-90.0) }, text.key("quarter right", "turn a quarter right") { by(90.0) },
                text.key("15° left", "turn 15 degrees left") { by(-15.0) }, text.key("15° right", "turn 15 degrees right") { by(15.0) })),
            typed("turn by, degrees", { "0" }) { by(it); null },
            typed("size, percent", { figures.firstOrNull()?.let { Math.round(it.scale * 100).toString() } ?: "" }) { n ->
                if (n !in 2.0..5000.0) "a number from 2 to 5000" else { figures.singleOrNull()?.let { page.growFigure(it, n / 100 / it.scale) }; changed(); null } })
    }

    private fun boxes() = figures.mapNotNull { page.document.boxOf(it.id) }
    private fun place(): List<View> {
        val held = { page.document.let { d -> figures.mapNotNull { f -> d.boxOf(f.id)?.id } } }
        return listOf(
            keysOf(listOf(text.key("to the front", "in front of the others") { page.toFront(held()); changed() }, text.key("to the back", "behind the others") { page.toBack(held()); changed() })),
            keysOf(listOf(text.key("stays where it is", lit = { figures.isNotEmpty() && figures.all { page.document.boxOf(it.id) != null } }) { inLine(false) },
                text.key("in the line of text", lit = { figures.isNotEmpty() && figures.all { page.document.boxOf(it.id) == null } }) { inLine(true) })),
            SwitchRow(c, "text goes round it", "off: the text runs under it", { boxes().let { b -> b.isNotEmpty() && b.all { it.wrapText } } }) { on ->
                if (boxes().isEmpty()) page.host.end("A drawing in the line of text has the text round it already.") else boxes().forEach { page.wrapText(it, on) }; changed() })
    }
    /** What is selected stays selected, wherever it goes. */
    private fun inLine(on: Boolean) { val keep = page.selection; figures.forEach { page.inLine(it, on) }; page.selection = keep; changed() }

    private fun layer(): List<View> {
        val d = page.document
        return listOf(Parts.note(c, "Move it to").apply { setPadding(0, Parts.px(c, 8f), 0, 0) }, keysOf(d.layers.reversed().map { l ->
            text.key(l.name, "to layer: ${l.name}", { figures.isNotEmpty() && figures.all { page.document.layerOf(it.id) == l.id } }) { val keep = page.selection; page.moveSelectionToLayer(figures, l.id); page.selection = keep; changed() } }))
    }

    // ---------------------------------------------------------------- the instrument's figures

    private var field: FieldRow? = null
    private fun typed(name: String, get: () -> String, set: (String) -> String?) = BladeKey("", view = {
        FieldRow(c, name, get, { v -> set(v).also { if (it != null) page.host.say(it) } }).also { it.minWidth = Parts.px(c, 104f); it.setPadding(Parts.px(c, 12f), 0, 0, 0); field = it } })
    private fun widthKeys(): List<BladeKey> = listOf(typed("calipers' width", { page.caliperWidth() }, ::setWidth)) +
        LengthUnit.entries.map { u -> val n = u.label; key(n, "read in $n", { page.caliperUnit == u }) { page.caliperUnit = u } }
    private fun setWidth(v: String) = if (page.setCaliperWidth(v)) null else "A width is a number, with px, mm, cm or in after it."

    private fun speedKeys(): List<BladeKey> {
        fun put(v: String) = pivot?.let { if (page.setSpeed(it, v)) null else "A speed is a number or a fraction from 1/100 to 100, with a minus to turn the other way." }
        return listOf(typed("this pivot's speed", { pivot?.let { (if (it.reverse) "-" else "+") + it.speed.label }.orEmpty() }, ::put)) +
            listOf("1", "2", "3", "1/2", "2/3").map { v -> key(v, "speed $v") { put(v) } } + key("other way", "turn the other way") { pivot?.let { put((if (it.reverse) "+" else "-") + it.speed.label) } }
    }

    // ---------------------------------------------------------------- the cursor

    private fun lineY() = page.cursor?.centerY() ?: 0f
    private fun cursorKeys(): List<BladeKey> = listOf(
        again("left", "cursor left") { page.nudgeCaret(-1) }, again("right", "cursor right") { page.nudgeCaret(1) },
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
        if (said.isBlank()) page.host.end("Nothing has been copied.") else page.enqueueTyped(said)
    }

    // ---------------------------------------------------------------- writing it again

    private fun rewriteKeys() = listOf(key("done", "done writing it again") { page.finishRewrite() }, key("leave it as it was") { page.cancelRewrite() })

    /** So many different words are looked up at once, at most. */
    private companion object { const val MOST = 12 }
}

package dev.voidfemme.hone.core

/*
 * How far a to-do is. A box that has others under it (set in further) follows them, the way it does in
 * vimwiki, so a list means the same on the tablet and in a wiki.
 */

/** A to-do box's state, and the [sign] vimwiki has for it between "[" and "]". */
enum class BoxState(val sign: Char) {
    OPEN(' '), SOME('.'), HALF('o'), MOST('O'), DONE('X'),
    /** It won't be done. */
    DROPPED('-');

    /** Nothing more to do about it. */
    val closed get() = this == DONE || this == DROPPED
    /** How much of it is done, in hundredths; one that won't be done counts as done. */
    internal val rate get() = when (this) { OPEN -> 0; SOME -> 25; HALF -> 50; MOST -> 75; DONE, DROPPED -> 100 }

    companion object {
        fun at(rate: Int) = when { rate <= 0 -> OPEN; rate >= 100 -> DONE; rate <= 33 -> SOME; rate <= 66 -> HALF; else -> MOST }
        /** What the sign [c] means, however it was written; null when it isn't one. */
        fun of(c: Char): BoxState? = when (c) {
            ' ' -> OPEN
            '.' -> SOME
            'o', 'о' -> HALF
            'O', 'О' -> MOST
            '-', '–', '—' -> DROPPED
            else -> DONE.takeIf { Lists.ticked(c.toString()) }
        }

        /** The state of the box [w], whose marker reads as [text]: what was last set by hand, or else what is written in it. */
        fun of(w: DocWord, text: String): BoxState = w.box ?: when (w.checked) {
            true -> DONE
            false -> OPEN
            null -> if (Lists.ticked(text)) DONE else written.find(text)?.groupValues?.get(1)?.singleOrNull()?.let { of(it) } ?: OPEN
        }
        private val written = Regex("\\[\\s*(\\S)\\s*]$")
    }
}

/** This box set to [s]. */
fun DocWord.boxed(s: BoxState): DocWord = copy(checked = s == BoxState.DONE, box = s.takeIf { it != BoxState.DONE && it != BoxState.OPEN })

/** The to-dos that start a line and what is under which: a line belongs to the nearest one above it that is set in less. */
private class BoxTree(d: Doc) {
    class Node(val id: Long, val state: BoxState, val parent: Int)
    val at = LinkedHashMap<Int, Node>()
    private val under = HashMap<Int, ArrayList<Int>>()
    val state = HashMap<Int, BoxState>()

    init {
        val open = ArrayList<Int>()   // the lines that what comes next may be under
        d.paragraphs.forEachIndexed { i, p ->
            while (open.isNotEmpty() && d.paragraphs[open.last()].indent >= p.indent) open.removeAt(open.lastIndex)
            Lists.todo(p.items)?.let { (n, w) ->
                val parent = open.lastOrNull() ?: -1
                at[i] = Node(w.id, BoxState.of(w, Lists.todoText(p.items, n)), parent)
                if (parent >= 0) under.getOrPut(parent) { ArrayList() }.add(i)
            }
            open.add(i)
        }
        for ((i, n) in at) state[i] = n.state
    }

    fun children(i: Int): List<Int> = under[i].orEmpty()

    /** Line [i] and all under it. With [keep], one that is done or dropped already stays as it is. */
    fun set(i: Int, s: BoxState, keep: Boolean = false) {
        if (!(keep && s.closed && state.getValue(i).closed)) state[i] = s
        val kids = children(i)
        if (kids.isEmpty()) return
        val done = kids.all { state[it] == BoxState.DONE }; val dropped = kids.all { state[it] == BoxState.DROPPED }
        if (s == BoxState.DONE && done || s == BoxState.DROPPED && dropped) return
        val turn = s == BoxState.DROPPED && done || s == BoxState.DONE && dropped
        for (k in kids) set(k, s, keep = !turn)
    }

    /** The one [i] is under, and the ones that is under, as their own say now. */
    fun up(i: Int) {
        val p = at[i]?.parent ?: return
        if (p !in at) return
        val kids = children(p).map { state.getValue(it) }
        state[p] = if (kids.all { it == BoxState.DROPPED }) BoxState.DROPPED else BoxState.at(kids.sumOf { it.rate } / kids.size)
        up(p)
    }
}

/**
 * The to-do whose box is [box] set to [to], with everything under it, and the ones above it as theirs say now.
 * One in the middle of a line gets a line of its own, as its box is drawn on one.
 */
fun Doc.withBox(box: Long, to: BoxState): Doc {
    val t = everyTodo().firstOrNull { it.box.id == box } ?: return this
    var d = this
    val at = d.position(t.marker.first().id)
        ?: return d.update(box) { (it as DocWord).boxed(to) }
    d = d.breakBefore(t.marker.first().id)
    val p = d.position(t.marker.first().id)!!.first
    val apart = d.copy(paragraphs = listOf(d.paragraphs[p])).splitLists().paragraphs
    if (apart.size > 1) d = d.copy(paragraphs = d.paragraphs.subList(0, p) + apart + d.paragraphs.subList(p + 1, d.paragraphs.size))
    val tree = BoxTree(d)
    val i = tree.at.entries.firstOrNull { it.value.id == box }?.key ?: return d.update(box) { (it as DocWord).boxed(to) }
    tree.set(i, to); tree.up(i)
    return d.withBoxes(tree.at.entries.filter { (k, n) -> k == i || tree.state[k] != n.state }.associate { (k, n) -> n.id to tree.state.getValue(k) })
}

/** Each of these boxes set as it says, and nothing else: for putting back what [withBox] changed. */
fun Doc.withBoxes(states: Map<Long, BoxState>): Doc = states.entries.fold(this) { d, (id, s) -> d.update(id) { (it as? DocWord)?.boxed(s) ?: it } }

/** The boxes that are not as they were in [before], as they were there. */
fun Doc.boxesChanged(before: Doc): Map<Long, BoxState> {
    val now = everyTodo().associate { it.box.id to it.state }
    return before.everyTodo().filter { t -> now[t.box.id].let { it != null && it != t.state } }.associate { it.box.id to it.state }
}

package dev.voidfemme.hone.core

import kotlin.math.abs

/**
 * Where each document lies on the map. A place once given is kept, so a document is always in the
 * same direction from its neighbours; only new ones are placed: to the right of what links to
 * them, or to the left of what they link to. Those with no links lie in rows under the rest.
 */
object MapPlaces {
    data class Cell(val col: Int, val row: Int)

    private const val LOOSE_COLUMNS = 6

    /** Every one of [ids] with its place: the [kept] ones where they are, the others given one. [links]: what each leads to. */
    fun place(ids: List<String>, links: Map<String, List<String>>, kept: Map<String, Cell>, root: String?): Map<String, Cell> {
        val all = ids.toHashSet()
        val at = LinkedHashMap<String, Cell>(); val taken = HashSet<Cell>()
        fun put(id: String, c: Cell) { at[id] = c; taken.add(c) }
        for (id in ids) kept[id]?.let { put(id, if (it in taken) free(it, taken, 1) else it) }
        val out = links.filterKeys { it in all }.mapValues { (id, l) -> l.filter { it in all && it != id }.distinct() }
        val into = HashMap<String, MutableList<String>>()
        for (id in ids) out[id]?.forEach { into.getOrPut(it) { ArrayList() }.add(id) }

        /** From those placed already, outward along the links. */
        fun spread(from: List<String>) {
            val queue = ArrayDeque(from)
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst(); val c = at.getValue(id)
                for (t in out[id].orEmpty()) if (t !in at) { put(t, free(Cell(c.col + 1, c.row), taken, 1)); queue.add(t) }
                for (s in into[id].orEmpty()) if (s !in at) { put(s, free(Cell(c.col - 1, c.row), taken, -1)); queue.add(s) }
            }
        }
        if (root != null && root in all && root !in at) put(root, free(Cell(0, 0), taken, 1))
        spread(at.keys.toList())
        fun linked(id: String) = !out[id].isNullOrEmpty() || !into[id].isNullOrEmpty()
        for (id in ids) if (id !in at && linked(id)) { put(id, free(Cell(0, (taken.maxOfOrNull { it.row } ?: -2) + 2), taken, 1)); spread(listOf(id)) }
        val loose = ids.filter { it !in at }
        if (loose.isNotEmpty()) {
            val base = (at.filterKeys { linked(it) || it == root }.values.maxOfOrNull { it.row } ?: -2) + 2
            var i = 0
            for (id in loose) {
                while (Cell(i % LOOSE_COLUMNS, base + i / LOOSE_COLUMNS) in taken) i++
                put(id, Cell(i % LOOSE_COLUMNS, base + i / LOOSE_COLUMNS))
            }
        }
        return at
    }

    /** The free place nearest [near]: in its column first, then the next ones toward [side]. */
    fun free(near: Cell, taken: Set<Cell>, side: Int): Cell {
        for (c in 0..Int.MAX_VALUE) for (r in 0..4) for (row in if (r == 0) intArrayOf(0) else intArrayOf(r, -r)) {
            val cell = Cell(near.col + side * c, near.row + row)
            if (cell !in taken) return cell
        }
        error("unreachable")
    }

    /** Where [id] goes when it is put at [to]: there, or beside what is there already. */
    fun moved(at: Map<String, Cell>, id: String, to: Cell): Map<String, Cell> {
        val others = at.filterKeys { it != id }.values.toHashSet()
        val best = if (to !in others) to else (-3..3).flatMap { x -> (-3..3).map { y -> Cell(to.col + x, to.row + y) } }
            .filter { it !in others }.minByOrNull { abs(it.col - to.col) + abs(it.row - to.row) } ?: free(to, others, 1)
        return at + (id to best)
    }

    fun encode(at: Map<String, Cell>): String = at.entries.joinToString("") { (id, c) -> "$id\t${c.col}\t${c.row}\n" }
    fun decode(text: String): Map<String, Cell> = text.lines().mapNotNull { l ->
        val p = l.split('\t'); val x = p.getOrNull(1)?.toIntOrNull(); val y = p.getOrNull(2)?.toIntOrNull()
        if (x == null || y == null) null else p[0] to Cell(x, y)
    }.toMap()
}

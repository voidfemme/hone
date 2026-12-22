package dev.voidfemme.hone.core.apparatus


/** Ink strokes in workspace units. Independent of the apparatus: it only records points it is given. */
class InkModel {
    private val _strokes = mutableListOf<MutableList<Vec2>>()
    val strokes: List<List<Vec2>> get() = _strokes

    /** Increments on every change, so a renderer can tell when to rebuild. */
    var version = 0L
        private set

    private var open = false

    fun beginStroke(p: Vec2) {
        _strokes += mutableListOf(p)
        open = true
        version++
    }

    fun addPoint(p: Vec2) {
        if (!open) { beginStroke(p); return }
        val stroke = _strokes.last()
        if (stroke.last().distanceTo(p) < MIN_SPACING) return
        stroke += p
        version++
    }

    fun endStroke() {
        if (open) {
            lastEnded = _strokes.last().toList()
            ended++
            onStrokeEnd?.invoke(_strokes.last())
        }
        open = false
    }

    /** Strokes finished so far, and the last one: for watchers (the tutorial) that mustn't take [onStrokeEnd]. */
    var ended = 0L
        private set
    var lastEnded: List<Vec2> = emptyList()
        private set

    /** True while a stroke is being drawn. */
    val isOpen: Boolean get() = open

    /** Called with each finished stroke (a host can take it into its own document). */
    var onStrokeEnd: ((List<Vec2>) -> Unit)? = null

    /** Forgets finished strokes (a host that took them), keeping one still being drawn. */
    fun dropFinished() {
        val keep = if (open) _strokes.last() else null
        _strokes.clear()
        if (keep != null) _strokes += keep
        version++
    }

    fun clear() {
        _strokes.clear()
        open = false
        version++
    }

    private companion object { const val MIN_SPACING = 0.4f }
}

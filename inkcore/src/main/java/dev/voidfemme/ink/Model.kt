package dev.voidfemme.ink

import java.util.concurrent.atomic.AtomicLong

/**
 * One pen sample, kept raw so later stages (a handwriting regularizer, a text
 * recognizer, storage) get exactly what the digitizer reported.
 *
 * Coordinates are in the canvas view's pixels. [timeMs] is the event's
 * uptime timestamp, so differences between points are real sample spacing.
 */
data class InkPoint(
    val x: Float,
    val y: Float,
    val pressure: Float,
    /** Radians from perpendicular; 0 for fingers and pens that don't report tilt. */
    val tilt: Float,
    /** Radians; direction the pen is leaning. */
    val orientation: Float,
    val timeMs: Long,
)

/**
 * A finished stroke. Renderers draw it; nothing else about it is renderer-specific,
 * so the same list can be saved, transformed (regularized) and drawn again by any backend.
 */
class InkStroke(
    val points: List<InkPoint>,
    /** ARGB colour. */
    val color: Int,
    /** Width in px at full pressure. */
    val width: Float,
    /** Stable id, so a transformed version can replace the original in place. */
    val id: Long = nextId(),
    /** Free-form tags for later stages, e.g. "doodle", "text", a recognized word. */
    val tags: Map<String, String> = emptyMap(),
) {
    /** The box round the points (min x, min y, max x, max y), worked out once: layout asks for it on every edit. */
    val extent: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        var a = Float.POSITIVE_INFINITY; var b = Float.POSITIVE_INFINITY
        var c = Float.NEGATIVE_INFINITY; var d = Float.NEGATIVE_INFINITY
        for (p in points) { if (p.x < a) a = p.x; if (p.x > c) c = p.x; if (p.y < b) b = p.y; if (p.y > d) d = p.y }
        floatArrayOf(a, b, c, d)
    }

    /** Its points are the edges of a filled shape, not a line; a point of no pressure begins another ring of them. */
    val filled: Boolean get() = tags["kind"] == "fill"

    /**
     * The box round each [RUN] pieces of the line, one after another, four numbers each as in [extent], worked out once:
     * whoever looks for the part of a long line that is near something need not look at all of it.
     */
    val runs: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FloatArray(4 * ((points.size + RUN - 2) / RUN)).also { out ->
            for (r in 0 until out.size / 4) {
                var a = Float.POSITIVE_INFINITY; var b = a; var c = Float.NEGATIVE_INFINITY; var d = c
                for (i in r * RUN..minOf((r + 1) * RUN, points.size - 1)) { val p = points[i]; if (p.x < a) a = p.x; if (p.x > c) c = p.x; if (p.y < b) b = p.y; if (p.y > d) d = p.y }
                out[4 * r] = a; out[4 * r + 1] = b; out[4 * r + 2] = c; out[4 * r + 3] = d
            }
        }
    }

    val durationMs: Long
        get() = if (points.size < 2) 0 else points.last().timeMs - points.first().timeMs

    /** Input samples per second over the stroke; tells you whether unbuffered input is working. */
    val sampleRateHz: Float
        get() = if (durationMs <= 0) 0f else (points.size - 1) * 1000f / durationMs

    /** A copy with new points (and optionally tags), keeping id, colour and width. */
    fun withPoints(newPoints: List<InkPoint>, newTags: Map<String, String> = tags) =
        InkStroke(newPoints, color, width, id, newTags)

    companion object {
        /** Pieces of a line (from one point to the next) to a box in [runs]. Run r goes from point r * RUN to the next one's first. */
        const val RUN = 32
        private val counter = AtomicLong(System.currentTimeMillis() shl 8)
        fun nextId(): Long = counter.incrementAndGet()
    }
}

/** Called on the UI thread each time a stroke is finished. */
fun interface InkListener {
    fun onStroke(stroke: InkStroke)
}

/** Whether [a] and [b] are painted the same: the same points in the same colour and width (one of them may have been given tags since). */
internal fun sameLook(a: InkStroke, b: InkStroke) = a === b || a.points === b.points && a.color == b.color && a.width == b.width

package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * Turning a drawing or picture. A drawing's strokes are turned about the middle of their
 * box, so the ink really is rotated. A picture's frame (four corners and back to the
 * first, in the order [DocFigure.picture] makes them) is turned the same way; the
 * picture is drawn into the turned frame, so its corners tell how big it is and how far
 * it is turned (see [PictureFrame]).
 */
object FigureRotate {
    /** [fig] turned [degrees] clockwise about the middle of its ink. Zero or a figure with no ink comes back as it was. */
    fun rotated(fig: DocFigure, degrees: Double): DocFigure {
        if (degrees % 360.0 == 0.0 || fig.strokes.isEmpty()) return fig
        val pts = fig.strokes.flatMap { it.points }
        if (pts.isEmpty()) return fig
        val cx = (pts.minOf { it.x } + pts.maxOf { it.x }) / 2.0
        val cy = (pts.minOf { it.y } + pts.maxOf { it.y }) / 2.0
        val a = Math.toRadians(degrees)
        val c = cos(a); val s = sin(a)
        fun turn(st: InkStroke): InkStroke = st.withPoints(st.points.map { p ->
            val dx = p.x - cx; val dy = p.y - cy
            InkPoint((cx + dx * c - dy * s).toFloat(), (cy + dx * s + dy * c).toFloat(), p.pressure, p.tilt, p.orientation, p.timeMs)
        })
        return fig.copy(strokes = fig.strokes.map(::turn), live = fig.live.map { l ->
            l.moved(::turn) { p -> Vec(cx + (p.x - cx) * c - (p.y - cy) * s, cy + (p.x - cx) * s + (p.y - cy) * c) } })
    }

    /** How a picture's frame sits: its middle, size and turn (radians, clockwise). Null if [frame] isn't a picture frame. */
    fun pictureFrame(frame: InkStroke): PictureFrame? {
        if (frame.tags[Tags.KIND] != Tags.PICTURE || frame.points.size < 4) return null
        val p = frame.points
        val w = Math.hypot((p[1].x - p[0].x).toDouble(), (p[1].y - p[0].y).toDouble())
        val h = Math.hypot((p[3].x - p[0].x).toDouble(), (p[3].y - p[0].y).toDouble())
        val angle = Math.atan2((p[1].y - p[0].y).toDouble(), (p[1].x - p[0].x).toDouble())
        return PictureFrame((p[0].x + p[2].x) / 2f, (p[0].y + p[2].y) / 2f, w.toFloat(), h.toFloat(), angle.toFloat())
    }
}

/** A picture's place: [cx], [cy] its middle; [w], [h] its size before turning; [angle] the turn, radians clockwise. */
class PictureFrame(val cx: Float, val cy: Float, val w: Float, val h: Float, val angle: Float)

package dev.voidfemme.ink

import android.content.Context
import android.view.View

/**
 * A surface you can write on. Three implementations trade compatibility for latency:
 *
 *  - [PlainInkCanvas]       ordinary GPU-drawn View + unbuffered input + motion prediction.
 *                           Works everywhere, about one frame behind the pen.
 *  - [FrontBufferInkCanvas] draws straight into the buffer the display is scanning out.
 *                           Lowest latency, but depends on the device's display hardware.
 *  - [JetpackInkCanvas]     Jetpack Ink's InProgressStrokesView (front-buffered internally)
 *                           with its pressure-pen brush.
 *
 * All three hand back the same [InkStroke] data, so code built on top
 * (storage, recognition, the handwriting regularizer) doesn't care which one drew it.
 */
interface InkCanvas {
    /** The View to put in your layout. */
    val view: View
    val backendName: String

    /** Colour and width for the next stroke. */
    var color: Int
    var strokeWidth: Float

    /** Fingers draw too when true; the stylus always draws. */
    var drawWithFinger: Boolean

    /** Draw the predicted next position ahead of the pen (ignored where unsupported). */
    var prediction: Boolean

    var listener: InkListener?

    /** Finished strokes currently on the canvas, oldest first. */
    val strokes: List<InkStroke>

    /**
     * Replace everything on the canvas, e.g. with a regularized version of the same
     * strokes or a page loaded from storage. Strokes you pass are drawn by the
     * library's own painter.
     */
    fun setStrokes(newStrokes: List<InkStroke>)

    fun clear() = setStrokes(emptyList())

    /** Free anything that outlives the view. Safe to call more than once. */
    fun release() {}

    companion object {
        /** Every backend, by name, for pickers and tests. */
        val backends: List<Pair<String, (Context) -> InkCanvas>> = listOf(
            "Plain" to { c: Context -> PlainInkCanvas(c) },
            "Front buffer" to { c: Context -> FrontBufferInkCanvas(c) },
            "Jetpack Ink" to { c: Context -> JetpackInkCanvas(c) },
        )
    }
}

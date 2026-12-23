package dev.voidfemme.hone

import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.TimeUnit

/**
 * What ML Kit's other models make of a drawing: gestures, shapes, drawings and emoji. Only a
 * test of the recogniser; nothing else in the app uses it. Every call blocks: use it from a
 * background thread only, one at a time.
 */
class ShapeReader : AutoCloseable {

    /** One guess, best first; not every model gives a score. */
    data class Guess(val text: String, val score: Float?)

    private val manager = RemoteModelManager.getInstance()
    private var client: DigitalInkRecognizer? = null

    /** Gets the model with this tag ready, downloading it the first time. "ready", or what went wrong. */
    fun load(tag: String): String = try {
        val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)
        if (id == null) "no model with that tag" else {
            val model = DigitalInkRecognitionModel.builder(id).build()
            if (!Tasks.await(manager.isModelDownloaded(model), 20, TimeUnit.SECONDS))
                Tasks.await(manager.download(model, DownloadConditions.Builder().build()), 10, TimeUnit.MINUTES)
            client?.close()
            client = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
            "ready"
        }
    } catch (e: Exception) {
        "failed: ${e.javaClass.simpleName}: ${e.message}"
    }

    /** Up to six guesses at what [strokes] are, on a drawing area of [area] px. Throws when no model is ready or it fails. */
    fun read(strokes: List<InkStroke>, area: Pair<Float, Float>?): List<Guess> {
        val c = checkNotNull(client) { "No model is ready" }
        val ink = Ink.builder()
        for (s in strokes) if (s.points.isNotEmpty()) {
            val b = Ink.Stroke.builder()
            for (p in s.points) b.addPoint(Ink.Point.create(p.x, p.y, p.timeMs))
            ink.addStroke(b.build())
        }
        val ctx = RecognitionContext.builder().setPreContext("")
            .apply { if (area != null) setWritingArea(WritingArea(area.first, area.second)) }.build()
        return Tasks.await(c.recognize(ink.build(), ctx), 10, TimeUnit.SECONDS).candidates.take(6).map { Guess(it.text, it.score) }
    }

    override fun close() { client?.close(); client = null }

    companion object {
    /** The models there are, by name. */
    val MODELS = listOf("Gestures", "Shapes", "AutoDraw", "Emoji")
    fun tagOf(model: String): String = when (model) { "Gestures" -> gestureTag(); "Shapes" -> "zxx-Zsym-x-shapes"; "AutoDraw" -> "zxx-Zsym-x-autodraw"; else -> "zxx-Zsye-x-emoji" }

    /** The English gesture model's tag, looked up from ML Kit's own list. */
    private fun gestureTag(): String = runCatching {
        DigitalInkRecognitionModelIdentifier.allModelIdentifiers().map { it.languageTag }
            .filter { it.contains("gesture", ignoreCase = true) && it.startsWith("en", ignoreCase = true) }
            .minByOrNull { it.length }
    }.getOrNull() ?: "en-x-gesture"
    }
}

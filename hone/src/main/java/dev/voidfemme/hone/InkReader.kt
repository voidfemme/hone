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
import dev.voidfemme.hone.core.Reading
import dev.voidfemme.ink.InkStroke
import java.util.concurrent.TimeUnit

/**
 * ML Kit digital ink recognition, English and Russian side by side so you never switch.
 * Every call blocks: use it from a background thread only.
 */
class InkReader(val languages: List<String> = listOf("en-US", "ru")) {

    private val manager = RemoteModelManager.getInstance()
    private val models: Map<String, DigitalInkRecognitionModel?> = languages.associateWith { tag ->
        try {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)?.let { DigitalInkRecognitionModel.builder(it).build() }
        } catch (e: Exception) {
            null
        }
    }
    private val clients = HashMap<String, DigitalInkRecognizer>()

    /** Per language: "ready", or why not. Downloads missing models (needs network once). */
    fun prepare(download: Boolean): Map<String, String> = languages.associateWith { tag ->
        val model = models[tag] ?: return@associateWith "no model for this language tag"
        try {
            val have = Perf.part("models.check") { Tasks.await(manager.isModelDownloaded(model), 20, TimeUnit.SECONDS) }
            if (!have) {
                if (!download) return@associateWith "not downloaded"
                Perf.part("models.download") { Tasks.await(manager.download(model, DownloadConditions.Builder().build()), 10, TimeUnit.MINUTES) }
            }
            clients.getOrPut(tag) { Perf.part("models.client") { DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build()) } }
            "ready"
        } catch (e: Exception) {
            "failed: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    val readyLanguages: Set<String> get() = clients.keys

    /**
     * Candidate readings of one word from every ready language, best first per
     * language (rank 0 = recognizer's favourite). [preContext] is the text written
     * just before, per language; [area] the page size in px. [trimmed]: the same word
     * without its lead-in ([dev.voidfemme.hone.core.LeadIn]), read too; its first two
     * guesses per language join the list where they're new.
     */
    fun read(strokes: List<InkStroke>, preContext: Map<String, String>, area: Pair<Float, Float>?, trimmed: List<InkStroke>? = null): List<Reading> {
        val ink = Perf.part("mlkit.ink") { toInk(strokes) } ?: return emptyList()
        val inkTrimmed = trimmed?.let { toInk(it) }
        val began = android.os.SystemClock.elapsedRealtimeNanos()
        val out = ArrayList<Reading>()
        fun ask(i: Ink) = clients.map { (tag, client) ->
            tag to runCatching {
                val ctx = RecognitionContext.builder()
                    .setPreContext(preContext[tag].orEmpty().takeLast(20))
                    .apply { if (area != null) setWritingArea(WritingArea(area.first, area.second)) }
                    .build()
                client.recognize(i, ctx)
            }.getOrNull()
        }
        // ask every language at once (both versions of the word), then collect the answers
        val asked = ask(ink)
        val askedTrimmed = inkTrimmed?.let { ask(it) }.orEmpty()
        for ((tag, task) in asked) {
            if (task == null) continue
            try {
                val result = Tasks.await(task, 10, TimeUnit.SECONDS)
                // languages run side by side: each one's time is from asking to its answer
                Perf.current()?.addPart("mlkit." + tag, (android.os.SystemClock.elapsedRealtimeNanos() - began) / 1e6)
                result.candidates.take(5).forEachIndexed { rank, c ->
                    val text = c.text.trim()
                    if (text.isNotEmpty()) out.add(Reading(text, tag, rank))   // several words too: they can split touching words
                }
            } catch (_: Exception) {
                // one language failing shouldn't lose the other's answer
            }
        }
        for ((tag, task) in askedTrimmed) {
            if (task == null) continue
            try {
                val result = Tasks.await(task, 10, TimeUnit.SECONDS)
                result.candidates.take(2).forEachIndexed { rank, c ->
                    val text = c.text.trim()
                    if (text.isNotEmpty() && out.none { it.text == text }) {
                        out.add(Reading(text, tag, rank))
                        Perf.current()?.let { it.put("leadIn", ((it.fields["leadIn"] as? Int) ?: 0) + 1) }
                    }
                }
            } catch (_: Exception) {
            }
        }
        Perf.current()?.addPart("mlkit", (android.os.SystemClock.elapsedRealtimeNanos() - began) / 1e6)
        return out
    }

    private fun toInk(strokes: List<InkStroke>): Ink? {
        if (strokes.isEmpty()) return null
        val b = Ink.builder()
        for (s in strokes.sortedBy { it.points.firstOrNull()?.timeMs ?: 0 }) {
            if (s.points.isEmpty()) continue
            val sb = Ink.Stroke.builder()
            for (p in s.points) sb.addPoint(Ink.Point.create(p.x, p.y, p.timeMs))
            b.addStroke(sb.build())
        }
        return b.build()
    }

    fun close() {
        clients.values.forEach { it.close() }
        clients.clear()
    }
}

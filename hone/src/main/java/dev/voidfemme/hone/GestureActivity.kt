package dev.voidfemme.hone

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.ComponentActivity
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
import dev.voidfemme.ink.InkCanvas
import dev.voidfemme.ink.InkListener
import dev.voidfemme.ink.InkStroke
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Ink analysis (was the gesture tester). While you write, the side panel graphs the pen's
 * position, velocity and acceleration over time, the shape's Fourier spectrum and the
 * writing rhythm ([AnalysisView]).
 *
 * It also still finds out what ML Kit's gesture and shape models recognize. Draw something; after
 * a short pause it's sent to the chosen model and the candidates come back with
 * their scores (lower = more likely; some models give none). Everything you try is
 * tallied and logged, and the log can be copied out.
 */
class GestureActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var controls: ScreenControls
    private var canvas: InkCanvas? = null
    private val strokes = ArrayList<InkStroke>()
    private var recognizedLast = false
    private var analysisView: AnalysisView? = null

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val manager = RemoteModelManager.getInstance()
    private var client: DigitalInkRecognizer? = null
    private var tag: String = ""

    private lateinit var status: android.widget.TextView
    private lateinit var latest: android.widget.TextView
    private lateinit var tally: android.widget.TextView
    private lateinit var tagField: android.widget.EditText
    private val modelButtons = ArrayList<Pair<String, android.widget.TextView>>()
    private val seen = LinkedHashMap<String, Int>()
    private val log = StringBuilder()
    private var tries = 0

    private val recognizeTask = Runnable { recognize() }
    private val live = LiveInk()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "gestures")
        prefs = Prefs(this)
        Ui.theme = prefs.theme
        Ui.prepare(this)

        status = Ui.mono(this, "", 12f)
        latest = Ui.mono(this, "Draw something.", 15f)
        tally = Ui.mono(this, "", 13f)
        tagField = Ui.field(this, "", monospace = true).apply { hint = "any model tag" }

        val analysis = AnalysisView(this).also { it.attach(live) }
        // sliders and choices you place over this screen, setting the analysis's lines of hone.conf
        controls = ScreenControls(this, "analysis", prefs, listOf("analysis-graphs", "analysis-harmonics", "analysis-window", "stroke-width")) { key ->
            analysis.settingsChanged()
            // the pen's width shows here at once, not only the next time the page opens
            if (key == "stroke-width") canvas?.strokeWidth = Ui.dp(this, prefs.strokeWidthDp)
        }
        analysis.onSettings = { controls.refresh() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (!controls.back()) { isEnabled = false; onBackPressedDispatcher.onBackPressed() } }
        })
        val quick = Ui.bar(this).apply {
            setPadding(Ui.dpi(context, 10f), Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 2f))
            addView(Icons.button(context, "back", "Back") { finish() })
            addView(Ui.divider(context))
            for ((label, t) in listOf("Gestures" to englishGestureTag(), "Shapes" to "zxx-Zsym-x-shapes",
                "AutoDraw" to "zxx-Zsym-x-autodraw", "Emoji" to "zxx-Zsye-x-emoji")) {
                addView(Ui.button(context, label) { load(t) }.also { modelButtons.add(t to it) })
            }
            addView(Ui.divider(context))
            addView(tagField, LinearLayout.LayoutParams(Ui.dpi(context, 190f), -2))
            addView(Ui.button(context, "Load") { load(tagField.text.toString().trim()) })
            addView(Ui.divider(context))
            addView(controls.key())
        }

        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 16f)
            setPadding(p, p, p, p)
            addView(Ui.header(context, "Analysis"))
            addView(analysis.also { analysisView = it })
            addView(Ui.header(context, "Model"))
            addView(status)
            addView(Ui.header(context, "Latest"))
            addView(latest)
            addView(Ui.row(context,
                Ui.button(context, "Recognize now") { main.removeCallbacks(recognizeTask); recognize() },
                Ui.button(context, "Clear") { strokes.clear(); canvas?.setStrokes(emptyList()); live.clear() },
            ))
            addView(Ui.header(context, "Seen so far"))
            addView(tally)
            addView(Ui.row(context,
                Ui.button(context, "Copy log") { copyLog() },
                Ui.button(context, "Reset") { seen.clear(); log.setLength(0); tries = 0; tally.text = "" },
            ))
            addView(Ui.header(context, "Ideas to try"))
            addView(Ui.muted(context, "Strike through a word, scribble over it, a caret ^, a circle, " +
                "a line down or across, an arrow, a check mark, a pigtail loop, a bracket. Try them small and large."))
        }
        val sidePanel = Ui.panel(ScrollView(this).apply { addView(side) })
        title = "Ink analysis"

        val paper = PaperView(this)
        val penFrame = PenFrame(this).apply { onMotion = { e -> live.feed(e) } }
        val content = FrameLayout(this).apply {
            addView(paper, FrameLayout.LayoutParams(-1, -1))
            addView(penFrame, FrameLayout.LayoutParams(-1, -1))
            val m = Ui.dpi(context, 12f)
            addView(sidePanel, FrameLayout.LayoutParams(Ui.dpi(context, 360f), -1, Gravity.END).apply { setMargins(m, m, m, m) })
        }
        val root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(quick) })
            addView(controls.wrap(content), LinearLayout.LayoutParams(-1, 0, 1f))
        }
        // the apparatus over the whole screen, so the tag field's cursor can come out of its slot too;
        // and as calipers: pull its bars apart over a graph to read time, rate or harmonics
        val (frame, apparatus) = ApparatusDock.around(root)
        ApparatusDock.measureAnalysis(apparatus, { analysisView })
        analysisView?.onRedrawn = { apparatus.invalidate() }
        setContentView(frame)

        val c = InkCanvas.backends[prefs.backend.coerceIn(0, maxOf(0, InkCanvas.backends.lastIndex))].second(this)
        c.view.setBackgroundColor(Color.TRANSPARENT)
        c.color = Ui.theme.ink
        c.strokeWidth = Ui.dp(this, prefs.strokeWidthDp)
        c.drawWithFinger = false
        c.listener = InkListener { s -> onStroke(s) }
        penFrame.addView(c.view, FrameLayout.LayoutParams(-1, -1))
        canvas = c

        load(prefs.gestureTag ?: englishGestureTag())
    }

    /** The English gesture model's tag, looked up from ML Kit's own list. */
    private fun englishGestureTag(): String =
        runCatching {
            DigitalInkRecognitionModelIdentifier.allModelIdentifiers()
                .map { it.languageTag }
                .filter { it.contains("gesture", ignoreCase = true) && it.startsWith("en", ignoreCase = true) }
                .minByOrNull { it.length }
        }.getOrNull() ?: "en-x-gesture"

    private fun load(newTag: String) {
        if (newTag.isEmpty()) return
        tag = newTag
        prefs.gestureTag = newTag
        tagField.setText(newTag)
        modelButtons.forEach { (t, b) -> Ui.setActive(b, t == newTag) }
        status.text = "$newTag\nloading…"
        worker.execute {
            val msg = try {
                val id = DigitalInkRecognitionModelIdentifier.fromLanguageTag(newTag)
                if (id == null) {
                    val near = DigitalInkRecognitionModelIdentifier.allModelIdentifiers()
                        .map { it.languageTag }.filter { it.contains("gesture") || it.startsWith("zxx") }.take(12)
                    "no model with that tag. Some that exist:\n" + near.joinToString("\n")
                } else {
                    val model = DigitalInkRecognitionModel.builder(id).build()
                    if (!Tasks.await(manager.isModelDownloaded(model), 20, TimeUnit.SECONDS)) {
                        main.post { status.text = "$newTag\ndownloading…" }
                        Tasks.await(manager.download(model, DownloadConditions.Builder().build()), 10, TimeUnit.MINUTES)
                    }
                    client?.close()
                    client = DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).build())
                    "ready" + if (id.providesScores()) ", gives scores" else ", no scores"
                }
            } catch (e: Exception) {
                "failed: ${e.javaClass.simpleName}: ${e.message}"
            }
            main.post { if (tag == newTag) status.text = "$newTag\n$msg" }
        }
    }

    private fun onStroke(s: InkStroke) {
        // a new drawing starts fresh after the last one was recognized
        if (recognizedLast) { strokes.clear(); recognizedLast = false }
        strokes.add(s)
        canvas?.setStrokes(ArrayList(strokes))
        main.removeCallbacks(recognizeTask)
        main.postDelayed(recognizeTask, 800)
    }

    private fun recognize() {
        val cl = client ?: return toast("The model isn't ready yet")
        if (strokes.isEmpty()) return
        val ink = Ink.builder().apply {
            for (s in strokes) {
                if (s.points.isEmpty()) continue
                val sb = Ink.Stroke.builder()
                for (p in s.points) sb.addPoint(Ink.Point.create(p.x, p.y, p.timeMs))
                addStroke(sb.build())
            }
        }.build()
        val view = canvas?.view
        val area = if (view != null && view.width > 0) WritingArea(view.width.toFloat(), view.height.toFloat()) else null
        val usedTag = tag
        val count = strokes.size
        worker.execute {
            val text = try {
                val ctx = RecognitionContext.builder().setPreContext("").apply { if (area != null) setWritingArea(area) }.build()
                val result = Tasks.await(cl.recognize(ink, ctx), 10, TimeUnit.SECONDS)
                result.candidates.take(6).map { c -> c.text to c.score }
            } catch (e: Exception) {
                listOf("error: ${e.message}" to null)
            }
            main.post { show(usedTag, count, text) }
        }
    }

    private fun show(usedTag: String, count: Int, candidates: List<Pair<String, Float?>>) {
        recognizedLast = true
        live.resetOnNextDown = true   // the analysis starts over with the next drawing too
        tries++
        val lines = candidates.mapIndexed { i, (t, sc) ->
            String.format(Locale.ROOT, "%d  %-18s %s", i + 1, t.ifEmpty { "(empty)" }, sc?.let { String.format(Locale.ROOT, "%7.3f", it) } ?: "")
        }
        latest.text = if (lines.isEmpty()) "(nothing recognized)" else lines.joinToString("\n")
        candidates.firstOrNull()?.first?.let { top -> seen[top] = (seen[top] ?: 0) + 1 }
        tally.text = seen.entries.sortedByDescending { it.value }.joinToString("\n") { "${it.value.toString().padStart(3)}  ${it.key}" }
        log.append("#$tries  $usedTag  $count stroke(s)\n")
        lines.forEach { log.append("    ").append(it).append('\n') }
    }

    private fun copyLog() {
        if (log.isEmpty()) return toast("Nothing logged yet")
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("gestures", log.toString()))
        toast("Copied $tries attempt(s)")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        main.removeCallbacks(recognizeTask)
        canvas?.release()
        worker.execute { client?.close() }
        worker.shutdown()
        super.onDestroy()
    }
}

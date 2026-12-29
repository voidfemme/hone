package dev.voidfemme.hone

import android.app.Activity
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.ViewTreeObserver
import dev.voidfemme.hone.core.StrokeWatch
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The timing log: what you did, what work that set off, how long each piece took, and
 * what came out of it. One session per file in files/perf/, plain text, one event per
 * line as key=value pairs (logfmt), so rg finds things.
 *
 *   t=12.345 ev=input id=i17 what=stroke mode=pen pts=84 dur_ms=412
 *   t=13.301 ev=span id=s42 name=engine.read cause=i17 thread=worker queue_ms=1.2 ms=940.3
 *            latency_ms=1890.4 apply_ms=6.1 mlkit_ms=702.0 mlkit_n=4 choose_ms=180.2 words=4
 *   t=13.320 ev=jank ms=118.0 frames=7 during=display cause=i17
 *
 * Times: t is seconds since the session started; every *_ms is milliseconds.
 *   input    something you did; [cause] on everything after it points back here
 *   span     a timed piece of work: queue_ms waiting for the worker, ms running,
 *            apply_ms putting the result on screen, latency_ms from its input to the
 *            end of all that; <part>_ms/<part>_n time spent in named parts, and how often
 *   jank     the screen missed frames; during names what the screen thread was doing
 *   pen      a line the pen drew: missed is how many times the screen refreshed with nothing new
 *            while it did, worst_ms the longest wait for a frame, during what the screen thread
 *            was doing then, late_ms the longest a touch waited to be looked at
 *   burst    many quick repeats of one span (scrolling redraws) folded into one line
 *   mark     something was marked as slow, by hand
 */
object Perf {
    @Volatile var enabled = true
    private const val KEEP_SESSIONS = 12

    private val t0 = SystemClock.elapsedRealtimeNanos()
    private fun now() = SystemClock.elapsedRealtimeNanos()
    private fun ms(from: Long, to: Long = now()) = (to - from) / 1e6

    private val ids = AtomicInteger()
    /** The last thing you did (its id), as of the screen thread. */
    @Volatile var lastInput: String? = null
        private set
    @Volatile private var lastInputAt = 0L
    private var lastInputWhat = ""
    /** When recent inputs happened, so work can say how long after its input it finished. */
    private val inputTimes = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Long>?) = size > 500
    }

    // ---------------- writing ----------------

    private val writer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "perf-log").apply { priority = Thread.MIN_PRIORITY } }
    private var out: BufferedWriter? = null
    private var dir: File? = null
    @Volatile var file: File? = null
        private set

    /** Starts the session's file. Called once, from the app's first screen. */
    fun start(activity: Activity, enabled: Boolean) {
        this.enabled = enabled
        if (dir != null) return
        val d = File(activity.applicationContext.filesDir, "perf").apply { mkdirs() }
        dir = d
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val f = File(d, "perf-$stamp.log")
        file = f
        writer.execute {
            d.listFiles { x -> x.name.startsWith("perf-") && x.name.endsWith(".log") }.orEmpty()
                .sortedByDescending { it.name }.drop(KEEP_SESSIONS - 1).forEach { it.delete() }
            out = f.bufferedWriter()
            out?.write("# hone timing log v1  started=$stamp  device=${Build.MANUFACTURER} ${Build.MODEL}  android=${Build.VERSION.SDK_INT}\n")
        }
        writer.scheduleWithFixedDelay({ flushBursts(force = false); runCatching { out?.flush() } }, 2, 2, TimeUnit.SECONDS)
        // how long the app took to start, counted from when Android began the process
        val startedAt = android.os.Process.getStartElapsedRealtime()
        event("session", "process_age_ms" to SystemClock.elapsedRealtime() - startedAt)
        Jank.start()
    }

    /** Writes everything out now (when you leave the app). */
    fun flush() {
        flushBursts(force = true)
        writer.execute { runCatching { out?.flush() } }
    }

    /** Deletes every log, keeping this session's file (emptied). */
    fun clear() = writer.execute {
        dir?.listFiles()?.forEach { if (it != file) it.delete() }
        runCatching { out?.close() }
        out = file?.bufferedWriter()
    }

    private fun write(line: String) {
        if (!enabled) return
        writer.execute { runCatching { out?.write(line); out?.write("\n") } }
    }

    private fun line(ev: String, at: Long, fields: Iterable<Pair<String, Any?>>): String {
        val sb = StringBuilder(160)
        sb.append("t=").append(fmt((at - t0) / 1e9, 3)).append(" ev=").append(ev)
        for ((k, v) in fields) {
            if (v == null) continue
            sb.append(' ').append(k).append('=')
            when (v) {
                is Double -> sb.append(fmt(v, 1))
                is Float -> sb.append(fmt(v.toDouble(), 1))
                is String -> if (v.isEmpty() || v.any { it == ' ' || it == '"' || it == '=' }) sb.append('"').append(v.replace("\"", "'").replace("\n", " ")).append('"') else sb.append(v)
                else -> sb.append(v)
            }
        }
        return sb.toString()
    }

    /** Fast fixed-point formatting (String.format is slow enough to show up in a timing log). */
    private fun fmt(v: Double, places: Int): String {
        if (!v.isFinite()) return "0"
        var scale = 1L; repeat(places) { scale *= 10 }
        val n = Math.round(kotlin.math.abs(v) * scale)
        val whole = n / scale
        val frac = (n % scale).toString().padStart(places, '0')
        return (if (v < 0 && n != 0L) "-" else "") + whole + "." + frac
    }

    // ---------------- inputs ----------------

    /**
     * Something you did. Repeats of the same [what] closer together than [mergeMs] (a
     * slider being dragged, a scroll) count as one input, so their work stays together.
     */
    fun input(what: String, vararg fields: Pair<String, Any?>, mergeMs: Long = 0): String? {
        if (!enabled) return null
        val t = now()
        if (mergeMs > 0 && what == lastInputWhat && (t - lastInputAt) / 1_000_000 < mergeMs) {
            lastInputAt = t
            return lastInput
        }
        flushBursts(force = true)
        val id = "i" + ids.incrementAndGet()
        lastInput = id; lastInputAt = t; lastInputWhat = what
        synchronized(inputTimes) { inputTimes[id] = t }
        write(line("input", t, listOf("id" to id, "what" to what) + fields))
        return id
    }

    fun event(ev: String, vararg fields: Pair<String, Any?>) {
        if (!enabled) return
        write(line(ev, now(), fields.asList()))
    }

    /** "That felt slow": a marker beside what led up to it. */
    fun mark(note: String = "slow") = event("mark", "note" to note, "after" to lastInput)

    // ---------------- spans ----------------

    private val current = ThreadLocal<Span?>()
    /** The span the screen thread is in, for naming jank. */
    @Volatile private var onMain: Span? = null

    /** The span this thread is working in, if any: deep code adds its parts and results here. */
    fun current(): Span? = current.get()

    class Span internal constructor(val name: String, val cause: String?, val parent: Span?, val queuedAt: Long) {
        val id = "s" + ids.incrementAndGet()
        internal var startAt = queuedAt
        internal var endAt = 0L
        internal var applyMs: Double? = null
        internal var thread = ""
        internal val fields = LinkedHashMap<String, Any?>()
        private val parts = LinkedHashMap<String, DoubleArray>()   // name -> [ms, count]

        /** A result or a size worth knowing (words read, strokes cleaned). */
        fun put(key: String, value: Any?): Span { fields[key] = value; return this }

        /** Adds [ms] to the part called [part]. */
        fun addPart(part: String, ms: Double) {
            val a = parts.getOrPut(part) { DoubleArray(2) }
            a[0] += ms; a[1] += 1.0
        }

        internal fun partFields(): List<Pair<String, Any?>> = parts.flatMap { (k, a) ->
            if (a[1] <= 1.0) listOf("${k}_ms" to a[0]) else listOf("${k}_ms" to a[0], "${k}_n" to a[1].toInt())
        }
    }

    /** Times one named part of whatever span this thread is in (free when there's none). */
    inline fun <T> part(name: String, block: () -> T): T {
        val s = current() ?: return block()
        val a = SystemClock.elapsedRealtimeNanos()
        try { return block() } finally { s.addPart(name, (SystemClock.elapsedRealtimeNanos() - a) / 1e6) }
    }

    /**
     * Times [block] as its own span on this thread. With [burst], quick repeats (redraws
     * while scrolling) fold into one line instead of hundreds.
     */
    fun <T> span(name: String, cause: String? = lastInput, burst: Boolean = false, block: (Span?) -> T): T {
        if (!enabled) return block(null)
        val s = begin(name, cause)
        try { return block(s) } finally { end(s, burst) }
    }

    /** Starts a span on this thread; [end] closes it. For work that can't sit in one block. */
    fun begin(name: String, cause: String? = lastInput, queuedAt: Long? = null): Span {
        val start = now()
        val s = Span(name, cause, current.get(), queuedAt ?: start)
        s.startAt = start
        val main = Looper.myLooper() == Looper.getMainLooper()
        s.thread = if (main) "main" else Thread.currentThread().name
        current.set(s)
        if (main) onMain = s
        return s
    }

    fun end(s: Span, burst: Boolean = false) {
        s.endAt = now()
        current.set(s.parent)
        if (Looper.myLooper() == Looper.getMainLooper()) { onMain = s.parent; lastMain = s }
        if (burst) addBurst(s) else writeSpan(s)
    }

    private fun writeSpan(s: Span) {
        if (!enabled) return
        val f = ArrayList<Pair<String, Any?>>(16)
        f += "id" to s.id; f += "name" to s.name; f += "cause" to s.cause; f += "parent" to s.parent?.id; f += "thread" to s.thread
        if (s.startAt - s.queuedAt > 50_000) f += "queue_ms" to ms(s.queuedAt, s.startAt)
        f += "ms" to ms(s.startAt, s.endAt)
        s.applyMs?.let { f += "apply_ms" to it }
        val inputAt = s.cause?.let { c -> synchronized(inputTimes) { inputTimes[c] } }
        if (inputAt != null) f += "latency_ms" to ms(inputAt, now())
        f += s.partFields()
        f += s.fields.toList()
        write(line("span", s.endAt, f))
    }

    // ---------------- bursts ----------------

    private class Burst(val name: String, val cause: String?) {
        var n = 0; var total = 0.0; var max = 0.0; var first = 0L; var last = 0L
        val parts = HashMap<String, Double>()
    }
    private val bursts = HashMap<String, Burst>()

    private fun addBurst(s: Span) = synchronized(bursts) {
        val key = s.name + "|" + s.cause
        val b = bursts.getOrPut(key) { Burst(s.name, s.cause).also { it.first = s.startAt } }
        val m = ms(s.startAt, s.endAt)
        b.n++; b.total += m; b.max = maxOf(b.max, m); b.last = s.endAt
        for ((k, v) in s.partFields()) if (k.endsWith("_ms")) b.parts[k] = (b.parts[k] ?: 0.0) + (v as Double)
    }

    private fun flushBursts(force: Boolean) {
        val done = synchronized(bursts) {
            val cutoff = now() - 400_000_000L
            val ready = bursts.filterValues { force || it.last < cutoff }
            ready.keys.forEach { bursts.remove(it) }
            ready.values.toList()
        }
        for (b in done) {
            // a single run is written as an ordinary span, so nothing quick goes missing
            val f = mutableListOf<Pair<String, Any?>>("name" to b.name, "cause" to b.cause, "thread" to "main", "n" to b.n,
                "ms" to b.total, "max_ms" to b.max, "mean_ms" to b.total / b.n, "over_ms" to ms(b.first, b.last))
            f += b.parts.toList()
            val inputAt = b.cause?.let { c -> synchronized(inputTimes) { inputTimes[c] } }
            if (inputAt != null) f += "latency_ms" to ms(inputAt, b.last)
            write(line(if (b.n == 1) "span" else "burst", b.last, f))
        }
    }

    // ---------------- engine jobs ----------------

    /** A job handed to the worker: remembers when, and why. Made on the asking thread. */
    class Job internal constructor(val name: String, val cause: String?, val queuedAt: Long)

    fun job(name: String): Job? = if (enabled) Job(name, lastInput, now()) else null

    /** Worker side: the job starts. */
    fun startJob(j: Job?): Span? = j?.let { begin(it.name, it.cause, it.queuedAt) }

    /** Worker side: the job's work is done; its result goes to the screen next. */
    fun workDone(s: Span?) {
        s ?: return
        s.endAt = now()
        current.set(s.parent)
    }

    /** Screen side: [apply] puts the result on screen; then the whole span is written. */
    fun applyResult(s: Span?, apply: () -> Unit) {
        if (s == null) return apply()
        val workEnd = s.endAt
        val a = now()
        val prev = current.get()
        current.set(s); onMain = s
        try { apply() } finally {
            current.set(prev); onMain = prev; lastMain = s
            s.applyMs = ms(a)
            s.endAt = workEnd
            writeSpan(s)
        }
    }

    // ---------------- screens opening ----------------

    /** Logs how long [activity] took from creation to its first frame on screen. */
    fun firstFrame(activity: Activity, name: String) {
        if (!enabled) return
        val began = now()
        val cause = lastInput
        val view = activity.window.decorView
        val listener = object : ViewTreeObserver.OnDrawListener {
            var done = false
            override fun onDraw() {
                if (done) return
                done = true
                view.post { view.viewTreeObserver.removeOnDrawListener(this) }
                write(line("span", now(), listOf("name" to "open.$name", "cause" to cause, "thread" to "main", "ms" to ms(began))))
            }
        }
        view.viewTreeObserver.addOnDrawListener(listener)
    }

    // ---------------- the pen's frames ----------------

    private var pen = StrokeWatch(16_666_667L)

    /** How long the screen shows one frame, from its refresh rate. */
    fun refreshRate(hz: Float) { if (hz > 1f) pen = StrokeWatch((1e9 / hz).toLong()) }

    /** Screen thread, as are the next two: the pen starts drawing. A frame's time and this one are on the same clock. */
    fun penDown() { if (enabled) pen.down(SystemClock.uptimeMillis() * 1_000_000) }
    fun penTouch(agoMs: Long) = pen.touch(agoMs)
    fun penUp() {
        val r = pen.up(SystemClock.uptimeMillis() * 1_000_000, (onMain ?: lastMain)?.name) ?: return
        lastPen = r
        event("pen", "ms" to r.length / 1e6, "frames" to r.frames, "missed" to r.missed, "worst_ms" to r.worst / 1e6,
            "during" to r.during?.takeIf { r.missed > 0 }, "late_ms" to r.late)
    }
    /** How the last line went. */
    var lastPen: StrokeWatch.Report? = null
        private set

    // ---------------- dropped frames ----------------

    /** Watches frame times on the screen thread; gaps over [threshold] are logged as jank. */
    private object Jank : Choreographer.FrameCallback {
        private var last = 0L
        private var running = false
        private const val THRESHOLD_NS = 50_000_000L   // three frames at 60 Hz

        fun start() {
            if (running) return
            running = true
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun stop() { running = false; last = 0L }

        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            pen.frame(frameTimeNanos, (onMain ?: lastMain)?.name)
            if (last != 0L && enabled) {
                val gap = frameTimeNanos - last
                if (gap > THRESHOLD_NS) {
                    val s = onMain ?: lastMain
                    write(line("jank", now(), listOf("ms" to gap / 1e6, "frames" to (gap / 16_666_667L).toInt() - 1,
                        "during" to s?.name, "cause" to (s?.cause ?: lastInput))))
                }
            }
            last = frameTimeNanos
            lastMain = null
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    /** The last span the screen thread finished since the previous frame (what probably caused a late one). */
    @Volatile private var lastMain: Span? = null

    /** The app went to the background: frames stop, so stop watching them. */
    /**
     * Leaving the app. What runs after you come back wasn't caused by the last thing you did
     * before leaving.
     */
    fun paused() { Jank.stop(); lastInput = null; lastInputWhat = ""; flush() }
    fun resumed() { if (dir != null) Jank.start() }
}

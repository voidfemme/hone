package dev.voidfemme.hone

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.Pitch
import java.io.File
import kotlin.math.sqrt

/**
 * What the apparatus and the pivots sound and feel like: short, dry sounds, like a
 * well-made drawing instrument's, and a short vibration with them. A pivot's speed is also its
 * pitch: one at speed 2 sounds an octave above the lead, 3/2 a fifth.
 *
 * The sounds are small files in assets/sounds, made by tools/make_sounds.py. A .wav with the same
 * name in the app's files/sounds folder is played instead of the app's own.
 *
 * They play as the system's own touch sounds do, so a muted tablet stays quiet.
 */
class Feel(context: Context, private val view: View) {
    private val app = context.applicationContext

    /** 0 (off) to 1. */
    var volume = 0.4f
        set(v) { field = v.coerceIn(0f, 1f); if (field == 0f) hum(null) }
    /** Vibrate too. A tablet with no motor ignores it. */
    var haptics = true

    private var pool: SoundPool? = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = HashMap<String, Int>()
    private val lastAt = HashMap<String, Long>()
    private val handler = Handler(Looper.getMainLooper())

    init {
        for (n in NAMES) runCatching {
            val own = File(app.filesDir, "sounds/$n.wav")
            ids[n] = if (own.exists()) pool!!.load(own.path, 1) else app.assets.openFd("sounds/$n.wav").use { pool!!.load(it, 1) }
        }.onFailure { android.util.Log.w("hone", "no sound $n: ${it.message}") }
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        pool?.release(); pool = null
    }

    fun cue(c: Cue) {
        feel(c.kind)
        when (c.kind) {
            CueKind.CONNECT -> { play("connect"); notes(c, "note", CHORD, after = 60) }
            CueKind.PART -> play("part")
            CueKind.WALL_ON -> play("wall-on")
            CueKind.WALL_OFF -> play("wall-off")
            CueKind.RATIO -> notes(c, "tick", 1f)
            CueKind.SPIN -> notes(c, "tick", 0.9f)
            CueKind.SPEED -> notes(c, "note", CHORD)
            CueKind.FOLD -> play("fold")
            CueKind.UNFOLD -> play("unfold")
            // a longer string is lower: as recorded at 400 dp, an octave down at 800
            CueKind.TAUT -> play("taut", rate = (400f / c.size.coerceAtLeast(1f)).coerceIn(0.5f, 2f))
            CueKind.LOOSE -> play("loose")
            CueKind.CLOSED -> notes(c, "note", 0.4f)
            CueKind.LIFT -> play("lift")
            CueKind.SET_DOWN -> play("set-down")
            CueKind.CURSOR -> play("cursor")
        }
    }

    /** Something was refused, or (HERE) this is where to go instead. */
    fun refused(s: Refusals.Sound) {
        if (haptics) view.performHapticFeedback(when (s) {
            Refusals.Sound.STOP, Refusals.Sound.HERE -> HapticFeedbackConstants.CLOCK_TICK
            else -> HapticFeedbackConstants.REJECT
        })
        play(s.file, REFUSED)
    }

    private fun feel(k: CueKind) {
        if (!haptics) return
        val how = when (k) {
            CueKind.CONNECT, CueKind.WALL_ON -> HapticFeedbackConstants.CONFIRM
            CueKind.PART, CueKind.WALL_OFF, CueKind.CLOSED, CueKind.TAUT -> HapticFeedbackConstants.VIRTUAL_KEY
            CueKind.RATIO, CueKind.SPIN, CueKind.SPEED, CueKind.LOOSE, CueKind.CURSOR -> HapticFeedbackConstants.CLOCK_TICK
            CueKind.FOLD, CueKind.UNFOLD, CueKind.LIFT, CueKind.SET_DOWN -> return
        }
        view.performHapticFeedback(how)
    }

    /** Each of [c]'s speeds as a note: together, or one after another when their order says something. */
    private fun notes(c: Cue, kind: String, gain: Float, after: Long = 0) {
        // the same note twice is only louder
        val all = if (c.apart) c.notes else c.notes.distinct().take(5)
        val each = if (c.apart) gain else gain / sqrt(all.size.coerceAtLeast(1).toFloat())
        all.forEachIndexed { i, n ->
            val (k, rate) = Pitch.of(n)
            // a chord's notes are all wanted: only a whole new chord waits its turn
            val wait = after + if (c.apart) i * 120L else 0L
            if (i == 0 && !free("$kind-notes")) return
            if (wait == 0L) start("$kind-${OCTAVES[k]}", each, rate)
            else handler.postDelayed({ start("$kind-${OCTAVES[k]}", each, rate) }, wait)
        }
    }

    /** Whether sound [n] may play again: not more than about twenty times a second, so a quick drag doesn't buzz. */
    private fun free(n: String): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - (lastAt[n] ?: 0L) < 50) return false
        lastAt[n] = now
        return true
    }

    private fun play(n: String, gain: Float = 1f, rate: Float = 1f) { if (free(n)) start(n, gain, rate) }

    private fun start(n: String, gain: Float, rate: Float) {
        val v = volume * gain
        if (v <= 0f) return
        pool?.play(ids[n] ?: return, v, v, 1, 0, rate)
    }

    // ---------- the ring's sliding note ----------

    private var humming = 0
    private var hummed = -1
    private val quiet = Runnable { stopHum() }

    /** The ring is being dragged at speed [n]: a quiet note slides with it, and stops when the finger does (or on null). */
    fun hum(n: Double?) {
        handler.removeCallbacks(quiet)
        if (n == null || volume == 0f) { stopHum(); return }
        var (k, rate) = Pitch.of(n)
        // stay on the note it's on while that one still reaches, so the slide has no seams in it
        if (hummed >= 0 && hummed != k) {
            val r = (n.coerceIn(Pitch.LOW, Pitch.HIGH) / Pitch.RECORDED[hummed]).toFloat()
            if (r in 0.5f..2f) { k = hummed; rate = r }
        }
        if (k != hummed) {
            stopHum()
            val v = volume * HUM
            humming = pool?.play(ids["hum-${OCTAVES[k]}"] ?: return, v, v, 2, -1, rate) ?: 0
            hummed = if (humming != 0) k else -1
        } else pool?.setRate(humming, rate)
        handler.postDelayed(quiet, 350)
    }

    private fun stopHum() {
        val s = humming
        humming = 0; hummed = -1
        if (s == 0) return
        // silent before it stops: cut off mid-wave it would tick
        pool?.setVolume(s, 0f, 0f)
        handler.postDelayed({ pool?.stop(s) }, 60)
    }

    private companion object {
        val OCTAVES = listOf("low", "high", "top")
        val NAMES = listOf("connect", "part", "wall-on", "wall-off", "fold", "unfold", "taut", "loose", "lift", "set-down", "cursor") + Refusals.Sound.entries.map { it.file } +
            listOf("note", "tick", "hum").flatMap { k -> OCTAVES.map { "$k-$it" } }
        const val CHORD = 0.6f
        /** A refusal is quieter than anything that worked. */
        const val REFUSED = 0.7f
        const val HUM = 0.5f
    }
}

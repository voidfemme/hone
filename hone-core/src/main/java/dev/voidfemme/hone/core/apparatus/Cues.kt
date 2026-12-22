package dev.voidfemme.hone.core.apparatus

import kotlin.math.log2

/** Something the apparatus or a pivot did that can be heard and felt. The app gives each its sound and its vibration. */
enum class CueKind {
    /** A tip clicked onto a tip or a dot. */ CONNECT,
    /** A meeting or a link came apart. */ PART,
    /** A leg met the page's edge. */ WALL_ON,
    /** A leg came off the page's edge. */ WALL_OFF,
    /** The ring clicked into a simple ratio. */ RATIO,
    /** A pivot's spin was reversed. */ SPIN,
    /** A speed was typed. */ SPEED,
    /** An arrow folded into its dot. */ FOLD,
    /** An arrow came out of its dot. */ UNFOLD,
    /** The first touch set the string's length. */ TAUT,
    /** The string was let loose. */ LOOSE,
    /** A curve came back to where it started. */ CLOSED,
    /** A piece left storage. */ LIFT,
    /** A piece went back into storage. */ SET_DOWN,
    /** The apparatus folded into the cursor, or opened out of it. */ CURSOR,
}

/**
 * One cue. [notes] are speeds, heard as pitches: a pivot at speed n sounds n times the lead's
 * frequency, so 2 is an octave up and 3/2 a fifth. [apart]: one after another in this order,
 * not together. [size]: the string's length, dp (a longer one is lower).
 */
data class Cue(val kind: CueKind, val notes: List<Double> = emptyList(), val apart: Boolean = false, val size: Float = 0f)

/** Speeds as pitches, played from recorded notes an app can speed up or slow down by at most an octave. */
object Pitch {
    /** Past these a speed stays at the end note, so nothing gets too low or too shrill to hear. */
    const val LOW = 0.25
    const val HIGH = 8.0
    /** The recorded notes, as multiples of the lead's: between them every pitch from [LOW] to [HIGH] is within an octave. */
    val RECORDED = listOf(0.5, 2.0, 4.0)

    /** Which recorded note to play for speed [n], and how fast (0.5 to 2). */
    fun of(n: Double): Pair<Int, Float> {
        val v = n.coerceIn(LOW, HIGH)
        val k = RECORDED.indices.minBy { kotlin.math.abs(log2(v / RECORDED[it])) }
        return k to (v / RECORDED[k]).toFloat().coerceIn(0.5f, 2f)
    }
}

/**
 * The apparatus's own cues, read off the engine once a frame: legs meeting and leaving the page's
 * edges, out of storage and back, into the cursor and back. It only watches; the engine is unchanged.
 */
class ApparatusCues(private val cue: (Cue) -> Unit) {
    private var walls = -1
    private var mode = Mode.A
    private var home = true
    private var leaving = false

    fun frame(engine: ApparatusEngine) {
        val now = engine.bars.count { it.anchored }
        val m = engine.mode
        // as the cursor it is out, wherever it is
        val inStorage = m == Mode.A && !engine.parked
        if (walls >= 0) {
            when {
                // once going in and once coming out, as each starts
                m == Mode.CURSOR -> if (mode != Mode.CURSOR || (engine.cursorLeaving && !leaving)) cue(Cue(CueKind.CURSOR))
                now > walls -> cue(Cue(CueKind.WALL_ON))
                // folding away lets go of the walls too, but that is its own sound
                now < walls && m != Mode.A -> cue(Cue(CueKind.WALL_OFF))
                inStorage && !home -> cue(Cue(CueKind.SET_DOWN))
                !inStorage && home -> cue(Cue(CueKind.LIFT))
            }
        }
        walls = now; mode = m; home = inStorage
        leaving = m == Mode.CURSOR && engine.cursorLeaving
    }
}

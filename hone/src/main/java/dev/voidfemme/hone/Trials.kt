package dev.voidfemme.hone

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.ChangeOfMind
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.EvenClicks
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.Moves
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.ReachMatch
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.angleDelta
import dev.voidfemme.hone.core.apparatus.dropLost
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.state
import kotlin.math.PI
import kotlin.math.abs

/** The experiments with the instruments. Each has a switch in tools, width, and is on to begin with unless it says not ([starts]). */
enum class Trial(val key: String, val label: String, val does: String, val starts: Boolean = true) {
    MATCH("match-reaches", "click at matching reaches", "while an arrow is pulled it clicks where its circle is as large as another, half of it or double"),
    TAP_SIGN("tap-sign", "show what a tap does", "a small sign beside the red dot, while a tap slides its legs and arrow in", false),
    CHANGE("change-mid-drag", "pull and turn in one drag", "a clear change of direction changes pulling the arrow to turning it, or back, without letting go"),
    EVEN("even-clicks", "the same clicks at every reach", "turning the arrow clicks every 15 degrees however far out it is, stronger at 30, 45, 60 and 90; needs snapping"),
    FOLD("fold-chains", "fold a chain into one pivot", "hold a chain's last tip on its first dot: it folds into one pivot that draws the whole curve, and is kept on the rail to pull out again; tap its name for its keys"),
    INK("ink-machine", "make pivots that draw your ink", "select a closed line you drew and press make pivots: one folded pivot whose arms draw it, more of them closer"),
    CURVES("curve-rails", "every line is a rail", "a pivot's tip clicks onto ink, a construction line or what a chain draws, where its circle touches it, and the pen goes on from one to the other"),
    RACK("racks", "straight tracks turn pivots", "the apparatus's tip between two walls rolls the pivot it touches: cycloids and waves; a pivot's tip on the apparatus's red dot is drawn out into a spiral"),
    BRANCH("branches", "several arms from one dot", "carry a pivot's dot onto a dot that has a tip on it: one lead drives both, and every free tip draws at once"),
    LINK("linkages", "two tips on one dot", "the arms round that dot become rods of fixed length, as in a four-bar linkage: pull any moving dot or tip with the pen; tap a dot to fix or free its arrow"),
    UNDO("undo-instruments", "undo the instruments too", "undo and redo also take back what your hands did with the apparatus and the pivots, in the order it all happened"),
    PIN("page-pins", "pivots are pins in the page", "pivots move with the page, also out of sight, and so does the apparatus unless a foot is on a wall; a red triangle at the edge points to each one out of sight, larger the nearer it is, and a tap on it brings it back"),
    GUEST("apparatus-pivot", "the apparatus is a pivot", "wherever a pivot can go in a chain, so can the apparatus: tips, dots, gears and strings; a foot on a wall holds its dot to the glass, and the arrows between it and the pivots give"),
    RULER("open-calipers-rule", "open calipers are a ruler", "a finger slides the red dot along the line between the legs, and a pen on it draws that line, on no wall; pulled across the line, or pushed on past a leg, the finger carries it all"),
    TOGETHER("legs-together", "legs open together", "while the red dot is in the middle, one leg pulls the other out or in with it; with the dot off the middle each leg moves alone. A finger sliding the dot feels the middle as a click"),
    HALVES("dot-distances", "how far the dot is from each leg", "in the middle, both halves of the line between the legs bear the same tick; off the middle, each half says how long it is"),
    LEVEL("arrow-level", "the arrow lines up with the red tips", "at rest the arrow's tip is on the line between the legs' red tips, and pulled or pushed it clicks as it comes back there; the pen on it rules that line between open legs. The red tips settle on pivots too, also while the arrow is out"),
    MARKS("pricked-marks", "mark the page with a red tip", "tap a red tip of the calipers with the pen: a small cross stays where it points, over everything, for pivots and the apparatus to settle on. It never joins what it lies on. Tap there again, or rub it out, and it is gone"),
    TWO("two-apparatuses", "a second apparatus", "another one, with its own place on the rail"),
    MAP("own-gestures", "your own gesture map", "what you changed on the gesture map, in settings, holds; off, every gesture does what it came with"),
    ONE("one-joint", "move one joint at a time", "a joint of a chain moves by itself and every other stays pinned where it is; drag an arm to carry the whole chain"),
    PULL("pull-apart", "pull a joint apart", "an arrow's tip pulled off a dot, another tip or a curve comes off it; a tap on the red mark does the same. To move a dot, drag the dot"),
    BACK("tap-sets-back", "tap a pivot to set it back", "a tap on the red dot of a pivot that is joined to nothing sets its arrow back as it came out, as the apparatus slides everything in"),
    PEN("pen-only-draws", "the pen never moves a pivot's dot", "on a red dot the pen draws or writes as anywhere else; a finger carries it"),
    SMALL("inside-out-arrows", "small circles", "let go of an arrow close to its dot (the apparatus's, pushed further in than it rests): the triangle goes to the outside of its tip, and pushed on in it makes circles as small as you like"),
    OVAL("oval-rails", "ellipses join the chain", "a pivot's tip or an ellipse's second arrow clicks onto another curve where they touch, and the pen goes on from one to the other"),
    SPIRAL("tipped-arrows", "tip an arrow for a spiral", "hold a pivot's arrow until it clicks, then slide: the triangle tips toward the finger, and the circle becomes a spiral"),
    FOLLOW("page-follows", "the page goes along with the line", "while a curve is drawn whose pivots are partly out of sight, the page slides gently toward them"),
    GUIDE("guide-colour", "guides stand out from the page", "the pivots' thin lines take their colour from what is behind them"),
}

fun Prefs.tries(t: Trial) = sp.getBoolean(t.key, t.starts)

/** Connects the experiments that are on to the instruments, and draws what they show. */
class Trials(private val page: HonePage) {
    private val prefs get() = page.settings
    private val engine get() = page.apparatus.engine
    private val engines get() = page.tools.map { it.engine }
    private val chain get() = page.pivots.chain
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 13f }
    private val path = Path()
    val halves = HalvesView { page.caliperLength(it) }

    /** The settings changed: each experiment comes in or goes. */
    fun apply() {
        fun on(t: Trial) = prefs.tries(t)
        page.secondApplied(); page.pins.turn(on(Trial.PIN))
        for (e in engines) {
            e.rules = on(Trial.RULER); e.small = on(Trial.SMALL)
            e.level = on(Trial.LEVEL); e.onLevel = { click(false) }; e.stuff = if (on(Trial.LEVEL)) ::pivotPlaces else null
            e.aims = if (on(Trial.MARKS)) page.marks::near else null
            e.together = on(Trial.TOGETHER); e.onMiddle = { click(false) }
            e.changeOfMind = if (on(Trial.CHANGE)) e.changeOfMind ?: ChangeOfMind() else null
            e.evenClicks = if (on(Trial.EVEN)) e.evenClicks ?: EvenClicks(::click) else null
        }
        val match = if (on(Trial.MATCH) && prefs.snapping) chain.reachMatch ?: ReachMatch(::circles) { page.feel?.cue(Cue(CueKind.RATIO, listOf(it))) } else null
        chain.reachMatch = match; for (e in engines) e.reachMatch = match
        for (t in page.tools) { val sign = on(Trial.TAP_SIGN); val show = on(Trial.HALVES); t.over = if (sign || show) { c -> if (show) halves.draw(c, t); if (sign) drawTapSign(c, t.engine) } else null }
        chain.tracks = if (on(Trial.CURVES) || on(Trial.OVAL)) (chain.tracks as? Curves ?: Curves(page)).also { it.lines = on(Trial.CURVES); it.ovals = on(Trial.OVAL) } else null
        chain.dropLost()
        chain.aims = if (on(Trial.MARKS)) page.marks::near else null; for (t in page.tools) t.onPrick = if (on(Trial.MARKS)) { i -> page.marks.prick(t, i) } else null
        chain.oneJoint = on(Trial.ONE); chain.pulls = on(Trial.PULL); chain.small = on(Trial.SMALL)
        page.pivots.tapSetsBack = on(Trial.BACK); page.pivots.penDraws = on(Trial.PEN)
        chain.spirals = on(Trial.SPIRAL); page.pivots.tipping = if (on(Trial.SPIRAL)) page.pivots.tipping ?: Tipping(page.pivots) { page.snapping } else null
        chain.racks = on(Trial.RACK); chain.branches = on(Trial.BRANCH); chain.linkages = on(Trial.LINK)
        page.guests.turn(on(Trial.GUEST)); page.hands.turn(if (on(Trial.MAP)) prefs.gestures else null)
        val folds = on(Trial.FOLD) || on(Trial.INK)
        page.pivots.over = if (match != null || folds || on(Trial.LINK) || page.hands.shows) { c -> page.hands.draw(c); drawBraces(c); if (match != null) drawMatch(c); if (folds) machines.draw(c) } else null
        page.pivots.hand = if (on(Trial.FOLD)) machines else null
        page.pivots.tapOn = if (folds) { at -> machines.named(at)?.let { p -> { page.host.machineTapped(p) } } } else null
        page.pivots.shelf = if (on(Trial.FOLD)) { x, y, at -> if (page.shelfRect()?.contains(x, y) == true) machines.shelf.firstOrNull()?.let { dev.voidfemme.hone.core.apparatus.Folding.place(chain, it, at) } else null } else null
        page.pivots.onShelfTap = { page.host.machineTapped(null) }
        if (!on(Trial.UNDO)) moves = null else if (moves == null) moves = Moves({ page.undoTop }, { page.redoTop }).also { note() }
        guides = if (on(Trial.GUIDE)) (guides ?: Guides(page)).also { it.open() } else { guides?.close(); null }
        page.pivots.guides = guides; for (t in page.tools) t.guides = guides
        page.pivots.slide = if (on(Trial.FOLLOW) && on(Trial.PIN)) page.follows else null
        page.tools.forEach { it.invalidate() }; page.pivots.invalidate()
    }

    /** The colours of the instruments' thin lines, while they are taken from the page. */
    var guides: Guides? = null
        private set

    /** Chains folded into one pivot. */
    val machines = Machines(page)
    /** The rail has a place for them. */
    val shelfShown get() = prefs.tries(Trial.FOLD) && machines.shelf.isNotEmpty()

    // ---------- undo ----------

    /** The instruments' own moves, while they can be undone. */
    var moves: Moves? = null
        private set
    /** A line was drawn since the last [note]. */
    var drew = false
    private var resting = true

    private fun now() = Moves.State(page.pins.place(page.apparatus), page.pins.pieces(), page.tools.getOrNull(1)?.takeIf { it.engine.bounds != null }?.let { page.pins.place(it) })
    /** The page moved something the hands didn't: undo starts from how it is now. */
    fun settled() { moves?.settle(now()) }

    /** The hands are off: where everything stands is where undo comes back to. */
    fun note() {
        guides?.look()
        page.guests.sync()
        val m = moves ?: return
        if (page.pivots.inHand || engine.bounds == null || engines.any { it.isHeld }) return
        // the apparatus's own line comes a moment after the pen lifts, and belongs to the same move
        if (!resting && !engines.all { it.atRest() }) return
        resting = true
        val s = now()
        // what was written before the move goes in before it
        if (!drew && page.waiting && m.moved(s)) page.putInWriting()
        m.note(s, drew); drew = false
    }

    /** A frame of the apparatus moving. */
    fun frame() {
        if (moves == null) return
        if (engines.any { it.isHeld }) resting = false else if (engines.all { it.atRest() }) note()
    }

    private fun go(s: Moves.State) {
        page.guests.restoring {
            engine.glideTo(page.pins.seen(s.place)); page.tools.getOrNull(1)?.let { t -> s.second?.let { t.engine.glideTo(page.pins.seen(it)) } }
            page.pivots.apparatusMoved(); chain.restore(page.pins.seen(s.chain))
        }
        page.tools.forEach { it.wake() }; page.pivots.wake()
    }
    fun undo(doc: () -> Boolean) = moves?.undo(::go, doc) ?: doc()
    fun redo(doc: () -> Boolean) = moves?.redo(::go, doc) ?: doc()

    private fun click(strong: Boolean) {
        page.feel?.cue(Cue(CueKind.RATIO, if (strong) listOf(1.0, 2.0) else listOf(1.0)))
        if (strong && prefs.haptics) page.apparatus.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** The pivots' dots, and the tips that nothing holds. */
    private fun pivotPlaces(): List<Vec2> = chain.pivots.filter { it.guest == null }.flatMap { p -> if (p.folded || chain.linked(p) || p.parent != null) listOf(p.centre.value) else listOf(p.centre.value, chain.tip(p)) }

    /** Every circle a reach can match: the pivots' own, and the apparatus's while it shows one. */
    private fun circles(): List<ReachMatch.Circle> {
        val out = chain.pivots.filter { !it.folded && it.guest == null }.mapTo(ArrayList()) { ReachMatch.Circle(it.centre.value, chain.radius(it, true), it.id) }
        for (e in engines) if (e.compass) out += ReachMatch.Circle(e.pivot.value, e.kin.tipDistance(e.targetPose()), e)
        return out
    }

    /** The circle that was matched, firmer, and how many times it. */
    private fun drawMatch(canvas: Canvas) {
        val m = chain.reachMatch?.now ?: return
        hair.color = HexColor.withAlpha(Ui.theme.text, 0xff); hair.strokeWidth = 1.5f
        canvas.drawCircle(m.circle.c.x, m.circle.c.y, m.circle.r, hair)
        word.color = hair.color; word.typeface = Ui.sans
        val t = when (m.times) { 1f -> "="; 2f -> "×2"; else -> "½" }
        // behind the dot, where its own arrow is not
        val a = ((m.circle.owner as? Int)?.let { chain.byId(it) }?.let { chain.angle(it) } ?: ((m.circle.owner as? ApparatusEngine) ?: engine).currentPose().triAngle) + PI.toFloat()
        val at = m.circle.c + Vec2.fromAngle(a) * (PivotChain.DOT_RADIUS + 14f)
        canvas.drawText(t, at.x, at.y - (word.ascent() + word.descent()) / 2f, word)
    }

    /** Arrows fixed to a rod: a brace across the corner between them. */
    private fun drawBraces(canvas: Canvas) {
        hair.color = HexColor.withAlpha(Ui.theme.text, 0xff); hair.strokeWidth = 1.5f
        for ((c, a, b) in chain.braces()) if (page.pins.sees(c)) { val p = c + Vec2.fromAngle(a) * 18f; val q = c + Vec2.fromAngle(b) * 18f; canvas.drawLine(p.x, p.y, q.x, q.y, hair) }
    }

    /** Whether the next tap on the red dot does something: it slides the legs and the arrow in. */
    fun tapPullsIn(engine: ApparatusEngine = this.engine) = !engine.isHeld && engine.mode != Mode.A && engine.deployed

    private fun drawTapSign(canvas: Canvas, engine: ApparatusEngine) {
        if (!tapPullsIn(engine)) return
        val pose = engine.currentPose()
        // in the widest gap between the parts, so it covers none of them
        val busy = listOf(pose.triAngle, pose.angle, pose.angle + PI.toFloat())
        val a = (0 until 8).map { it * PI.toFloat() / 4 }.maxByOrNull { x -> busy.minOf { abs(angleDelta(it, x)) } }!!
        val at = pose.pivot + Vec2.fromAngle(a) * (engine.kin.pivotRadius(pose) + 14f)
        hair.color = HexColor.withAlpha(Ui.theme.text, 0xff); fill.color = hair.color; hair.strokeWidth = 1.5f
        canvas.save(); canvas.translate(at.x, at.y)
        canvas.drawRect(-5f, -5f, 5f, 5f, hair); canvas.drawRect(-1.5f, -1.5f, 1.5f, 1.5f, fill)
        canvas.restore()
    }
}

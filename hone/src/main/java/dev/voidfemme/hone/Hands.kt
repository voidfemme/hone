package dev.voidfemme.hone

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import dev.voidfemme.hone.core.HexColor
import dev.voidfemme.hone.core.apparatus.ApparatusEngine
import dev.voidfemme.hone.core.apparatus.Carry
import dev.voidfemme.hone.core.apparatus.ChainPivot
import dev.voidfemme.hone.core.apparatus.Cue
import dev.voidfemme.hone.core.apparatus.CueKind
import dev.voidfemme.hone.core.apparatus.DragTarget
import dev.voidfemme.hone.core.apparatus.Gesture
import dev.voidfemme.hone.core.apparatus.GestureAct
import dev.voidfemme.hone.core.apparatus.GestureMap
import dev.voidfemme.hone.core.apparatus.GesturePart
import dev.voidfemme.hone.core.apparatus.GestureSpot
import dev.voidfemme.hone.core.apparatus.Growing
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Stance
import dev.voidfemme.hone.core.apparatus.Tilt
import dev.voidfemme.hone.core.apparatus.Vec2
import dev.voidfemme.hone.core.apparatus.armAt
import dev.voidfemme.hone.core.apparatus.canTip
import dev.voidfemme.hone.core.apparatus.carryWhole
import dev.voidfemme.hone.core.apparatus.copyOf
import dev.voidfemme.hone.core.apparatus.freeAll
import dev.voidfemme.hone.core.apparatus.growing
import dev.voidfemme.hone.core.apparatus.jointAt
import dev.voidfemme.hone.core.apparatus.part
import dev.voidfemme.hone.core.apparatus.pieceOf
import dev.voidfemme.hone.core.apparatus.prickPoint
import dev.voidfemme.hone.core.apparatus.redTipAt
import dev.voidfemme.hone.core.apparatus.restore
import dev.voidfemme.hone.core.apparatus.setBack
import dev.voidfemme.hone.core.apparatus.stance
import dev.voidfemme.hone.core.apparatus.state
import dev.voidfemme.hone.core.apparatus.tip
import dev.voidfemme.hone.core.apparatus.tuckLegs
import kotlin.math.hypot

/**
 * The gestures that were changed on the gesture map ([GestureMap], an experiment: [Trial.MAP]). A press on a part whose
 * gestures are all as they came goes on to the instruments untouched. On any other, nothing happens until it is clear
 * which gesture it is; then what the map says is done, by the instruments' own means, as if the hand had been where that is done.
 */
class Hands(private val page: HonePage) {
    private val chain get() = page.pivots.chain
    private var map: GestureMap? = null
    private val pivots = PivotPress(); private val tools = HashMap<ApparatusLayer, ToolPress>()

    fun turn(m: GestureMap?) {
        map = m?.takeIf { it != GestureMap.START }
        if (map == null) { locked.clear(); measured.clear() }
        page.pivots.changed = if (map != null) pivots::touch else null; page.pivots.pressed = { pivots.down }
        for (t in page.tools) { val p = tools.getOrPut(t) { ToolPress(t) }; t.changed = if (map != null) p::touch else null; t.pressed = { p.down } }
    }

    // ---------------------------------------------------------------- one press, whatever it is on

    /** Where a press is: what it is on, and what that is doing. */
    private open class On(val stance: Stance, val part: GesturePart, val piece: ChainPivot?, val mark: Any? = null)

    private abstract inner class Press(val view: View, val apparatus: Boolean) {
        private val d = view.resources.displayMetrics.density
        private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
        /** A press is this one's, until it lifts. */
        var down = false; private set
        private var id = -1; private var second = -1; private var spread = 0f
        protected var from = Vec2.Zero; protected var pen = false; protected var on: On? = null
        private var acts: Map<Gesture, GestureAct?> = emptyMap()
        /** What follows the hand now. */
        protected var running: GestureAct? = null
        private var spent = false
        private var speed: VelocityTracker? = null
        private val hold = Runnable { if (down && running == null && !spent) acts[Gesture.HOLD]?.let { act(it) } }

        protected fun at(e: MotionEvent, i: Int) = Vec2(e.getX(i) / d, e.getY(i) / d)
        abstract fun under(at: Vec2, pen: Boolean): On?
        /** Starts something that follows the hand. [e]'s pointer [i]. Whether it could. */
        abstract fun begin(a: GestureAct, e: MotionEvent, i: Int): Boolean
        /** The hand moved, or was let go: whether the instrument's own touch takes it from here. */
        abstract fun go(e: MotionEvent, i: Int): Boolean
        abstract fun end(e: MotionEvent, cancel: Boolean, flick: GestureAct?): Boolean
        abstract fun once(a: GestureAct): Boolean
        abstract fun begun()
        protected var grows: ((Float) -> Unit)? = null

        /** Null: not this one's. */
        fun touch(e: MotionEvent): Boolean? {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) return press(e)
            if (!down) return null
            speed?.addMovement(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (pen || second >= 0 || running != null || spent) return true
                    val a = acts[Gesture.TWO] ?: return true; second = e.getPointerId(e.actionIndex); view.removeCallbacks(hold)
                    val i = e.findPointerIndex(id).takeIf { it >= 0 } ?: return true
                    spread = hypot(e.getX(i) - e.getX(e.actionIndex), e.getY(i) - e.getY(e.actionIndex)); from = at(e, i); start(a, e, i); return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (second >= 0) {
                        val i = e.findPointerIndex(id); val j = e.findPointerIndex(second)
                        if (i >= 0 && j >= 0 && spread > 1f) grows?.invoke(hypot(e.getX(i) - e.getX(j), e.getY(i) - e.getY(j)) / spread)
                        return true
                    }
                    val i = e.findPointerIndex(id); if (i < 0 || spent) return true
                    if (running == null) {
                        if (hypot(e.getX(i) - from.x * d, e.getY(i) - from.y * d) <= slop) return true
                        view.removeCallbacks(hold)
                        val a = acts[if (pen) Gesture.PEN else Gesture.DRAG]?.takeIf { it.runs || it == GestureAct.TIP }
                        if (a == null || !start(a, e, i)) { if (acts[Gesture.FLICK] == null || pen) spent = true; if (running == null) return true }
                    }
                    grows?.let { g -> val c = middle() ?: from; val r = from.distanceTo(c); g(if (r > 4f) at(e, i).distanceTo(c) / r else 1f + (at(e, i).x - from.x) / 200f); return true }
                    return if (go(e, i)) null else true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val gone = e.getPointerId(e.actionIndex)
                    if (gone != id && gone != second) return true
                    if (second >= 0) { grows = null; second = -1; finish(); spent = true; if (gone == id) id = -1; return true }
                    return lift(e, false)
                }
                MotionEvent.ACTION_UP -> return lift(e, false)
                MotionEvent.ACTION_CANCEL -> return lift(e, true)
            }
            return true
        }
        /** Round what a hand makes it larger. */
        abstract fun middle(): Vec2?

        private fun press(e: MotionEvent): Boolean? {
            down = false; running = null; spent = false; second = -1; grows = null; view.removeCallbacks(hold)
            val m = map ?: return null
            pen = when (e.getToolType(0)) { MotionEvent.TOOL_TYPE_ERASER -> return null; MotionEvent.TOOL_TYPE_STYLUS -> true; else -> false }
            from = at(e, 0); val o = under(from, pen) ?: return null; on = o
            val all = if (pen) listOf(Gesture.PEN) else Gesture.entries - Gesture.PEN
            fun spot(g: Gesture) = GestureSpot(apparatus, o.stance, o.part, g)
            if (all.none { m.changed(spot(it)) } && o.piece?.id !in locked) return null
            acts = all.associateWith { m.act(spot(it)) }
            // nothing there any more: it is as if the part weren't there, and the page has the press
            if (acts.values.all { it == null }) return false
            down = true; id = e.getPointerId(0)
            speed?.recycle(); speed = VelocityTracker.obtain().also { it.addMovement(e) }
            view.parent?.requestDisallowInterceptTouchEvent(true)
            begun()
            if (acts[Gesture.HOLD] != null) view.postDelayed(hold, HOLD)
            return true
        }

        private fun start(a: GestureAct, e: MotionEvent, i: Int): Boolean {
            if (a.kind == GestureAct.Kind.PLACE && on?.piece?.id in locked) { wrong("It is locked. ${undoing(GestureAct.LOCK)}"); spent = true; return false }
            if (!begin(a, e, i)) { spent = true; no(a); return false }
            running = a; return true
        }
        private fun undoing(a: GestureAct): String { val g = acts.entries.firstOrNull { it.value == a }?.key; return if (g != null) "The same ${g.word} frees it." else "Lock it again to free it." }

        private fun act(a: GestureAct) {
            // tipping goes on with the finger that held it there
            if (a == GestureAct.TIP && !pen) { val p = on?.piece; if (p != null && page.pivots.tipping?.seize(p, from) == true) running = a else { spent = true; no(a) }; return }
            spent = true; if (once(a)) { page.feel?.cue(Cue(CueKind.RATIO, listOf(1.0))); done() } else no(a)
        }
        /** The hand is off, and so what it did can be taken back. */
        private fun done() { page.pivots.onChanged?.invoke(); page.pivots.apparatusMoved(); page.pivots.wake(); page.tools.forEach { it.wake() } }
        private fun finish() { val r = running; running = null; if (r != null) done() }

        private fun lift(e: MotionEvent, cancel: Boolean): Boolean? {
            view.removeCallbacks(hold); down = false
            val v = speed?.let { it.computeCurrentVelocity(1000); if (id >= 0) Vec2(it.getXVelocity(id) / d, it.getYVelocity(id) / d) else Vec2.Zero } ?: Vec2.Zero
            speed?.recycle(); speed = null
            if (id < 0) return true
            val i = e.findPointerIndex(id).coerceAtLeast(0); val far = hypot(e.getX(i) - from.x * d, e.getY(i) - from.y * d) > slop
            val least = page.settings.flickHomeSpeed.takeIf { it > 0f } ?: QUICK
            val flick = acts[Gesture.FLICK]?.takeIf { !cancel && !pen && far && v.length() >= least && (it != GestureAct.HOME || page.settings.flickHomeSpeed > 0f && homeward(v)) }
            if (running != null) {
                val r = running
                if (r == GestureAct.TIP) { page.pivots.tipping?.lifted(cancel); running = null; done(); return true }
                val on = end(e, cancel, flick); grows = null; running = null
                if (flick != null) act(flick) else if (!on) done()
                return if (on) null else true
            }
            if (cancel) return true
            if (flick != null) act(flick)
            else if (!far && !spent) acts[if (pen) Gesture.PEN else Gesture.TAP]?.let { a -> if (!a.runs) act(a) }
            return true
        }
        /** Whether a flick that fast goes to where this instrument is kept. */
        abstract fun homeward(v: Vec2): Boolean
        protected fun near(v: Vec2, way: Vec2) = way.length() > 1f && v.dot(way) / (v.length() * way.length()) >= kotlin.math.cos(Math.toRadians(dev.voidfemme.hone.core.apparatus.ApparatusConfig.FLICK_HOME_CONE_DEGREES.toDouble())).toFloat()
        protected fun spotNow(): PointF = PointF(from.x * d, from.y * d)
        private fun wrong(s: String) = page.host.say(s).also { page.feel?.cue(Cue(CueKind.PART)) }
        private fun no(a: GestureAct) = wrong(said ?: "It can't ${a.word} here.").also { said = null }
        /** Why not, when there is more to say. */
        protected var said: String? = null

        // ---------- what a piece of a chain does, a pivot or the apparatus ----------

        protected fun onPiece(a: GestureAct, p: ChainPivot): Boolean = when (a) {
            GestureAct.PART -> when (val m = on?.mark) { is PivotChain.Link -> { chain.part(m); true }; is PivotChain.Joint -> { chain.part(m); true }; else -> chain.freeAll(p) }.also { if (it) page.host.say("Taken apart") }
            GestureAct.TURN -> if (chain.isGear(p)) { chain.flip(p); page.host.say(if (p.reverse) "Turns against the first pivot" else "Turns with the first pivot"); true } else { said = "The first pivot leads: the others turn with it or against it."; false }
            GestureAct.ROD -> if (chain.inRods(p)) { page.host.say(chain.turnHold(p) + "."); true } else false
            GestureAct.TYPE -> if (chain.isGear(p)) { page.pivots.onNumberTap?.invoke(p); true } else { said = "The first pivot leads, so it has no speed of its own."; false }
            GestureAct.LOOSE -> chain.leadOf(p).let { l -> if (chain.isString(l)) { chain.loosen(l); page.host.say("The string is loose: the pen's next touch sets its length"); true } else false }
            else -> false
        }
    }

    // ---------------------------------------------------------------- pivots

    private inner class PivotPress : Press(page.pivots, false) {
        private val layer get() = page.pivots
        private var was = chain.state(); private var dot = Vec2.Zero
        private var growing: Growing? = null

        override fun under(at: Vec2, pen: Boolean): On? {
            val r = layer.pageRect()?.takeIf { it.contains(at.x * page.density, at.y * page.density) } ?: return null
            if (layer.supplyRect()?.contains(at.x * page.density, at.y * page.density) == true || page.shelfRect()?.contains(at.x * page.density, at.y * page.density) == true || r.isEmpty) return null
            if (!pen && layer.edge?.tap(at) != null) return null
            fun on(p: ChainPivot?, part: GesturePart, mark: Any? = null) = p?.takeIf { it.guest == null }?.let { q -> chain.stance(q)?.let { On(it, part, q, mark) } }
            val hit = chain.hit(at)
            if (pen) return when {
                hit?.part == PivotChain.Part.DOT && !chain.railBeats(hit.piece, at) -> on(hit.piece, GesturePart.DOT)
                hit?.part == PivotChain.Part.TRIANGLE -> on(hit.piece, GesturePart.ARROW)
                else -> on(line(at), GesturePart.CURVE)
            }
            if (hit != null && hit.part != PivotChain.Part.RING) return on(hit.piece, if (hit.part == PivotChain.Part.DOT) GesturePart.DOT else GesturePart.ARROW)
            layer.numberAt(at)?.let { return on(it, GesturePart.RING) }
            if (layer.tapOn?.invoke(at) != null) return null
            chain.linkAt(at)?.let { return on(chain.byId(it.from), GesturePart.MARK, it) }
            chain.jointAt(at)?.let { return on(chain.byId(it.from), GesturePart.MARK, it) }
            if (hit != null) return on(hit.piece, GesturePart.RING)
            chain.armAt(at)?.takeIf { chain.stringAt(at) == null }?.let { return on(it, GesturePart.ARM) }
            return on(line(at), GesturePart.CURVE)
        }
        private fun line(at: Vec2): ChainPivot? = chain.stringAt(at) ?: chain.gripAt(at)?.lead ?: chain.railAt(at)?.let { chain.byId(it) }

        override fun begun() { was = chain.state(); dot = on!!.piece!!.centre.target }
        override fun middle() = on?.piece?.centre?.target
        override fun begin(a: GestureAct, e: MotionEvent, i: Int): Boolean {
            val p = on?.piece ?: return false; fun grab(g: PivotLayer.Grip) = layer.grab(p, g, e, i, from)
            layer.flicksOff = true
            return when (a) {
                GestureAct.CARRY -> grab(PivotLayer.Grip.DOT)
                GestureAct.AIM -> grab(PivotLayer.Grip.ARROW)
                GestureAct.SPEED -> if (chain.isGear(p)) grab(PivotLayer.Grip.RING) else { said = "The first pivot leads, so it has no speed of its own."; false }
                GestureAct.WHOLE -> grab(PivotLayer.Grip.ALL)
                GestureAct.DRAW -> grab(PivotLayer.Grip.LINE)
                GestureAct.TIP -> layer.tipping?.seize(p, from) == true
                GestureAct.GROW -> chain.growing(p)?.let { g -> growing = g; grows = { k -> g.to(k); layer.wake() }; true } ?: false.also { said = "Something it is joined to keeps its size." }
                else -> false
            }
        }
        override fun go(e: MotionEvent, i: Int): Boolean { if (running == GestureAct.TIP) { layer.tipping?.moved(at(e, i), true); return false }; return grows == null }
        override fun end(e: MotionEvent, cancel: Boolean, flick: GestureAct?): Boolean {
            growing = null
            if (grows != null) return false
            layer.post { layer.flicksOff = false }
            if (flick == null) return true
            // it was a flick, not a drag: what the drag did on the way is taken back first
            layer.letGo(); val p = on?.piece; if (flick != GestureAct.HOME || p != null && chain.byId(p.id) == null) { chain.restore(was); chain.settleNow() }
            return false
        }
        override fun homeward(v: Vec2) = layer.homeFrom(on?.piece?.centre?.value ?: from)?.let { near(v, it) } == true

        override fun once(a: GestureAct): Boolean {
            val p = on?.piece?.let { chain.byId(it.id) } ?: return false
            return when (a) {
                GestureAct.HOME -> { locked -= p.id; measured -= p.id; layer.flyHome(p, dot); true }
                GestureAct.TUCK -> { chain.setBack(p); page.host.say("Back as it came out"); true }
                GestureAct.TIP -> if (chain.canTip(p)) { chain.tip(p, Tilt.next(p.tilt)); page.host.say(Tilt.words(p.tilt)); true } else false
                GestureAct.FOLD -> { page.trials.machines.foldNow(p); true }
                GestureAct.COPY -> { chain.copyOf(p, Vec2(28f, 28f)); page.host.say("Another one like it"); true }
                GestureAct.LOCK -> { if (!locked.remove(p.id)) { locked += p.id; page.host.say("Locked. The pen still draws with it.") } else page.host.say("Free again"); true }
                GestureAct.NUMBERS -> { if (!measured.remove(p.id)) measured += p.id; true }
                else -> onPiece(a, p)
            }
        }
    }

    // ---------------------------------------------------------------- the apparatus

    private inner class ToolPress(private val t: ApparatusLayer) : Press(t, true) {
        private val engine: ApparatusEngine get() = t.engine
        private var off = Vec2.Zero; private var whole: Carry? = null; private var was: ApparatusEngine.Place? = null

        override fun under(at: Vec2, pen: Boolean): On? {
            val e = engine; val piece = chain.pieceOf(e)
            val stance = when (e.mode) { Mode.C -> Stance.SWING; Mode.D -> Stance.TRACK; Mode.B, Mode.B1 -> piece?.let { chain.stance(it) }?.takeIf { it in Stance.joined } ?: if (e.mode == Mode.B1) Stance.CALIPERS else Stance.ALONE; else -> return null }
            if (e.redTipAt(at) != null && pen) return On(stance, GesturePart.TIPS, piece)
            if (!pen && t.onReadout(at.x * page.density, at.y * page.density)) return On(stance, GesturePart.LINE, piece)
            val hit = e.hitTest(at, if (pen) InputDevice.STYLUS else InputDevice.TOUCH) ?: return null
            return On(stance, when (hit) {
                DragTarget.PIVOT -> GesturePart.DOT; DragTarget.TRIANGLE -> GesturePart.ARROW
                else -> if (e.redTipAt(at) != null) GesturePart.TIPS else if (e.hitTest(at, InputDevice.TOUCH, lines = false) == null) GesturePart.LINE else GesturePart.LEGS
            }, piece)
        }

        override fun begun() { was = engine.place() }
        override fun middle() = engine.pivot.target
        /** Somewhere on its [part] that a hand can take hold of. */
        private fun hold(part: DragTarget, d: InputDevice): Vec2? {
            val pose = engine.currentPose(); val spots = when (part) {
                DragTarget.PIVOT -> listOf(pose.pivot)
                DragTarget.TRIANGLE -> { val v = engine.kin.triangleVertices(pose); val m = v.reduce { a, b -> a + b } / v.size.toFloat(); listOf(m) + v.map { m.lerp(it, 0.8f) } + v }
                DragTarget.BAR0, DragTarget.BAR1 -> { val v = engine.barPolygon(if (part == DragTarget.BAR0) 0 else 1, pose); val m = v.reduce { a, b -> a + b } / v.size.toFloat(); listOf(m) + v.map { m.lerp(it, 0.8f) } }
                else -> emptyList()
            }
            return spots.firstOrNull { engine.hitTest(it, d) == part }
        }
        private fun take(part: DragTarget, d: InputDevice): Boolean { val h = hold(part, d) ?: return false; off = h - from; return engine.pointerDown(h, d) }
        override fun begin(a: GestureAct, e: MotionEvent, i: Int): Boolean {
            off = Vec2.Zero; whole = null
            val finger = InputDevice.TOUCH; val stylus = InputDevice.STYLUS
            return when (a) {
                GestureAct.CARRY -> { engine.carries = true; take(DragTarget.PIVOT, finger).also { if (!it) engine.carries = false } }
                GestureAct.ALONG, GestureAct.SWING, GestureAct.TRACK -> take(DragTarget.PIVOT, finger)
                GestureAct.AIM -> take(DragTarget.TRIANGLE, finger)
                GestureAct.DRAW -> { if (!engine.arrowOut) said = "Its arrow is in. Pull it out first."; engine.arrowOut && take(DragTarget.TRIANGLE, stylus) }
                GestureAct.COPIES -> { if (!engine.compass) said = "Its arrow is in. Pull it out first."; engine.compass && take(DragTarget.PIVOT, stylus) }
                GestureAct.ARC, GestureAct.RULE -> take(DragTarget.PIVOT, stylus)
                GestureAct.LEG -> {
                    // the leg that was pressed, or the one on the side the hand sets off to
                    val hit = engine.hitTest(from, finger).takeIf { it == DragTarget.BAR0 || it == DragTarget.BAR1 }
                    if (hit != null) engine.pointerDown(from, finger) else { val v = at(e, i) - from; val c = engine.pivot.value; fun mid(k: Int) = engine.barPolygon(k).let { l -> l.reduce { x, y -> x + y } / l.size.toFloat() } - c
                        val k = if (mid(0).normalized().dot(v) >= mid(1).normalized().dot(v)) DragTarget.BAR0 else DragTarget.BAR1; take(k, finger) }
                }
                GestureAct.SIZE -> engine.beginResize()?.let { r -> grows = { k -> engine.resizeTo(r, k); t.wake() }; true } ?: false
                GestureAct.WHOLE -> on?.piece?.let { chain.carryWhole(it, from) }?.let { whole = it; true } ?: false
                GestureAct.SPEED, GestureAct.TIP, GestureAct.GROW -> false
                else -> false
            }
        }
        override fun go(e: MotionEvent, i: Int): Boolean {
            val w = whole
            if (w != null) { w.move(at(e, i)); page.pivots.together?.invoke(); page.pivots.wake() }
            else { for (h in 0 until e.historySize) engine.pointerMove(Vec2(e.getHistoricalX(i, h) / page.density, e.getHistoricalY(i, h) / page.density) + off); engine.pointerMove(at(e, i) + off) }
            t.wake(); return false
        }
        override fun end(e: MotionEvent, cancel: Boolean, flick: GestureAct?): Boolean {
            if (grows != null) engine.evaluateState() else if (whole == null) { if (cancel || flick != null) engine.cancelPointer() else engine.pointerUp() }
            engine.carries = false; whole = null
            if (flick != null && flick != GestureAct.HOME) was?.let { engine.glideTo(it) }
            t.wake(); return false
        }
        override fun homeward(v: Vec2) = engine.homeFrom()?.let { near(v, it) } == true

        override fun once(a: GestureAct): Boolean {
            when (a) {
                GestureAct.HOME -> t.foldAway()
                GestureAct.TUCK -> { val h = engine.currentPose().pivot; engine.cursorEnabled = false; if (!engine.pointerDown(h, InputDevice.TOUCH)) return false; engine.pointerUp() }
                GestureAct.LEGS_IN -> engine.tuckLegs()
                GestureAct.MENU -> { val h = engine.currentPose().pivot; t.onApparatusHold?.invoke(PointF(h.x * page.density, h.y * page.density)) ?: return false }
                GestureAct.WIDTH -> t.onReadoutTap?.invoke() ?: return false
                GestureAct.PRICK -> { val i = (0..1).minByOrNull { engine.prickPoint(it).distanceTo(from) }!!; t.onPrick?.invoke(i) ?: return false }
                else -> return on?.piece?.let { onPiece(a, it) } == true
            }
            t.wake(); return true
        }
    }

    // ---------------------------------------------------------------- what only the map can ask for

    private val locked = HashSet<Int>(); private val measured = HashSet<Int>()
    /** Something of theirs shows. */
    val shows get() = map != null
    fun isLocked(p: ChainPivot) = p.id in locked
    /** What is written beside [p]: how far its arrow reaches, and which way, or null. */
    fun numbers(p: ChainPivot): String? = if (p.id !in measured) null else if (p.folded) "arrow in" else "${page.caliperLength(chain.radius(p) * page.density)}, ${Math.floorMod(-Math.round(Math.toDegrees(chain.angle(p).toDouble())).toInt(), 360)}°"

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; textAlign = Paint.Align.CENTER }
    fun draw(c: Canvas) {
        if (locked.isEmpty() && measured.isEmpty()) return
        line.color = HexColor.withAlpha(Ui.theme.text, 0xff); word.color = line.color; word.typeface = Ui.sans
        for (p in chain.pivots) {
            val o = p.centre.value; if (!page.pins.sees(o)) continue
            // locked: its dot is boxed in
            if (p.id in locked) { val r = PivotChain.DOT_RADIUS + 4f; c.drawRect(o.x - r, o.y - r, o.x + r, o.y + r, line) }
            // on the side its arrow doesn't point to
            numbers(p)?.let { s -> val up = kotlin.math.sin(chain.angle(p)) > 0f; c.drawText(s, o.x, if (up) o.y - PivotChain.DOT_RADIUS - 16f else o.y + PivotChain.DOT_RADIUS + (if (chain.isGear(p)) 32f else 16f) - word.ascent(), word) }
        }
    }

    private companion object {
        /** How long a finger rests for a hold, ms. */
        const val HOLD = 450L
        /** A flick is at least this fast, dp a second, where the setting has turned flicking home off. */
        const val QUICK = 1200f
    }
}

package dev.voidfemme.hone.core.apparatus.tutorial

import dev.voidfemme.hone.core.apparatus.ApparatusConfig
import dev.voidfemme.hone.core.apparatus.InputDevice
import dev.voidfemme.hone.core.apparatus.LineSnapper
import dev.voidfemme.hone.core.apparatus.Mode
import dev.voidfemme.hone.core.apparatus.PivotChain
import dev.voidfemme.hone.core.apparatus.Vec2
import kotlin.math.PI
import kotlin.math.abs

/**
 * Every lesson and step, in order. This is the one file to change when the apparatus changes:
 * a new component gets a step here (with a goal the engine checks and a demo that meets it).
 */
object Lessons {
    private val open = setOf(Mode.B, Mode.B1, Mode.C, Mode.D)

    /** 5 cm, the calipers' practice width. */
    const val MEASURE_MM = 50.0
    const val MEASURE_TOLERANCE_MM = 1.0

    val firstMinute = Lesson("first", "First minute", Stamp.DOT, listOf(
        Step("first.unfold", setOf(Feature.UNFOLD), "Unfold",
            "Drag the red dot out of the tray onto the page.",
            goal = { o, _ -> o.mode in open && o.engine.unfold.target >= 0.5f },
            demo = { deploy() }),
        Step("first.write", setOf(Feature.PAGE_WRITING), "Write a word",
            "Write any word on the page, under the apparatus.", pen = true,
            fingerHint = "Write any word on the page with one finger.",
            goal = { o, _ -> o.any<Event.PageStroke>() || o.any<Event.Ink>() },
            demo = { pageStroke() }),
        Step("first.cursor", setOf(Feature.CURSOR), "Cursor and back",
            "Tap the red dot: it becomes the text cursor. Tap the cursor to bring the apparatus back.",
            goal = { o, m -> if (o.any<Event.CursorIn>()) m.mark("in"); m.has("in") && o.any<Event.CursorOut>() },
            demo = { tap(pivot); tap(pivot) }),
        Step("first.flick", setOf(Feature.FLICK_HOME), "Flick it home",
            "Take the apparatus out, then flick the red dot toward the tray: it flies home.",
            goal = { o, _ -> o.any<Event.FlickHome>() },
            demo = { if (engine.mode == Mode.A) deploy(); flickHome() }),
    ))

    val calipers = Lesson("calipers", "Calipers", Stamp.BAR, listOf(
        Step("calipers.open", setOf(Feature.CALIPERS), "Open the legs",
            "Unfold the apparatus, then pull a leg out sideways.",
            goal = { o, _ -> o.mode == Mode.B1 },
            demo = { if (engine.mode == Mode.A) deploy(); pullLeg(1, 40f) }),
        Step("calipers.measure", setOf(Feature.MEASURE), "Measure 5 cm",
            "Open the legs until the reading on the line says 5 cm, then let go.",
            reading = { o -> o.widthMm?.let { abs(it - MEASURE_MM) } },
            goal = { o, _ -> !o.engine.isHeld && o.widthMm?.let { abs(it - MEASURE_MM) <= MEASURE_TOLERANCE_MM } == true },
            demo = {
                // by hand, reading tip to tip as the reading on the line does
                repeat(4) {
                    val now = engine.tipGap(engine.targetPose())
                    val want = (MEASURE_MM / mmPerUnit).toFloat()
                    if (abs(now - want) * mmPerUnit > 0.3) pullLeg(1, want - now)
                }
            }),
        Step("calipers.typed", setOf(Feature.TYPED_WIDTH), "Type a width",
            "Tap the reading and type a width, like 3 cm. The legs open to it.",
            // the typed width (tip to tip, as the app sets it); met once the legs are there, which can be a
            // few frames later when typing brought the apparatus out of the tray first
            goal = { o, m ->
                o.events.filterIsInstance<Event.WidthTyped>().lastOrNull()?.let { m.value = it.gap }
                val want = m.value
                val now = o.caliperGap
                want != null && now != null && !o.engine.isHeld && abs(now - want) < 1f
            },
            demo = {
                // what the app's Set does: the tip-to-tip width, then the width it got noted
                val want = (30.0 / mmPerUnit).toFloat()
                val got = engine.setTipGap(want); tracker.note(Event.WidthTyped(got)); settle()
            }),
        Step("calipers.close", setOf(Feature.CLOSE), "Close them",
            "Push both legs back in until they close.",
            goal = { o, m -> if (o.mode == Mode.B1) m.mark("open"); m.has("open") && o.mode == Mode.B && !o.engine.isHeld },
            demo = { pullLeg(1, -200f); pullLeg(0, -200f) }),
        Step("calipers.resize", setOf(Feature.RESIZE), "Make it bigger",
            "Put two fingers on the apparatus and pinch it bigger or smaller.",
            goal = { o, _ -> abs(o.engine.scale.target - 1f) > 0.05f },
            demo = { engine.beginResize()?.let { engine.resizeTo(it, 1.25f) }; settle() }),
    ))

    val compass = Lesson("compass", "Compass", Stamp.TRIANGLE, listOf(
        Step("compass.arrow", setOf(Feature.TRIANGLE), "Pull the arrow out",
            "Unfold the apparatus, then drag the triangle away from the red dot.",
            goal = { o, _ -> o.engine.compass },
            demo = { if (engine.mode == Mode.A) deploy(); val t = tip(); drag(t, t + (t - pivot).normalized() * 90f) }),
        Step("compass.circle", setOf(Feature.COMPASS_CIRCLE), "Draw a circle",
            "Put the pen on the triangle and go once round the red dot.", pen = true,
            reading = { o -> o.events.filterIsInstance<Event.Ink>().lastOrNull()?.points?.let { p -> p.first().distanceTo(p.last()) * o.mmPerUnit } },
            goal = { o, _ -> o.any<Event.Ink> { sweepDegrees(it.points, it.pivot) >= 350.0 } },
            demo = {
                val c = pivot; val t = tip(); val r = t.distanceTo(c); val a0 = (t - c).angle()
                dragPath(t, (1..120).map { k -> c + Vec2.fromAngle(a0 + (2 * PI * k / 118).toFloat()) * r }, InputDevice.STYLUS)
            }),
        Step("compass.snap", setOf(Feature.SNAP), "Land on a crossing",
            "Draw two lines that cross. Carry the red ring over the crossing: it settles there.",
            goal = { o, _ -> o.engine.snapped?.kind == LineSnapper.SnapKind.CROSSING },
            demo = {
                val x = pivot + Vec2(120f, 30f)
                engine.snapper = { at, reach -> if (at.distanceTo(x) <= reach) LineSnapper.Snap(x.x, x.y, LineSnapper.SnapKind.CROSSING) else null }
                drag(pivot, x)
                engine.snapper = null
            }),
        Step("compass.copy", setOf(Feature.TIP_COPY), "Draw twice",
            "With the arrow out, draw with the pen on the red ring: the tip draws the same line beside it.", pen = true,
            goal = { o, _ -> o.any<Event.TipCopy>() },
            demo = { drag(pivot, pivot + Vec2(-80f, 60f), InputDevice.STYLUS) }),
    ))

    val wall = Lesson("wall", "The wall", Stamp.SQUARE, listOf(
        Step("wall.anchor", setOf(Feature.WALL_ANCHOR, Feature.OUTER_FACES), "Lean on the wall",
            "Pull one leg out until it rests on the page's edge. The red line marks the face on the wall.",
            goal = { o, _ -> (o.mode == Mode.C || o.mode == Mode.D) && o.engine.outerFacesMarked },
            demo = { if (engine.mode == Mode.A) deploy(); val g = legGrab(1); drag(g, g + legOut(1) * 1200f) }),
        Step("wall.arc", setOf(Feature.WALL_ARC), "Draw an arc",
            "With a leg on the wall, draw with the pen on the red dot: it swings round the leg's foot.", pen = true,
            goal = { o, _ -> o.any<Event.Ink> { it.mode == Mode.C && it.points.size >= 5 } },
            demo = { drag(pivot, pivot + Vec2(0f, 120f), InputDevice.STYLUS) }),
        Step("wall.both", setOf(Feature.TWO_WALLS), "Both walls",
            "Pull the other leg out to the opposite edge.",
            goal = { o, _ -> o.mode == Mode.D },
            demo = { val g = legGrab(0); drag(g, g + legOut(0) * 1200f) }),
        Step("wall.line", setOf(Feature.RULED_LINE), "Rule a line",
            "Draw with the pen on the red dot: it slides between the walls in a straight line.", pen = true,
            reading = { o -> o.events.filterIsInstance<Event.Ink>().lastOrNull()?.let { straightness(it.points) * o.mmPerUnit } },
            readingUnit = "mm off straight",
            goal = { o, _ -> o.any<Event.Ink> { it.mode == Mode.D && it.points.size >= 5 } },
            demo = { drag(pivot, pivot + Vec2(-150f, 80f), InputDevice.STYLUS) }),
        Step("wall.lineoff", setOf(Feature.LINE_PULL), "Pull off by the line",
            "Put a finger on the thin line between the red dot and a leg, and pull it toward the middle. The leg lets go of the wall.",
            goal = { o, _ -> o.any<Event.LetGo> { it.byLine } },
            demo = {
                val from = engine.contactPoint(1).lerp(pivot, 0.4f)
                drag(from, from + (pivot - engine.contactPoint(1)).normalized() * (ApparatusConfig.ANCHOR_RELEASE_PULL + 25f))
            }),
    ))

    val pivots = Lesson("pivots", "Pivots", Stamp.RING, listOf(
        Step("pivots.place", setOf(Feature.PIVOT_PLACE), "Place two pivots",
            "Drag two pivots out of the well in the tray onto the page.",
            goal = { o, _ -> (o.chain?.pivots?.size ?: 0) >= 2 },
            demo = {
                chain.add(middle + Vec2(-160f, 0f), angle = 0f, length = 100f)
                chain.add(middle, angle = PI.toFloat(), length = 30f)
                chain.settleNow(); frame()
            }),
        Step("pivots.kiss", setOf(Feature.PIVOT_MEET), "Tip to tip",
            "Drag one triangle's tip onto the other's. They click together.",
            goal = { o, _ -> o.chain?.joints()?.any { it.to != PivotChain.HOST } == true },
            demo = {
                val (a, b) = chain.pivots.takeLast(2)
                chain.beginDrag(chain.tip(b))?.move(chain.tip(a) + Vec2(3f, 3f))
                chain.settleNow(); frame()
            }),
        Step("pivots.ride", setOf(Feature.COMPOUND_CURVE), "One smooth curve",
            "Draw along one circle with the pen and carry on past the meeting: the line goes on round the other.", pen = true,
            goal = { o, _ -> o.any<Event.Ride> { r -> r.path.distinct().size >= 2 } },
            demo = {
                val j = chain.joints().first { it.to != PivotChain.HOST }
                val a = chain.byId(j.to)!!; val b = chain.byId(j.from)!!
                val ca = chain.centre(a); val ra = chain.radius(a); val cb = chain.centre(b); val rb = chain.radius(b)
                val start = (j.at - ca).angle(); val bStart = (j.at - cb).angle()
                val pen = (60 downTo 2 step 2).map { ca + Vec2.fromAngle(start - it * PI.toFloat() / 180f) * (ra + 2f) } +
                    (2..80 step 2).map { cb + Vec2.fromAngle(bStart - it * PI.toFloat() / 180f) * (rb - 2f) }
                val ride = chain.startRide(pen.first())
                if (ride != null) { for (p in pen.drop(1)) ride.move(p); tracker.note(Event.Ride(ride.path.toList())) }
                frame()
            }),
        Step("pivots.host", setOf(Feature.APPARATUS_PIVOT), "The apparatus is a pivot too",
            "Pull the apparatus's arrow out, then bring a pivot's tip to the apparatus's tip.",
            goal = { o, _ -> o.chain?.hostJoined == true },
            demo = {
                if (engine.mode == Mode.A) deploy()
                if (!engine.compass) { val t = tip(); drag(t, t + (t - pivot).normalized() * 90f) }
                val c = chain.add(tip() + Vec2(60f, 0f), angle = PI.toFloat(), length = 30f)
                chain.settleNow(); frame()
                chain.aim(c, tip() + Vec2(2f, 2f))
                chain.settleNow(); frame()
            }),
    ))

    val gears = Lesson("gears", "Gears and string", Stamp.DOT, listOf(
        Step("gears.link", setOf(Feature.PIVOT_LINK), "Tip on a dot",
            "Drag one pivot's triangle until its tip is on another pivot's red dot. They link.",
            goal = { o, _ -> o.chain?.let { c -> c.leads().any { !c.isString(it) } } == true },
            demo = {
                val a = chain.add(middle + Vec2(-160f, 160f), angle = 0f, length = 60f)
                val b = chain.add(middle + Vec2(-40f, 160f), angle = 0f, length = 50f)
                chain.settleNow(); frame()
                chain.beginDrag(chain.tip(a) - Vec2(2f, 0f))?.move(chain.centre(b))
                chain.settleNow(); frame()
            }),
        Step("gears.draw", setOf(Feature.GEAR_CURVE), "Let it turn",
            "Go round the first pivot's circle with the pen. The other one turns by itself, and its tip draws.", pen = true,
            goal = { o, _ -> o.any<Event.Ride> { it.path.size == 1 } && o.chain?.let { c -> c.leads().any { !c.isString(it) } } == true },
            demo = {
                val a = chain.leads().first { !chain.isString(it) }
                val c = chain.leadCircle(a)!!
                val pen = (0..365 step 5).map { c.c + Vec2.fromAngle(it * PI.toFloat() / 180f) * c.r }
                val ride = chain.startLinkedRide(pen.first())
                if (ride != null) { for (p in pen.drop(1)) ride.move(p); ride.end(); tracker.note(Event.Ride(ride.path)) }
                frame()
            }),
        Step("gears.speed", setOf(Feature.GEAR_SPEED), "Change its speed",
            "Drag the gray ring in or out, or tap the number and type one. The dashed line shows the new curve.",
            goal = { o, _ -> o.chain?.let { c -> c.pivots.any { c.isGear(it) && it.speed != dev.voidfemme.hone.core.apparatus.Speed.ONE } } == true },
            demo = {
                val b = chain.pivots.first { chain.isGear(it) }
                // straight up or down from the dot, clear of the arrows
                val out = Vec2.fromAngle(chain.angle(b)).perpendicular()
                chain.beginDrag(chain.centre(b) + out * chain.ring(b))?.move(chain.centre(b) + out * (chain.radius(b) / 2f))
                chain.settleNow(); frame()
            }),
        Step("gears.string", setOf(Feature.STRING_ELLIPSE), "Pins and string",
            "Push the last arrow all the way into its dot. Then touch the page with the pen: the string goes tight, and you can draw round it.", pen = true,
            goal = { o, _ -> o.chain?.let { c -> c.leads().any { c.string(it) != null } } == true },
            demo = {
                val a = chain.leads().first(); val b = chain.from(a).last()
                chain.beginDrag(chain.tip(b) - (chain.tip(b) - chain.centre(b)).normalized() * 2f)?.move(chain.centre(b))
                chain.settleNow(); frame()
                val mid = (chain.centre(a) + chain.centre(b)) * 0.5f
                chain.startLinkedRide(mid + (chain.centre(b) - mid).perpendicular(), anywhere = true)?.end()
                frame()
            }),
    ))

    val all = listOf(firstMinute, calipers, compass, wall, pivots, gears)
}

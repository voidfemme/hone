package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CleanupTest {

    /** Words with wandering baselines, sizes and slants. */
    private fun messyLine(): List<InkStroke> {
        val texts = listOf("minimum", "lineman", "gamine", "nail", "mule")
        val offsets = listOf(0.0, 9.0, -11.0, 6.0, -4.0)
        val sizes = listOf(40.0, 48.0, 34.0, 44.0, 38.0)
        val slants = listOf(12.0, 22.0, 8.0, 18.0, 15.0)
        var x = 100.0
        return texts.indices.flatMap { i ->
            val st = Fake.Style(originX = x, baseY = 300.0 + offsets[i], xh = sizes[i], slantDeg = slants[i], seed = i, jitter = 0.5)
            x += Fake.normalized(texts[i]).first.maxOf { it.x } * sizes[i] + 55.0
            Fake.word(texts[i], st).strokes
        }
    }

    private fun spread(values: List<Double>) = values.max() - values.min()

    private fun wordMeasures(strokes: List<InkStroke>): List<LineMetrics> {
        val layout = Layout.analyze(strokes)
        return layout.words.map { w -> Metrics.estimate(w.main.map { it.points.vecs() }, 80.0) }
    }

    @Test fun pullsWordsTowardTheAverage() {
        val raw = messyLine()
        val clean = Cleanup.apply(raw, CleanupSettings(baseline = 1.0, slant = 1.0, size = 1.0, smoothing = 0.0, spacing = 1.0))
        val before = wordMeasures(raw)
        val after = wordMeasures(clean)
        val xBase = 100.0
        assertTrue("baseline", spread(after.map { it.baseline.y(xBase) }) < 0.4 * spread(before.map { it.baseline.y(xBase) }))
        assertTrue("size", spread(after.map { it.xHeight }) < 0.5 * spread(before.map { it.xHeight }))
        assertTrue("slant", spread(after.map { it.slant }) < 0.5 * spread(before.map { it.slant }))
    }

    @Test fun zeroStrengthChangesNothing() {
        val raw = messyLine()
        val clean = Cleanup.apply(raw, CleanupSettings(0.0, 0.0, 0.0, 0.0, 0.0, 0.0))
        for ((a, b) in raw.zip(clean)) {
            assertEquals(a.id, b.id)
            for ((p, q) in a.points.zip(b.points)) {
                assertEquals(p.x, q.x, 1e-3f); assertEquals(p.y, q.y, 1e-3f)
            }
        }
    }

    @Test fun keepsIdsOrderAndPointCounts() {
        val raw = messyLine()
        val clean = Cleanup.apply(raw, CleanupSettings(smoothing = 1.0, pressure = 1.0))
        assertEquals(raw.map { it.id }, clean.map { it.id })
        assertEquals(raw.map { it.points.size }, clean.map { it.points.size })
        // pressure pulled all the way to the average is flat
        val p = clean.flatMap { s -> s.points.map { it.pressure } }
        assertTrue(p.max() - p.min() < 1e-4)
    }

    @Test fun doodlesAndDrawingsAreUntouched() {
        val raw = messyLine()
        val doodle = Fake.circle(400.0, 280.0, 25.0, mapOf(Tags.KIND to Tags.DOODLE))
        val drawing = Fake.circle(700.0, 600.0, 300.0)
        val clean = Cleanup.apply(raw + doodle + drawing, CleanupSettings(1.0, 1.0, 1.0, 1.0, 1.0, 1.0))
        assertTrue(clean.first { it.id == doodle.id }.points === doodle.points)
        assertTrue(clean.first { it.id == drawing.id }.points === drawing.points)
    }

    @Test fun cautiousWordsOnlyGetSmoothed() {
        val raw = messyLine()
        val layout = Layout.analyze(raw)
        val w = layout.words[1]
        val clean = Cleanup.apply(raw, CleanupSettings(1.0, 1.0, 1.0, 0.0, 0.0), layout, cautious = setOf(w.key))
        val before = raw.first { it.id == w.main[0].id }
        val after = clean.first { it.id == w.main[0].id }
        assertEquals(before.points.map { it.x }, after.points.map { it.x })
    }

    @Test fun slantOffsetExaggerates() {
        val raw = messyLine()
        val target = Cleanup.target(Layout.analyze(raw))!!
        val clean = Cleanup.apply(raw, CleanupSettings(slant = 1.0, baseline = 0.0, size = 0.0, smoothing = 0.0, spacing = 0.0, slantOffsetDeg = 10.0))
        val after = wordMeasures(clean)
        val mean = after.map { Math.toDegrees(it.slant) }.average()
        assertEquals(Math.toDegrees(target.slant) + 10.0, mean, 3.0)
    }

    @Test fun pageWithoutWritingIsReturnedAsIs() {
        val d = Fake.circle(100.0, 100.0, 30.0, mapOf(Tags.KIND to Tags.DOODLE))
        assertTrue(Cleanup.apply(listOf(d), CleanupSettings())[0] === d)
    }

    @Test fun targetsFromHistoryPageAndManual() {
        val page = StyleTarget(40.0, 0.2, 1.2, 0.5)
        val old = StyleTarget(30.0, 0.4, 1.0, 0.4)
        val now = 100L * 86_400_000
        val h = StyleHistory()
        h.record("p1", StyleSample(now, old, 50))
        assertEquals(40.0, Targets.resolve(page, h, TargetChoice(TargetSource.PAGE), now)!!.xHeight, 1e-9)
        assertEquals(30.0, Targets.resolve(page, h, TargetChoice(TargetSource.HISTORY), now)!!.xHeight, 1e-9)
        assertEquals(35.0, Targets.resolve(page, h, TargetChoice(TargetSource.BLEND, 0.5), now)!!.xHeight, 1e-9)
        val manual = Targets.resolve(page, h, TargetChoice(TargetSource.PAGE, manualSlantDeg = 5.0, manualXHeight = 50.0), now)!!
        assertEquals(Math.toRadians(5.0), manual.slant, 1e-9)
        assertEquals(50.0, manual.xHeight, 1e-9)
        // falls back to whatever exists
        assertEquals(40.0, Targets.resolve(page, StyleHistory(), TargetChoice(TargetSource.HISTORY), now)!!.xHeight, 1e-9)
        assertEquals(null, Targets.resolve(null, null, TargetChoice(), now))
    }

    @Test fun historyFavoursRecentPagesAndReplacesRewrites() {
        val day = 86_400_000L
        val now = 400 * day
        val h = StyleHistory()
        h.record("old", StyleSample(now - 60 * day, StyleTarget(20.0, 0.0, 1.0, 0.5), 10))
        h.record("new", StyleSample(now, StyleTarget(40.0, 0.0, 1.0, 0.5), 10))
        // 60 days at a 30-day half-life: the old page counts a quarter
        assertEquals((20.0 * 0.25 + 40.0) / 1.25, h.average(now, 30.0)!!.xHeight, 1e-6)
        h.record("new", StyleSample(now, StyleTarget(44.0, 0.0, 1.0, 0.5), 10))
        assertEquals(2, h.samples.size)
        val back = StyleHistory.fromTsv(h.toTsv())
        assertEquals(h.average(now, 30.0)!!.xHeight, back.average(now, 30.0)!!.xHeight, 1e-3)
        assertTrue(abs(back.samples[1].target.xHeight - 44.0) < 1e-3)
    }
}

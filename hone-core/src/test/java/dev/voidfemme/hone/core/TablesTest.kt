package dev.voidfemme.hone.core

import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class TablesTest {
    private val xh = 30.0

    /** A hand-drawn line through [corners]: points every few px, with a gentle wobble. */
    private fun drawn(vararg corners: Pair<Double, Double>, seed: Int = 1): InkStroke {
        val pts = ArrayList<InkPoint>()
        var t = 0L
        for (i in 0 until corners.size - 1) {
            val (x0, y0) = corners[i]; val (x1, y1) = corners[i + 1]
            val len = kotlin.math.hypot(x1 - x0, y1 - y0)
            val n = maxOf(2, (len / 4).toInt())
            for (j in 0 until n) {
                val u = j.toDouble() / n
                val wob = 2.5 * sin(u * 7 + seed + i)
                // wobble across the line's direction
                val nx = -(y1 - y0) / len; val ny = (x1 - x0) / len
                pts.add(InkPoint((x0 + (x1 - x0) * u + nx * wob).toFloat(), (y0 + (y1 - y0) * u + ny * wob).toFloat(), 0.5f, 0f, 0f, t))
                t += 8
            }
        }
        val (xe, ye) = corners.last()
        pts.add(InkPoint(xe.toFloat(), ye.toFloat(), 0.5f, 0f, 0f, t))
        return InkStroke(pts, 0xff000000.toInt(), 3f)
    }

    private fun h(y: Double, x0: Double, x1: Double, seed: Int = 1) = drawn(x0 to y, x1 to y + 3, seed = seed)
    private fun v(x: Double, y0: Double, y1: Double, seed: Int = 1) = drawn(x to y0, x + 4 to y1, seed = seed)

    @Test fun aGridOfSeparateLinesIsATable() {
        // 3 columns × 2 rows: 3 level lines, 4 upright ones, drawn a bit past each other
        val lines = listOf(
            h(100.0, 95.0, 505.0), h(160.0, 98.0, 500.0, 2), h(220.0, 96.0, 508.0, 3),
            v(100.0, 96.0, 224.0), v(230.0, 98.0, 220.0, 2), v(370.0, 95.0, 226.0, 3), v(500.0, 97.0, 222.0, 4),
        )
        val f = Tables.detect(lines.shuffled(java.util.Random(4)), xh)
        assertNotNull(f)
        assertEquals(3, f!!.grid.columns)
        assertEquals(2, f.grid.rowCount)
        assertEquals(7, f.lines.size)
        assertTrue(f.rest.isEmpty())
        assertEquals(100.0, f.grid.cols.first(), 6.0)
        assertEquals(220.0, f.grid.rows.last(), 6.0)
    }

    @Test fun anOutlineInOneStrokeWithDividers() {
        val outline = drawn(100.0 to 100.0, 400.0 to 104.0, 402.0 to 250.0, 98.0 to 248.0, 100.0 to 98.0)
        val f = Tables.detect(listOf(outline, h(175.0, 100.0, 400.0), v(250.0, 100.0, 250.0)), xh)
        assertNotNull(f)
        assertEquals(2, f!!.grid.columns)
        assertEquals(2, f.grid.rowCount)
    }

    @Test fun aLoneBoxIsNotATable() {
        val outline = drawn(100.0 to 100.0, 400.0 to 104.0, 402.0 to 250.0, 98.0 to 248.0, 100.0 to 98.0)
        assertNull(Tables.detect(listOf(outline), xh))
        // nor four separate sides
        assertNull(Tables.detect(listOf(h(100.0, 100.0, 400.0), h(250.0, 100.0, 400.0), v(100.0, 100.0, 250.0), v(400.0, 100.0, 250.0)), xh))
    }

    @Test fun anUnderlineUnderWritingIsNotATable() {
        val word = Fake.word("hell", Fake.Style(originX = 100.0, baseY = 200.0, xh = xh)).strokes
        assertNull(Tables.detect(word + h(212.0, 95.0, 300.0), xh))
        assertNull(Tables.detect(word, xh))
    }

    @Test fun letterStrokesAreNotLines() {
        for (t in listOf("hell", "lull", "hill", "help", "yelp")) {
            val word = Fake.word(t, Fake.Style(originX = 100.0, baseY = 200.0, xh = xh)).strokes
            for (s in word) assertTrue("$t: a stroke read as a line", !Tables.lineLike(s, xh))
        }
    }

    @Test fun aHashWithoutFrameGetsItsEdgesFromItsLines() {
        // a big "#": two level, two upright, no outline: 3 × 3
        val f = Tables.detect(listOf(h(150.0, 50.0, 400.0), h(250.0, 50.0, 400.0), v(150.0, 50.0, 350.0), v(300.0, 50.0, 350.0)), xh)
        assertNotNull(f)
        assertEquals(3, f!!.grid.columns)
        assertEquals(3, f.grid.rowCount)
        assertEquals(50.0, f.grid.cols.first(), 4.0)
    }

    @Test fun aTChartIsTwoColumns() {
        val f = Tables.detect(listOf(h(100.0, 50.0, 450.0), v(250.0, 100.0, 400.0)), xh)
        assertNotNull("T chart", f)
        assertEquals(2, f!!.grid.columns)
        assertEquals(1, f.grid.rowCount)
        // but a small cross is just a cross
        assertNull("small cross", Tables.detect(listOf(h(100.0, 50.0, 140.0), v(95.0, 55.0, 145.0)), xh))
    }

    @Test fun slantedLinesAreNotTables() {
        assertNull(Tables.detect(listOf(drawn(100.0 to 100.0, 400.0 to 220.0), drawn(100.0 to 220.0, 400.0 to 100.0), h(160.0, 100.0, 400.0)), xh))
    }

    @Test fun writingInTheSameGoIsKeptApart() {
        val word = Fake.word("gap", Fake.Style(originX = 120.0, baseY = 145.0, xh = xh)).strokes
        val lines = listOf(h(100.0, 100.0, 400.0), h(160.0, 100.0, 400.0), h(220.0, 100.0, 400.0), v(100.0, 100.0, 220.0), v(250.0, 100.0, 220.0), v(400.0, 100.0, 220.0))
        val f = Tables.detect(lines + word, xh)!!
        assertEquals(lines.size, f.lines.size)
        assertEquals(word.map { it.id }.toSet(), f.rest.map { it.id }.toSet())
        val b = inkBox(word)!!
        assertEquals(0, f.grid.cellAt(b.centerX, b.centerY))
    }

    @Test fun warpingKeepsLinesOnTheirEdges() {
        val g = TableGrid(listOf(100.0, 200.0, 300.0), listOf(50.0, 100.0))
        val to = TableGrid(listOf(0.0, 150.0, 200.0), listOf(10.0, 200.0))
        assertEquals(0.0, Tables.map(100.0, g.cols, to.cols, 1.0), 1e-9)
        assertEquals(75.0, Tables.map(150.0, g.cols, to.cols, 1.0), 1e-9)
        assertEquals(175.0, Tables.map(250.0, g.cols, to.cols, 1.0), 1e-9)
        assertEquals(210.0, Tables.map(310.0, g.cols, to.cols, 1.0), 1e-9)
        val s = Tables.warp(listOf(h(100.0, 100.0, 300.0)), g, to, 1.0).single()
        assertEquals(200.0, s.points.first().y.toDouble(), 8.0)
    }

    @Test fun addingALineSplitsACellAndKeepsTheWriting() {
        val lines = listOf(h(100.0, 100.0, 400.0), h(220.0, 100.0, 400.0), v(100.0, 100.0, 220.0), v(250.0, 100.0, 220.0), v(400.0, 100.0, 220.0))
        val f = Tables.detect(lines, xh)!!
        assertEquals(2, f.grid.cellCount)
        val w = Doc.capture(Fake.word("hug", Fake.Style(originX = 280.0, baseY = 150.0, xh = xh)).strokes)
        val t = DocTable.of(f.lines, f.grid, xh).withCell(1, w)
        val more = t.withLines(listOf(h(160.0, 100.0, 400.0)))
        assertEquals(4, more.grid.cellCount)
        assertEquals(w.map { it.id }, more.contents.map { it.id })
        assertTrue(more.cells[1].isNotEmpty() || more.cells[3].isNotEmpty())
    }

    private fun tableDoc(): Pair<Doc, DocTable> {
        val f = Tables.detect(listOf(h(100.0, 100.0, 400.0), h(160.0, 100.0, 400.0), h(220.0, 100.0, 400.0),
            v(100.0, 100.0, 220.0), v(250.0, 100.0, 220.0), v(400.0, 100.0, 220.0)), xh)!!
        val before = Doc.capture(Fake.word("page", Fake.Style(originX = 100.0, baseY = 60.0, xh = xh)).strokes)
        val t = DocTable.of(f.lines, f.grid, xh)
        var d = Doc.empty("t").insert(Where.End, before).insert(Where.End, listOf(t))
        // a long sum in the first cell, a number in the second
        val long = Doc.capture(listOf("gum", "hue", "nap", "yelp", "main").flatMapIndexed { i, s ->
            Fake.word(s, Fake.Style(originX = 100.0 + i * 220.0, baseY = 400.0, xh = xh, seed = i)).strokes
        })
        d = d.addToCell(t.id, 0, long)
        val n = Doc.capture(Fake.word("ill", Fake.Style(originX = 100.0, baseY = 500.0, xh = xh)).strokes)
            .map { (it as DocWord).copy(text = WordText("12", "en", 1.0, confirmed = true)) }
        d = d.addToCell(t.id, 1, n)
        return d to d.tables.single()
    }

    @Test fun cellsAreInTheDocumentsWords() {
        val (d, t) = tableDoc()
        assertEquals(1 + 5 + 1, d.words.size)
        val w = t.cells[0][2]
        assertEquals(t.id, d.tableOf(w.id)?.id)
        // writing after a word in a cell goes into that cell
        val more = Doc.capture(Fake.word("inn", Fake.Style(originX = 100.0, baseY = 600.0, xh = xh)).strokes)
        val d2 = d.insert(Where.After(w.id), more)
        assertEquals(6, d2.tables.single().cells[0].size)
        assertEquals(more.first().id, d2.tables.single().cells[0][3].id)
        // and removing it takes it out of the cell, the table stays
        val d3 = d2.remove(setOf(more.first().id))
        assertEquals(5, d3.tables.single().cells[0].size)
        assertEquals(d.words.size, d3.words.size)
    }

    @Test fun cellsWrapAndRowsGrow() {
        val (d, t) = tableDoc()
        val shown = HashMap<Long, InkStroke>()
        for (item in d.items) when (item) {
            is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
            is DocTable -> item.lines.forEach { shown[it.id] = it }
            else -> Unit
        }
        val r = Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 1200.0, xHeight = xh), xh, 1.2)
        val g = r.tables[t.id]!!
        val drawnTop = (t.grid.rows[1] - t.grid.rows[0])
        assertTrue("the first row grew for five words in a narrow cell", g.rows[1] - g.rows[0] > drawnTop * 1.5)
        // every word of the first cell stays inside its column
        val keys = t.cells[0].map { (it as DocWord).group.key }.toSet()
        val inCell = r.placed.filter { it.key in keys }
        assertEquals(5, inCell.size)
        for (p in inCell) assertTrue(p.box.minX >= g.cols[0] - 1 && p.box.maxX <= g.cols[1] + 1)
        assertTrue("they wrap onto more than one line", inCell.map { it.line }.distinct().size > 1)
        // the number sits at the right of its cell
        val num = r.placed.single { it.key == (t.cells[1][0] as DocWord).group.key }
        assertTrue(g.cols[2] - num.box.maxX < num.box.minX - g.cols[1])
        // the table is a placed thing, and nothing after it overlaps it
        val tb = r.placed.single { it.key == FlowResult.tableKey(t.id) }
        val above = r.placed.single { it.key == (d.words.first()).group.key }
        assertTrue(above.box.maxY <= tb.box.minY + 1)
    }

    @Test fun tablesExportAsMarkdownTables() {
        val (d, _) = tableDoc()
        val md = d.toMarkdown(html = false)
        assertTrue(md, md.contains("|---|---|"))
        assertTrue(md, md.contains("| 12 |"))
        val plain = d.toPlainText()
        assertTrue(plain, plain.contains("\t12"))
    }

    @Test fun pastingATableCopiesItsCells() {
        val (d, t) = tableDoc()
        val (d2, _) = d.paste(listOf(listOf(t)), Where.End)
        assertEquals(2, d2.tables.size)
        assertEquals(d.words.size * 2 - 1, d2.words.size)
        assertTrue(d2.tables[0].contents.map { it.id }.intersect(d2.tables[1].contents.map { it.id }.toSet()).isEmpty())
    }

    @Test fun numbersAreRecognised() {
        for (n in listOf("12", "3.50", "1,200", "-4", "$5", "40%", "+ 7", "(3)")) assertTrue(n, Numbers.isNumber(n.replace(" ", "")))
        for (w in listOf("gap", "", null, "12th", "a1")) assertTrue("$w", !Numbers.isNumber(w))
    }

    @Test fun addingAndRemovingRowsAndColumns() {
        val (d, t) = tableDoc()
        assertEquals(2, t.grid.columns); assertEquals(2, t.grid.rowCount)
        val r = t.withAdded(0)
        assertEquals(3, r.grid.rowCount)
        assertEquals(t.lines.size + 1, r.lines.size)
        // what was written stays in its cells; the new row is empty
        assertEquals(t.cells[0].map { it.id }, r.cells[0].map { it.id })
        assertTrue(r.cells[2].isEmpty() && r.cells[3].isEmpty())
        // and the grid read again from the lines agrees
        assertEquals(3, Tables.gridOfLines(r.lines, xh)!!.rowCount)
        val c = t.withAdded(0, column = true)
        assertEquals(3, c.grid.columns)
        assertEquals(t.cells[1].map { it.id }, c.cells[2].map { it.id })
        assertEquals(3, Tables.gridOfLines(c.lines, xh)!!.columns)
        // removing the first column: its words go with it, the next column's stay
        val gone = t.without(0, column = true)
        assertEquals(1, gone.grid.columns)
        assertEquals(t.cells[1].map { it.id } + t.cells[3].map { it.id }, gone.contents.map { it.id })
    }

    @Test fun anEmptyCellTakesTheCaret() {
        val (d, t) = tableDoc()
        val w = Doc.capture(Fake.word("hug", Fake.Style(originX = 100.0, baseY = 700.0, xh = xh)).strokes)
        val d2 = d.insert(Where.InCell(t.id, 3), w)
        assertEquals(w.map { it.id }, d2.tables.single().cells[3].map { it.id })
    }

    @Test fun movingATableAndUnmakingIt() {
        val (d, t) = tableDoc()
        val first = d.words.first()
        val moved = d.moveBlock(t.id, first.id)
        assertEquals(t.id, moved.paragraphs.first().items.single().id)
        assertEquals(d.words.size, moved.words.size)
        val back = d.unmakeTable(t.id)
        assertTrue(back.tables.isEmpty())
        assertEquals(d.words.map { it.id }.toSet(), back.words.map { it.id }.toSet())
        assertTrue(back.items.any { it is DocFigure })
    }

    @Test fun columnsCanBeAlignedLeftCenterOrRight() {
        val (d0, t0) = tableDoc()
        fun placed(d: Doc): Pair<FlowResult, DocTable> {
            val shown = HashMap<Long, InkStroke>()
            for (item in d.items) when (item) {
                is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
                is DocTable -> item.lines.forEach { shown[it.id] = it }
                else -> Unit
            }
            return Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = 1200.0, xHeight = xh), xh, 1.2) to d.tables.single()
        }
        // the number in column 2: right by itself (auto), then left, then centred
        fun numBox(d: Doc): Pair<Box, TableGrid> {
            val (r, t) = placed(d)
            return r.placed.single { it.key == (t.cells[1][0] as DocWord).group.key }.box to r.tables[t.id]!!
        }
        val (auto, g) = numBox(d0)
        val left = numBox(d0.update(t0.id) { (it as DocTable).withAlign(1, CellAlign.LEFT) }).first
        val mid = numBox(d0.update(t0.id) { (it as DocTable).withAlign(1, CellAlign.CENTER) }).first
        assertTrue(left.minX - g.cols[1] < g.cols[2] - left.maxX)
        assertTrue(auto.minX - g.cols[1] > g.cols[2] - auto.maxX)
        assertEquals((g.cols[1] + g.cols[2]) / 2, mid.centerX, 0.1 * (g.cols[2] - g.cols[1]))
        // alignment stays with its column when a column is added before it or removed
        val t1 = t0.withAlign(1, CellAlign.RIGHT)
        assertEquals(CellAlign.RIGHT, t1.withAdded(0, column = true).alignOf(2))
        assertEquals(CellAlign.RIGHT, t1.without(0, column = true).alignOf(0))
        assertEquals(CellAlign.AUTO, t1.withAlign(1, CellAlign.AUTO).alignOf(1))
        assertTrue(t1.withAlign(1, CellAlign.AUTO).align.isEmpty())
    }

    // ---- tables floating beside the text ----

    private fun shownOf(d: Doc): HashMap<Long, InkStroke> {
        val shown = HashMap<Long, InkStroke>()
        for (item in d.items) when (item) {
            is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
            is DocFigure -> item.strokes.forEach { shown[it.id] = it }
            is DocTable -> item.lines.forEach { shown[it.id] = it }
            else -> Unit
        }
        return shown
    }

    /** A paragraph of [n] words after a table, to see what the lines do beside it. */
    private fun floatingDoc(n: Int = 40, wrap: Boolean = true): Pair<Doc, DocTable> {
        var (d, t) = tableDoc()
        val words = (0 until n).flatMap { i -> Doc.capture(Fake.word("hue", Fake.Style(originX = 100.0 + i * 130.0, baseY = 700.0, xh = xh, seed = i)).strokes) }
        d = d.insert(Where.End, words)
        return d.floatTable(t.id, 10.0, 0.5, 10.0, wrap) to t
    }

    @Test fun aTableCanFloatAndStayATable() {
        val (d, t) = floatingDoc()
        val box = d.floatOf(t.id)!!
        assertTrue(d.paragraphs.none { p -> p.items.any { it is DocTable } })
        assertEquals(1, d.tables.size)
        assertEquals(t.id, d.tableOf(t.cells[0][1].id)?.id)
        assertEquals(t.id, d.find(t.id)?.id)
        assertEquals(box.id, d.boxOf(t.cells[0][1].id)?.id)
        // the same table: its cells, and the words in them, are still in the document
        assertEquals(1 + 5 + 1 + 40, d.words.size)
        // writing into a cell of a floating table goes to that cell
        val more = Doc.capture(Fake.word("inn", Fake.Style(originX = 100.0, baseY = 600.0, xh = xh)).strokes)
        val d2 = d.insert(Where.InCell(t.id, 2), more)
        assertEquals(1, d2.tables.single().cells[2].size)
        assertEquals(d.words.size + 1, d2.words.size)
        // removing a word from a cell
        assertEquals(d.words.size - 1, d.remove(setOf(t.cells[0][0].id)).words.size)
        // it joins a layer like any free block, and its cell words are in that layer
        assertEquals(d.layerOf(box.id), d.layerOf(t.cells[0][1].id))
        assertTrue(d.layerOf(box.id) != Layers.TEXT)
    }

    @Test fun floatingTablesGoBackIntoTheFlow() {
        val (d, t) = floatingDoc()
        val back = d.sinkTable(t.id, d.words.first().id)
        assertTrue(back.boxes.isEmpty())
        assertEquals(t.id, back.paragraphs.first().items.single().id)
        assertEquals(d.words.size, back.words.size)
        assertEquals(t, back.tables.single())
    }

    @Test fun textWrapsBesideAFloatingTableAndTheTableStaysPut() {
        val (d, t) = floatingDoc()
        val (flow, ft) = floatingDoc(wrap = false)
        val set = FlowSettings(width = 1200.0, xHeight = xh)
        fun lay(doc: Doc) = Flow.place(doc.toFlow(), shownOf(doc), doc.rawFrames(), set, xh, 1.2, 0.0, doc.toBoxes())
        val r = lay(d)
        val g = r.tables[t.id]!!
        val rect = r.boxes[d.floatOf(t.id)!!.id]!!
        // the corner is where it was put (from the left margin and the top)
        val left = set.originX + set.margin * xh
        assertEquals(left + 10.0 * xh, g.cols.first(), 1.0)
        assertEquals(set.originY + set.top + 0.5 * xh, g.rows.first(), 1.0)
        assertEquals(g.cols.last(), rect.maxX, 1.0)
        // the table's words are in its cells
        val keys = t.cells[0].map { (it as DocWord).group.key }.toSet()
        for (p in r.placed.filter { it.key in keys }) assertTrue(p.box.minX >= g.cols[0] - 1 && p.box.maxX <= g.cols[1] + 1)
        // no word of the text touches the table, and some sit on its left (beside it) or below it
        val text = d.words.filter { w -> t.contents.none { it.id == w.id } }.map { it.group.key }.toSet()
        val tx = r.placed.filter { it.key in text }
        assertEquals(41, tx.size)
        for (p in tx) assertTrue("a word overlaps the table: ${p.box}", p.box.maxX < rect.minX || p.box.minX > rect.maxX || p.box.maxY < rect.minY || p.box.minY > rect.maxY)
        assertTrue("some text sits beside the table", tx.any { (it.box.maxX < rect.minX || it.box.minX > rect.maxX) && it.box.minY < rect.maxY })
        // in the flow the same table pushes the text below it: the page is taller than with it floating
        val inFlow = lay(d.sinkTable(t.id, null).let { it })
        assertTrue(r.height < inFlow.height + 1)
        // not wrapping: the text goes straight through, as if it weren't there
        val r2 = lay(flow)
        val rect2 = r2.boxes[flow.floatOf(ft.id)!!.id]!!
        val text2 = flow.words.filter { w -> ft.contents.none { it.id == w.id } }.map { it.group.key }.toSet()
        assertTrue(r2.placed.filter { it.key in text2 }.any { p -> p.box.maxX > rect2.minX && p.box.minX < rect2.maxX && p.box.maxY > rect2.minY && p.box.minY < rect2.maxY })
    }

    @Test fun rowsOfAFloatingTableGrowAndTextMakesRoom() {
        val (d, t) = floatingDoc(n = 10)
        val set = FlowSettings(width = 1200.0, xHeight = xh)
        val r = Flow.place(d.toFlow(), shownOf(d), d.rawFrames(), set, xh, 1.2, 0.0, d.toBoxes())
        val g = r.tables[t.id]!!
        assertTrue("the first row grew for five words in a narrow cell", g.rows[1] - g.rows[0] > (t.grid.rows[1] - t.grid.rows[0]) * 1.5)
    }

    @Test fun hiddenLayerHidesAFloatingTable() {
        val (d, t) = floatingDoc()
        val layer = d.layerOf(d.floatOf(t.id)!!.id)
        val hidden = d.setLayerVisible(layer, false)
        assertTrue(layoutKeys(d.tables.single()).all { it in hidden.untouchableKeys() })
        assertTrue(hidden.withoutHidden().tables.isEmpty())
    }

    @Test fun floatingTablesStillExport() {
        val (d, _) = floatingDoc(n = 3)
        assertTrue(d.toPlainText().contains("\t"))
        assertTrue(d.toMarkdown(html = false).contains("|---|---|"))
    }
}

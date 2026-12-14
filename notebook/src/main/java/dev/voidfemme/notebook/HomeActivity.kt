package dev.voidfemme.notebook

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import dev.voidfemme.hand.Doc
import dev.voidfemme.hand.DocBox
import dev.voidfemme.hand.DocFigure
import dev.voidfemme.hand.DocMeta
import dev.voidfemme.hand.DocWord
import dev.voidfemme.hand.Flow
import dev.voidfemme.hand.FlowSettings
import dev.voidfemme.hand.HexColor
import dev.voidfemme.hand.title
import dev.voidfemme.hand.toMarkdown
import dev.voidfemme.hand.toPlainText
import dev.voidfemme.hand.toSvg
import dev.voidfemme.hand.steadyMetrics
import dev.voidfemme.ink.InkStroke
import java.text.DateFormat
import java.util.Date

/**
 * The home page: every document as a card (a picture of its first page, its title, when
 * it changed, how long it is, its tags). Tap one to open it; long-press to start
 * selecting, then tap others. With a selection: export (Markdown, plain text, the ink as
 * SVG) to a folder you choose, add or remove tags, rename, edit details, delete.
 */
class HomeActivity : ComponentActivity() {

    companion object {
        /** Intent extra: the document to open. */
        const val DOC = "doc"
        /** Intent extra: opened from here, so going "home" from the notebook just finishes. */
        const val FROM_HOME = "fromHome"
        private const val PICK_FOLDER = 41
    }

    /** One document as the home page knows it; [doc] and [thumb] arrive in the background. */
    private class Entry(val id: String) {
        var doc: Doc? = null
        var modified = 0L
        var thumb: Bitmap? = null
        var text = ""   // for searching
    }

    private lateinit var engine: Engine
    private lateinit var prefs: Prefs
    private lateinit var cards: CardLayer
    private lateinit var grid: LinearLayout
    private lateinit var headerActions: LinearLayout
    private lateinit var selectionActions: LinearLayout
    private lateinit var selectionLabel: TextView
    private lateinit var search: android.widget.EditText
    private lateinit var root: LinearLayout
    private var entries = LinkedHashMap<String, Entry>()
    private val selected = LinkedHashSet<String>()
    private var byTitle = false
    private var columns = 3
    /** Waiting for a folder to be picked, to export into it. */
    private var exportAfterPick: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Perf.firstFrame(this, "home")
        engine = Engine.get(this)
        prefs = Prefs(this)
        Ui.theme = prefs.theme
        Perf.start(this, prefs.perfLog)
        engine.store.convertPages()

        search = Ui.field(this, "").apply {
            hint = "Search titles, tags, words"
            textSize = 15f
            setSingleLine(true)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { layoutGrid() }
            })
        }
        val recent = Ui.button(this, "Recent") {}
        val titled = Ui.button(this, "Title") {}
        fun sortBy(t: Boolean) { byTitle = t; Ui.setActive(recent, !t); Ui.setActive(titled, t); layoutGrid() }
        recent.setOnClickListener { sortBy(false) }
        titled.setOnClickListener { sortBy(true) }
        Ui.setActive(recent, true)

        headerActions = Ui.row(this,
            search.apply { layoutParams = LinearLayout.LayoutParams(Ui.dpi(context, 300f), -2) },
            Ui.segment(this, recent, titled),
            Ui.button(this, "New document") { newDoc() }.also { Ui.setActive(it, true) },
        )
        selectionLabel = Ui.label(this, "", 15f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 8f), 0) }
        selectionActions = Ui.row(this,
            selectionLabel,
            Ui.segment(this,
                Ui.button(this, "Export") { exportSelected() },
                Ui.button(this, "Tags") { tagSelected() },
                Ui.button(this, "Rename") { renameSelected() },
                Ui.button(this, "Details") { detailsSelected() },
            ),
            Icons.button(this, "delete", "Delete") { deleteSelected() },
            Icons.button(this, "close", "Done") { selected.clear(); updateSelection() },
        ).apply { visibility = View.GONE }

        val title = Ui.label(this, "Your notebook  ❧", 26f).apply { typeface = Ui.serif; setPadding(Ui.dpi(context, 8f), 0, Ui.dpi(context, 20f), 0) }
        val header = Ui.bar(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpi(context, 20f), Ui.dpi(context, 14f), Ui.dpi(context, 20f), Ui.dpi(context, 10f))
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            addView(headerActions)
            addView(selectionActions)
        }
        grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 14f)
            setPadding(p, p, p, Ui.dpi(context, 40f))
        }
        cards = CardLayer(this)
        val body = FrameLayout(this).apply {
            addView(PaperView(context), FrameLayout.LayoutParams(-1, -1))
            addView(ScrollView(context).apply { addView(grid) }, FrameLayout.LayoutParams(-1, -1))
            addView(cards, FrameLayout.LayoutParams(-1, -1))
        }
        root = Ui.bar(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
            addView(header)
            addView(View(context).apply { tag = Ui.Role(Ui.Kind.DIVIDER); Ui.style(this) }, LinearLayout.LayoutParams(-1, maxOf(1, Ui.dpi(context, 1f) / 2)))
            addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val c = maxOf(1, (v.width / Ui.dp(context, 270f)).toInt())
                if (c != columns) { columns = c; v.post { layoutGrid() } }
            }
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    cards.isOpen -> cards.closeTop()
                    selected.isNotEmpty() -> { selected.clear(); updateSelection() }
                    else -> { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        Perf.resumed()
        reload()
    }

    override fun onPause() {
        super.onPause()
        Perf.paused()
    }

    // ======================================================================
    // documents
    // ======================================================================

    /** Picks up new, changed and deleted documents (after every save so far: same thread). */
    private fun reload() {
        val ids = DocIo.ids(engine.store)
        val next = LinkedHashMap<String, Entry>()
        for (id in ids) next[id] = entries[id] ?: Entry(id)
        entries = next
        selected.retainAll(next.keys)
        layoutGrid()
        for (e in next.values) refresh(e)
    }

    /** Loads [e]'s document if it changed since, and makes its picture. */
    private fun refresh(e: Entry) {
        val store = engine.store
        val color = Ui.theme.ink
        DocIo.run({
            val stamp = store.docModified(e.id)
            if (e.doc != null && stamp == e.modified && e.thumb != null) return@run null
            val d = DocIo.load(store, e.id)
            val file = store.thumb(e.id, stamp)
            val pic = if (stamp > 0 && file.isFile) BitmapFactory.decodeFile(file.path) else null
            val thumb = pic ?: Perf.span("thumbnail") { render(d.steadyMetrics(), color) }.also { b ->
                if (stamp > 0) { store.deleteThumb(e.id); runCatching { file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
            }
            Triple(d, stamp, thumb)
        }) { r ->
            val (d, stamp, thumb) = r.getOrNull() ?: return@run
            e.doc = d; e.modified = stamp; e.thumb = thumb
            e.text = (d.title() + " " + d.meta.tags.joinToString(" ") + " " + d.toPlainText()).lowercase()
            layoutGrid()
        }
    }

    /** The first page of [d] as it reads: its ink laid out small, on a transparent picture. */
    private fun render(d: Doc, color: Int): Bitmap {
        val w = 600; val h = 760
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val shown = HashMap<Long, InkStroke>()
        for (item in d.items) when (item) {
            is DocWord -> item.group.strokes.forEach { shown[it.id] = it }
            is DocFigure -> item.strokes.forEach { shown[it.id] = it }
            is DocBox -> Unit
        }
        if (shown.isEmpty()) return bmp
        val usual = d.words.map { it.metrics.xHeight }.sorted().let { if (it.isEmpty()) 30.0 else it[it.size / 2] }
        val flow = Flow.place(d.toFlow(), shown, d.rawFrames(), FlowSettings(width = w.toDouble(), xHeight = 16.0, margin = 1.5), usual, 1.2, 0.0, d.toBoxes())
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.2f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        for (s in flow.strokes) {
            if (s.points.isEmpty() || s.points[0].y > h) continue
            val p = Path()
            s.points.forEachIndexed { i, q -> if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }
            if (s.points.size == 1) p.lineTo(s.points[0].x + 0.5f, s.points[0].y)
            c.drawPath(p, paint)
        }
        return bmp
    }

    // ======================================================================
    // the grid
    // ======================================================================

    private fun visible(): List<Entry> {
        val q = search.text.toString().trim().lowercase()
        val list = entries.values.filter { q.isEmpty() || it.text.contains(q) || it.id.contains(q) }
        return if (byTitle) list.sortedBy { (it.doc?.title() ?: "").lowercase() } else list.sortedByDescending { it.modified }
    }

    private fun layoutGrid() {
        grid.removeAllViews()
        val list = visible()
        if (list.isEmpty()) {
            grid.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, Ui.dpi(context, 80f), 0, 0)
                addView(Ui.label(context, if (entries.isEmpty()) "Nothing written yet" else "Nothing matches", 22f).apply { typeface = Ui.serif })
                if (entries.isEmpty()) addView(Ui.button(context, "Start a document") { newDoc() }.also { Ui.setActive(it, true) })
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        var row: LinearLayout? = null
        list.forEachIndexed { i, e ->
            if (i % columns == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                grid.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            row!!.addView(card(e), LinearLayout.LayoutParams(0, -2, 1f).apply { val m = Ui.dpi(this@HomeActivity, 8f); setMargins(m, m, m, m) })
        }
        // keep the last row's cards the same width as the others
        val rest = (columns - list.size % columns) % columns
        repeat(rest) { row!!.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
    }

    private fun card(e: Entry): View {
        val d = e.doc
        val isSelected = e.id in selected
        val picture = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_START
            e.thumb?.let { setImageBitmap(it) }
            background = Ui.rounded(context, HexColor.withAlpha(Ui.theme.page, 0xff), Ui.dp(context, 12f))
            clipToOutline = true
            val p = Ui.dpi(context, 6f)
            setPadding(p, p, p, p)
        }
        val title = Ui.label(this, d?.title() ?: "…", 17f).apply {
            typeface = Ui.serif
            setSingleLine(true); ellipsize = TextUtils.TruncateAt.END
            setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 10f), Ui.dpi(context, 4f), 0)
        }
        val words = d?.words?.size ?: 0
        val sub = Ui.muted(this, if (d == null) "Loading…" else "${when_(e.modified)}  ·  $words word${if (words == 1) "" else "s"}", 12f)
            .apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 2f), Ui.dpi(context, 4f), Ui.dpi(context, 2f)) }
        val tags = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Ui.dpi(context, 2f), Ui.dpi(context, 4f), 0, 0)
            for (t in d?.meta?.tags.orEmpty().take(4)) addView(Ui.muted(context, t, 11f).apply {
                background = Ui.rounded(context, HexColor.withAlpha(Ui.theme.accent, 0x30), Ui.dp(context, 99f))
                setPadding(Ui.dpi(context, 9f), Ui.dpi(context, 2f), Ui.dpi(context, 9f), Ui.dpi(context, 3f))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(Ui.dpi(context, 2f), 0, Ui.dpi(context, 4f), 0) }
            })
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dpi(context, 12f)
            setPadding(p, p, p, p)
            addView(picture, LinearLayout.LayoutParams(-1, Ui.dpi(context, 200f)))
            addView(title)
            addView(sub)
            if (d?.meta?.tags?.isNotEmpty() == true) addView(tags)
        }
        val frame = FrameLayout(this).apply {
            addView(col)
            if (isSelected) addView(Ui.label(context, "✓", 16f).apply {
                gravity = Gravity.CENTER
                setTextColor(Ui.theme.page)
                background = Ui.rounded(context, Ui.theme.strong, Ui.dp(context, 99f))
                layoutParams = FrameLayout.LayoutParams(Ui.dpi(context, 30f), Ui.dpi(context, 30f), Gravity.TOP or Gravity.END).apply { setMargins(0, Ui.dpi(context, 18f), Ui.dpi(context, 18f), 0) }
            })
            isClickable = true
            setOnClickListener {
                Perf.input("tap", "button" to "card")
                if (selected.isNotEmpty()) toggle(e.id) else open(e.id)
            }
            setOnLongClickListener { Perf.input("long_press", "on" to "card"); toggle(e.id); true }
        }
        Ui.panel(frame)
        if (isSelected) frame.background = Ui.rounded(this, Ui.theme.surface, Ui.radius(this) * 1.4f, Ui.theme.strong)
        return frame
    }

    private fun when_(ms: Long): String = if (ms <= 0) "not saved yet" else {
        val today = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date())
        val day = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
        if (day == today) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms)) else day
    }

    private fun toggle(id: String) {
        if (!selected.add(id)) selected.remove(id)
        updateSelection()
    }

    private fun updateSelection() {
        val any = selected.isNotEmpty()
        headerActions.visibility = if (any) View.GONE else View.VISIBLE
        selectionActions.visibility = if (any) View.VISIBLE else View.GONE
        selectionLabel.text = "${selected.size} selected"
        layoutGrid()
    }

    private fun open(id: String) {
        startActivity(Intent(this, NotebookActivity::class.java).putExtra(DOC, id).putExtra(FROM_HOME, true))
    }

    private fun newDoc() {
        val id = DocIo.newId(engine.store)
        DocIo.save(engine.store, Doc.empty(id))
        open(id)
    }

    private fun chosen(): List<Entry> = selected.mapNotNull { entries[it] }.filter { it.doc != null }

    /** Saves a change to one document and shows it. */
    private fun change(e: Entry, f: (Doc) -> Doc) {
        val d = f(e.doc ?: return)
        e.doc = d
        e.text = (d.title() + " " + d.meta.tags.joinToString(" ") + " " + d.toPlainText()).lowercase()
        DocIo.save(engine.store, d) { err -> toast("Couldn't save: ${err.message}") }
    }

    // ======================================================================
    // actions on the selection
    // ======================================================================

    private fun renameSelected() {
        val e = chosen().singleOrNull() ?: return toast("Rename one document at a time")
        val field = Ui.field(this, e.doc!!.meta.title ?: e.doc!!.title()).apply { textSize = 20f; typeface = Ui.serif; setSelectAllOnFocus(true) }
        cards.sheet("Rename", field, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Rename", primary = true) {
                val t = field.text.toString().trim()
                change(e) { it.copy(meta = it.meta.copy(title = t.ifEmpty { null })) }
                layoutGrid(); true
            },
        ))
        field.post { field.requestFocus() }
    }

    private fun detailsSelected() {
        val e = chosen().singleOrNull() ?: return toast("Details are for one document at a time")
        val d = e.doc!!
        val title = Ui.field(this, d.meta.title.orEmpty()).apply { hint = d.title(); textSize = 18f; typeface = Ui.serif }
        val tags = Ui.field(this, d.meta.tags.joinToString(", ")).apply { hint = "tags, separated, by commas" }
        val notes = Ui.field(this, d.meta.notes).apply {
            hint = "Notes about this document"
            setSingleLine(false); minLines = 3; maxLines = 6; gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val df = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        val facts = Ui.muted(this, "Created ${df.format(Date(d.created))}\nChanged ${if (e.modified > 0) df.format(Date(e.modified)) else "not saved yet"}\n" +
            "${d.words.size} words, ${d.paragraphs.size} paragraphs, ${d.items.count { it is DocFigure }} drawings\n${d.id}", 12f)
        fun label(s: String) = Ui.muted(this, s, 12f).apply { setPadding(Ui.dpi(context, 2f), Ui.dpi(context, 10f), 0, Ui.dpi(context, 2f)) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(label("Title (empty: from its first heading or words)")); addView(title)
            addView(label("Tags")); addView(tags)
            addView(label("Notes")); addView(notes)
            addView(facts.apply { setPadding(Ui.dpi(context, 2f), Ui.dpi(context, 14f), 0, 0) })
        }
        cards.sheet("Details", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Save", primary = true) {
                change(e) { it.copy(meta = DocMeta(title.text.toString().trim().ifEmpty { null }, splitTags(tags.text.toString()), notes.text.toString().trim())) }
                layoutGrid(); true
            },
        ))
    }

    private fun splitTags(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun tagSelected() {
        val es = chosen()
        if (es.isEmpty()) return
        val have = es.flatMap { it.doc!!.meta.tags }.distinct()
        val add = Ui.field(this, "").apply { hint = "tags to add, by commas" }
        val remove = Ui.field(this, "").apply { hint = "tags to take off" }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (have.isNotEmpty()) addView(Ui.muted(context, "On these now: ${have.joinToString(", ")}", 12f).apply { setPadding(Ui.dpi(context, 2f), 0, 0, Ui.dpi(context, 8f)) })
            addView(add)
            addView(remove)
        }
        cards.sheet("Tags for ${es.size} document${if (es.size == 1) "" else "s"}", body, listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Apply", primary = true) {
                val plus = splitTags(add.text.toString())
                val minus = splitTags(remove.text.toString()).toSet()
                for (e in es) change(e) { d -> d.copy(meta = d.meta.copy(tags = (d.meta.tags + plus).distinct().filter { it !in minus })) }
                layoutGrid(); true
            },
        ))
    }

    private fun deleteSelected() {
        val es = chosen()
        if (es.isEmpty()) return
        cards.sheet("Delete ${es.size} document${if (es.size == 1) "" else "s"}?",
            Ui.muted(this, es.joinToString("\n") { "· " + it.doc!!.title() } + "\n\nThis can't be undone.", 13f), listOf(
            CardLayer.Action("Cancel"),
            CardLayer.Action("Delete", primary = true) {
                for (e in es) DocIo.delete(engine.store, e.id)
                selected.clear()
                updateSelection()
                reload(); true
            },
        ))
    }

    // ---------- export ----------

    private fun exportSelected() {
        val es = chosen()
        if (es.isEmpty()) return
        val formats = linkedMapOf("Markdown (.md)" to prefs.sp.getBoolean("exportMd", true), "Plain text (.txt)" to prefs.sp.getBoolean("exportTxt", false), "Ink drawing (.svg)" to prefs.sp.getBoolean("exportSvg", false))
        val folder = prefs.sp.getString("exportFolder", null)?.let { Uri.parse(it) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            for ((name, on) in formats) addView(Ui.check(context, name, on) { formats[name] = it })
            addView(Ui.muted(context, if (folder == null) "You'll choose a folder to save into." else "Into: ${folderName(folder)}", 12f)
                .apply { setPadding(Ui.dpi(context, 4f), Ui.dpi(context, 10f), 0, 0) })
        }
        fun go(): Boolean {
            if (formats.values.none { it }) { toast("Choose at least one format"); return false }
            prefs.sp.edit().putBoolean("exportMd", formats.values.elementAt(0)).putBoolean("exportTxt", formats.values.elementAt(1)).putBoolean("exportSvg", formats.values.elementAt(2)).apply()
            val f = prefs.sp.getString("exportFolder", null)?.let { Uri.parse(it) }
            if (f == null) { exportAfterPick = { writeExports(es, formats.values.toList()) }; pickFolder() }
            else writeExports(es, formats.values.toList())
            return true
        }
        cards.sheet("Export ${es.size} document${if (es.size == 1) "" else "s"}", body, listOfNotNull(
            if (folder != null) CardLayer.Action("Change folder") { exportAfterPick = null; pickFolder(); false } else null,
            CardLayer.Action("Cancel"),
            CardLayer.Action("Export", primary = true) { go() },
        ))
    }

    private fun folderName(u: Uri) = runCatching { DocumentsContract.getTreeDocumentId(u).substringAfterLast(':').ifEmpty { "the folder you chose" } }.getOrDefault("the folder you chose")

    private fun pickFolder() {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), PICK_FOLDER)
    }

    @Deprecated("startActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FOLDER) return
        val uri = data?.data ?: return
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        prefs.sp.edit().putString("exportFolder", uri.toString()).apply()
        toast("Exports go to ${folderName(uri)}")
        exportAfterPick?.invoke()
        exportAfterPick = null
    }

    /** Writes each document in each chosen format ([which]: md, txt, svg) into the export folder. */
    private fun writeExports(es: List<Entry>, which: List<Boolean>) {
        val tree = prefs.sp.getString("exportFolder", null)?.let { Uri.parse(it) } ?: return
        val ink = "#" + Integer.toHexString(Ui.theme.ink and 0xffffff).padStart(6, '0')
        val docs = es.mapNotNull { it.doc }
        DocIo.run({
            Perf.span("export") { span ->
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                var n = 0
                for (d in docs) {
                    val name = d.title().replace(Regex("[^\\p{L}\\p{N} _.-]"), "").trim().take(60).ifEmpty { d.id }
                    val out = listOf(
                        Triple(which[0], "text/markdown", "$name.md") to { d.toMarkdown() },
                        Triple(which[1], "text/plain", "$name.txt") to { d.toPlainText() + "\n" },
                        Triple(which[2], "image/svg+xml", "$name.svg") to { d.toSvg(color = ink) },
                    )
                    for ((spec, content) in out) {
                        val (on, mime, file) = spec
                        if (!on) continue
                        val uri = DocumentsContract.createDocument(contentResolver, parent, mime, file) ?: continue
                        contentResolver.openOutputStream(uri)?.use { it.write(content().toByteArray()) }
                        n++
                    }
                }
                span?.put("files", n)
                n
            }
        }) { r ->
            r.exceptionOrNull()?.let { return@run toast("Export failed: ${it.message}. You can choose the folder again under Export.") }
            toast("Exported ${r.getOrNull()} file(s) to ${folderName(tree)}")
            selected.clear(); updateSelection()
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}

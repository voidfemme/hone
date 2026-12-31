package dev.voidfemme.hone

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.voidfemme.hone.core.*
import dev.voidfemme.hone.core.link.Link
import dev.voidfemme.hone.core.link.Pages
import dev.voidfemme.hone.core.link.Papers
import dev.voidfemme.hone.core.link.Shelf
import dev.voidfemme.hone.core.wiki.How
import dev.voidfemme.hone.core.wiki.Maker
import dev.voidfemme.hone.core.wiki.WikiTags
import dev.voidfemme.ink.InkPoint
import dev.voidfemme.ink.InkStroke
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Keeping Hone's pages the same as a wiki on a computer, over the network they share. The computer's end is
 * vimwiki-hone, in this repository. While it is on, [WikiService] keeps it going when Hone isn't in front.
 */
@SuppressLint("StaticFieldLeak")   // the application's own context
class Wiki private constructor(private val app: Context) {
    val prefs = Prefs(app)
    private val main = Handler(Looper.getMainLooper())
    private val store = PageStore(app.filesDir, keepsInk = false)
    val pages = HonePages(app, store, prefs) { page.get() }
    val shelf by lazy { Shelf(File(app.filesDir, "wiki"), pages) }
    private var page = WeakReference<HonePage>(null)
    var link: Link? = null; private set
    private var told: NsdManager.RegistrationListener? = null
    /** What is to be shown anew when a computer asks, pairs or syncs. On the screen's thread. */
    var changed: () -> Unit = {}

    val on get() = link != null

    /** Page [id] stays out of the wiki, or not. Asked on the screen's thread, which doesn't wait for a sync. */
    fun leave(id: String, out: Boolean) = shelf.leave(id, out) { work -> Thread({ runCatching(work).onFailure { android.util.Log.w("Hone", "wiki", it) } }, "hone-link-leave").start() }

    /** Listens, until [stop]. */
    @Synchronized fun start() {
        if (link != null) return
        val l = Link(File(app.filesDir, "wiki/link"), shelf, { name() }, ::theme, kit)
        l.changed = { main.post { changed() } }
        l.open = { id -> val t = FutureTask { page.get()?.showFromWiki(id) == true }; main.post(t); runCatching { t.get(5, TimeUnit.SECONDS) }.getOrDefault(false) }
        l.start(Link.PORT); link = l
        announce(l)
    }
    @Synchronized fun stop() {
        told?.let { t -> runCatching { app.getSystemService(NsdManager::class.java).unregisterService(t) } }; told = null
        link?.stop(); link = null; changed()
    }

    /** What the tablet is called: the name you gave it, or its maker's. */
    fun name(): String = runCatching { android.provider.Settings.Global.getString(app.contentResolver, "device_name") }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

    /** Said on the network, so that a computer finds it by itself. */
    private fun announce(l: Link) {
        val info = NsdServiceInfo().apply { serviceName = "Hone on ${name()}"; serviceType = Link.SERVICE; port = l.port; setAttribute("pin", l.pin.takeLast(12)) }
        val r = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) = Unit   // its address can still be typed
            override fun onServiceUnregistered(i: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) = Unit
        }
        runCatching { app.getSystemService(NsdManager::class.java).registerService(info, NsdManager.PROTOCOL_DNS_SD, r); told = r }
    }

    /** Where it can be reached, to type on the computer: "192.168.1.20:48626". */
    fun address(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.sortedBy { !it.name.startsWith("wl") }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()?.let { "$it:${link?.port ?: Link.PORT}" }

    private fun theme(): Any = prefs.theme.let { t -> mapOf("name" to (Theme.presets.firstOrNull { it.second == t }?.first ?: "yours"), "conf" to t.toConf()) }

    /** Themes and palettes, to and from the wiki's folder. */
    private val kit = object : Link.Kit {
        override fun palettes() = prefs.palettes.format()
        override fun palettes(text: String) { val p = prefs.palettes.with(Palettes.parse(text)); main.post { prefs.palettes = p; page.get()?.elsewhereChanged() } }
        override fun themes(all: Map<String, String>) {
            val dir = File(app.filesDir, "wiki/themes").apply { mkdirs() }
            dir.listFiles().orEmpty().filter { it.name.removeSuffix(".txt") !in all }.forEach { it.delete() }
            for ((n, t) in all) File(dir, Shelf.clean(n) + ".txt").writeText(t)
            main.post { changed() }
        }
    }
    /** The themes the wiki brought, by name. */
    fun themes(): List<Pair<String, Theme>> = File(app.filesDir, "wiki/themes").listFiles().orEmpty().sortedBy { it.name.lowercase() }
        .mapNotNull { f -> runCatching { f.name.removeSuffix(".txt") to Theme.fromConf(f.readText()) }.getOrNull() }

    companion object {
        private var one: Wiki? = null
        fun of(c: Context): Wiki = synchronized(this) { one ?: Wiki(c.applicationContext).also { one = it } }
        /** The one there is, if there is one: nothing is made for a wiki that isn't in use. */
        val now: Wiki? get() = one
        fun shows(p: HonePage) { of(p.activity).page = WeakReference(p) }
        /** Tests begin with none. */
        fun forget() { one?.stop(); one = null }
    }
}

/** Hone's documents, as [Shelf] sees them. The one on the screen is changed there, as one step that can be undone. */
class HonePages(private val app: Context, private val store: PageStore, private val prefs: Prefs, private val screen: () -> HonePage?) : Pages {
    private val main = Handler(Looper.getMainLooper())
    /** What each page's file was when it was last read from here. */
    // held loosely: whoever is about to change a page holds it, and a look at every page mustn't keep them all
    private val given = HashMap<String, Pair<WeakReference<Doc>, Long>>()

    /** The screen is told once in a while, not for each of hundreds of pages. */
    private val telling = java.util.concurrent.atomic.AtomicBoolean()
    private fun told() { if (telling.compareAndSet(false, true)) main.postDelayed({ telling.set(false); screen()?.elsewhereChanged() }, 1500) }

    private fun <T> onScreen(work: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return work()
        val t = FutureTask(work); main.post(t)
        try { return t.get(20, TimeUnit.SECONDS) } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e } catch (_: java.util.concurrent.TimeoutException) { t.cancel(false); throw Shelf.Busy() }
    }
    /** The document on the screen, when it is [id]. */
    private fun live(id: String): HonePage? = if (DocIo.open == id) screen() else null

    override fun ids(): List<String> {
        val own = prefs.changesDoc
        return DocIo.ids(store).filter { it != own }
    }
    override fun exists(id: String) = DocIo.exists(store, id)
    override fun stamp(id: String): Long {
        // what is on the screen goes to its file first
        live(id)?.let { p -> onScreen { p.settle() } }
        return DocIo.now { store.docModified(id) }
    }
    override fun load(id: String): Doc? {
        live(id)?.let { p -> return onScreen { p.liveDoc(id) } ?: throw Shelf.Busy() }
        return DocIo.now { if (!store.hasDoc(id)) null else store.loadDoc(id).also { synchronized(given) { given[id] = WeakReference(it) to store.docModified(id) } } }
    }
    override fun title(d: Doc) = d.title()
    override fun newId() = DocIo.now { DocIo.newId(store) }
    override fun put(was: Doc?, now: Doc): Boolean {
        if (was != null) live(now.id)?.let { p ->
            DocIo.now { keep(now.id) }
            val ok = onScreen { p.fromWiki(was, now) }
            if (!ok) Thread.sleep(400)   // someone is writing: once they pause it goes in
            else onScreen { p.settle() }
            return ok
        }
        return DocIo.now {
            if (was == null) { store.saveDoc(now); true }
            else {
                val g = synchronized(given) { given[now.id] }
                if (g == null || g.first.get() !== was || g.second != store.docModified(now.id) || now.id in DocIo.waiting() || DocIo.open == now.id) false
                else { keep(now.id); store.saveDoc(now); synchronized(given) { given.remove(now.id) }; true }
            }
        }.also { if (it) told() }
    }
    /** A copy of the page as it was, to go back to: one an hour is enough. */
    private fun keep(id: String) {
        val last = store.checkpoints(id).firstOrNull()
        if (last == null || last.note != NOTE || System.currentTimeMillis() - last.at > 3_600_000) store.saveCheckpoint(id, NOTE)
    }
    override fun remove(id: String) {
        val p = live(id)
        if (p != null) onScreen { p.deleteDoc(id) } else DocIo.delete(store, id)
        DocIo.now { }
        told()
    }

    override fun picture(f: DocFigure): ByteArray? {
        val b = Box.of(f.strokes.flatMap { s -> s.points.map { Vec(it.x.toDouble(), it.y.toDouble()) } }) ?: return null
        val pad = f.strokes.maxOf { it.width } + 4f
        val k = (1400f / maxOf(b.width, b.height, 1.0).toFloat()).coerceAtMost(2f)
        val w = ((b.width + 2 * pad) * k).toInt().coerceIn(1, 1600); val h = ((b.height + 2 * pad) * k).toInt().coerceIn(1, 1600)
        val map = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(map); c.scale(k, k); c.translate((pad - b.minX).toFloat(), (pad - b.minY).toFloat())
        val file = f.imageFile
        if (file != null) BitmapFactory.decodeFile(store.imageFile(file).path)?.let { c.drawBitmap(it, null, android.graphics.RectF(b.minX.toFloat(), b.minY.toFloat(), b.maxX.toFloat(), b.maxY.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        for ((p, paint) in InkPaths.of(f.strokes.filter { it.tags[Tags.KIND] != Tags.PICTURE })) c.drawPath(p, paint)
        return java.io.ByteArrayOutputStream().also { map.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it); map.recycle() }.toByteArray()
    }

    // your letters, read again when they may have changed
    private var hand: Triple<LetterLibrary, WordLibrary, Long>? = null
    private fun hand(): Pair<LetterLibrary, WordLibrary> {
        val h = hand?.takeIf { System.currentTimeMillis() - it.third < 60_000 } ?: Triple(store.loadLibrary(), store.loadWords(), System.currentTimeMillis()).also { hand = it }
        return h.first to h.second
    }

    /** Typeface words made already: a wiki says most of its words many times, and they can share their points. */
    private val made = object : LinkedHashMap<List<Any?>, DocWord>(256, 0.75f, true) { override fun removeEldestEntry(e: MutableMap.MutableEntry<List<Any?>, DocWord>) = size > 2000 }

    override fun maker(settings: Map<String, String>, file: (String) -> Shelf.Pic?): Maker {
        val font = prefs.typeFont.takeIf { it != "hand" } ?: "sans"
        val thick = Ui.dp(app, prefs.strokeWidthDp); val usual = 20.0 * app.resources.displayMetrics.density
        val colour = settings["colour"].orEmpty().trim().lowercase().let { c ->
            HexColor.parse(c)?.let { mapOf(Tags.INK to HexColor.withAlpha(it, 0xff).toString()) } ?: if (Ui.theme.tint(c) != null) mapOf(Tags.TINT to c) else emptyMap() }
        return object : Maker {
            private var row = 0
            override fun word(text: String, how: How, raw: Boolean, like: DocWord?): DocWord {
                val xh = like?.metrics?.xHeight ?: usual
                val by = like?.main?.firstOrNull { !it.isSynthetic() }?.width ?: thick
                if (how.made && !raw) return word(text, how, raw, like, xh, by)
                val w = synchronized(made) { made.getOrPut(listOf(text, raw, xh, by, like?.size, font, colour, prefs.typeWeight, Ui.theme.ink)) { word(text, how, raw, like, xh, by) } }
                return w.copy(id = Doc.newId(), main = w.main.map { InkStroke(it.points, it.color, it.width, tags = it.tags) })
            }
            private fun word(text: String, how: How, raw: Boolean, like: DocWord?, xh: Double, by: Float): DocWord {
                val tags = mapOf(WikiTags.BY to WikiTags.WIKI) + colour + (if (raw) mapOf(WikiTags.AS to WikiTags.RAW) else if (how.made) mapOf(WikiTags.AS to WikiTags.HAND) else emptyMap())
                val y = -2.0e6 + (row++ % 2000) * xh * 6
                val face = FontGlyphs.source(if (raw) "mono" else if (how.made) "serif" else font)
                fun make(t: String) = if (how.made && !raw) hand().let { (l, w) -> Typing.words(t, l, w, xh, like?.metrics?.slant ?: 0.2, Ui.theme.ink, by, y, { null }, tags, glyphs = face) }
                    else Typing.words(t, NONE, null, xh, 0.0, Ui.theme.ink, maxOf(0.5f, by * prefs.typeWeight), y, { null }, tags + (Tags.FONT to (if (raw) "mono" else font)), glyphs = face, fontOnly = true)
                // a sign no typeface here draws as a line (an emoji) is a small square that says what it is
                val w = make(text).words.singleOrNull() ?: make(text.map { ch -> if (ch.isSurrogate() || face.invoke(ch) == null) '\u25a1' else ch }.joinToString("")).words.singleOrNull() ?: square(xh, y, tags)
                return w.copy(text = WordText(text, null, 1.0, confirmed = true), size = like?.size ?: 1.0)
            }
            private fun square(xh: Double, y: Double, tags: Map<String, String>): DocWord {
                val s = xh.toFloat(); val b = y.toFloat()
                return DocWord(Doc.newId(), listOf(InkStroke(listOf(0f to 0f, s to 0f, s to -s, 0f to -s, 0f to 0f).mapIndexed { i, (px, py) -> InkPoint(px, b + py, 0.5f, 0f, 0f, i.toLong()) }, Ui.theme.ink, 2f, tags = tags + (Tags.SYNTHETIC to "1") + (Tags.TYPED to "1"))), emptyList(), LineMetrics(Line(0.0, y), xh, 0.0, true))
            }
            override fun mend(w: DocWord, text: String): DocWord? {
                if (w.isMade()) return null
                return Mending.mend(w, text) { end, xh, slant, by -> hand().let { (l, ws) -> Typing.words(end, l, ws, xh, slant, w.main[0].color, by, 0.0, { null }) }.words.singleOrNull()?.main }
            }
            override fun picture(target: String): DocFigure? {
                val p = file(target) ?: return null
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(p.file.path, o)
                if (o.outWidth <= 0 || o.outHeight <= 0) return null
                val name = p.file.inputStream().use { store.addImage(it, p.file.extension.lowercase().ifEmpty { "png" }) }
                val wide = 26.0 * usual
                return DocFigure.picture(name, wide, wide * o.outHeight / o.outWidth).let { f -> f.copy(strokes = f.strokes.map { InkStroke(it.points, it.color, it.width, it.id, it.tags + (WikiTags.FILE to p.path)) }) }
            }
            override fun rule(x0: Double, y0: Double, x1: Double, y1: Double) = InkStroke((0..12).map { i ->
                InkPoint((x0 + (x1 - x0) * i / 12).toFloat(), (y0 + (y1 - y0) * i / 12).toFloat(), 0.5f, 0f, 0f, i * 8L) }, Ui.theme.ink, thick, tags = mapOf(Tags.KIND to Tags.TABLE, Tags.SYNTHETIC to "1"))
        }
    }
    private companion object { const val NOTE = "before syncing"; val NONE = LetterLibrary() }
}

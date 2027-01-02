package dev.voidfemme.hone

import android.os.Handler
import android.os.Looper
import dev.voidfemme.hone.core.Doc
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Reading and writing documents, for every screen, on one thread of its own: encoding a
 * page of ink takes long enough that doing it on the screen thread froze the app, and one
 * thread keeps saves, deletes and loads in the order they were asked for (so nothing
 * shows a document from before its last save).
 */
object DocIo {
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "doc-io").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val main = Handler(Looper.getMainLooper())

    /** Versions not in their files yet, by document id, the newest of each. One leaves only once its file holds it. */
    private val unsaved = ConcurrentHashMap<String, Doc>()
    /** Documents with a write asked for that hasn't started: it takes whatever is newest then. */
    private val queued = ConcurrentHashMap.newKeySet<String>()
    /** How often each document's write has failed in a row. */
    private val failed = ConcurrentHashMap<String, Int>()
    /** Deleted, but the file may not be gone yet. */
    private val deleted = ConcurrentHashMap.newKeySet<String>()

    /** Writes [d] soon (a newer version asked for before then replaces it). [onError] is told once; the write is tried again by itself. */
    fun save(store: PageStore, d: Doc, onError: (Throwable) -> Unit = {}) {
        if (d.id.isEmpty()) return
        deleted.remove(d.id)
        unsaved[d.id] = d
        write(store, d.id, onError)
    }

    private fun write(store: PageStore, id: String, onError: (Throwable) -> Unit) {
        if (!queued.add(id)) return   // that write takes this version
        val cause = Perf.lastInput
        io.execute {
            queued.remove(id)
            val latest = unsaved[id] ?: return@execute
            Perf.span("save_doc", cause) { span ->
                span?.put("words", latest.words.size)
                try {
                    store.saveDoc(latest)
                    failed.remove(id)
                    written(id, latest)
                } catch (e: Throwable) {
                    span?.put("error", e.javaClass.simpleName)
                    android.util.Log.e("HONE_STORE", "$id couldn't be written", e)
                    val n = (failed[id] ?: 0) + 1; failed[id] = n
                    // what you wrote stays here, and the file is tried again: a full disk may have room in a minute
                    AGAIN.getOrNull(n - 1)?.let { wait -> main.postDelayed({ if (unsaved.containsKey(id)) write(store, id, onError) }, wait) }
                    if (n == 1) main.post { onError(e) }
                }
            }
        }
    }
    private val AGAIN = listOf(2_000L, 10_000L, 30_000L, 60_000L, 120_000L, 300_000L)

    /** [d] is in its file: it leaves [unsaved], unless a newer one took its place (the same object, not one that says the same: comparing two pages takes long). */
    private fun written(id: String, d: Doc) { unsaved.computeIfPresent(id) { _, now -> if (now === d) null else now } }

    /** Off the shelf, and kept for a while (see [PageStore.discardDoc]) as it was last. */
    fun delete(store: PageStore, id: String) {
        deleted.add(id)
        io.execute {   // after any save of it already under way
            if (id !in deleted) return@execute
            runCatching {
                unsaved[id]?.let { d -> runCatching { store.saveDoc(d) }; written(id, d) }
                store.discardDoc(id); store.deleteThumb(id)
            }.onFailure { android.util.Log.e("HONE_STORE", "$id couldn't be put away", it) }
            failed.remove(id)
        }
    }

    /** A deleted document put back where it was. */
    fun restore(store: PageStore, id: String, done: () -> Unit) = run({ store.restoreDoc(id) }) { deleted.remove(id); done() }

    /** Documents with a version still to be written. */
    fun waiting(): Set<String> = HashSet(unsaved.keys)

    /** Every document, counting ones still waiting to be written for the first time. */
    // looked for in the order a save goes through them, each before the next: a page left out here
    // for a moment had its id given to the next new page, which then took its place. Copied Java's way:
    // Kotlin's toList and toSet fail when the only one goes while they look
    fun ids(store: PageStore): List<String> = (ArrayList(unsaved.keys) + store.docIds()).distinct().filter { it !in deleted }.sorted()

    /** Whether [id] is a document, one still waiting to be written too. Surer than looking for it in [ids] (see [PageStore.hasDoc]). */
    fun exists(store: PageStore, id: String): Boolean = id !in deleted && (unsaved.containsKey(id) || store.hasDoc(id))

    fun newId(store: PageStore): String = "doc-%06d".format(((ids(store) + deleted + store.discarded().map { it.id }).mapNotNull { it.removePrefix("doc-").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    /** The newest version of [id] (one waiting to be written, or from its file). Any thread. */
    fun load(store: PageStore, id: String): Doc = unsaved[id] ?: store.loadDoc(id)

    /** [load] for opening: a damaged file gives its last good copy (see [PageStore.loadOrRescue]). On the documents' thread. */
    fun open(store: PageStore, id: String): Doc = unsaved[id] ?: store.loadOrRescue(id)

    /**
     * Work that only reads (thumbnails), on a slower thread of its own, so opening or saving
     * a document never waits behind it. [cancelBackground] drops what hasn't started.
     */
    private val bgQueue = java.util.concurrent.LinkedBlockingQueue<Runnable>()
    private val bg = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, bgQueue) { r ->
        Thread(r, "doc-bg").apply { priority = Thread.MIN_PRIORITY }
    }

    fun <T> background(work: () -> T, done: (Result<T>) -> Unit) {
        bg.execute {
            val r = runCatching(work)
            main.post { done(r) }
        }
    }

    fun cancelBackground() = bgQueue.clear()

    /** The document open on screen, if any: never rewritten from here behind its back. */
    @Volatile var open: String? = null

    /**
     * Rewrites documents still in the old spelled-out format packed (a tenth of the size,
     * quick to open), one at a time in the background. Each is read and converted on the
     * slow thread; the write happens on the documents' thread, and only if the file hasn't
     * changed since, the document isn't open, and no save of it is waiting.
     */
    private val packer = Executors.newSingleThreadExecutor { r -> Thread(r, "doc-pack").apply { priority = Thread.MIN_PRIORITY } }
    @Volatile private var packing = false

    /**
     * Brings documents and checkpoints to the form the compress-files setting asks for, one
     * file at a time on the documents' thread so no save crosses it. Content and times stay.
     */
    fun repack(store: PageStore) = packer.execute {
        io.execute { runCatching { store.thinAllCheckpoints() } }
        for (f in store.unpackedFiles()) io.execute { Perf.span("repack", cause = null) { _ -> runCatching { store.repack(f) } } }
    }

    fun packOld(store: PageStore) {
        if (packing) return
        packing = true
        packer.execute { try { packAll(store) } finally { packing = false } }
    }

    private fun packAll(store: PageStore) {
        for (id in store.docIds()) {
            if (!store.isOldFormat(id)) continue
            val stamp = store.docModified(id)
            val d = runCatching { store.loadDoc(id) }.getOrNull() ?: continue
            io.execute {
                if (unsaved.containsKey(id) || id in deleted || id == open || store.docModified(id) != stamp) return@execute
                Perf.span("pack_old", cause = null) { span -> span?.put("words", d.words.size); runCatching { store.saveDoc(d) } }
            }
        }
    }

    /** What [work] finds on the documents' thread, waited for: for a thread that isn't the screen's. */
    fun <T> now(work: () -> T): T = try { io.submit(java.util.concurrent.Callable { work() }).get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }

    /** Runs [work] on the documents' thread, after every save asked for so far; [done] on the screen thread. */
    fun <T> run(work: () -> T, done: (Result<T>) -> Unit) {
        io.execute {
            val r = runCatching(work)
            main.post { done(r) }
        }
    }
}

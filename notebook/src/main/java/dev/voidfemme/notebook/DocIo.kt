package dev.voidfemme.notebook

import android.os.Handler
import android.os.Looper
import dev.voidfemme.hand.Doc
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Reading and writing documents, for every screen, on one thread of its own: encoding a
 * page of ink takes long enough that doing it on the screen thread froze the app, and one
 * thread keeps saves, deletes and loads in the order they were asked for (so the home page
 * never shows a document from before its last save).
 */
object DocIo {
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "doc-io").apply { priority = Thread.NORM_PRIORITY - 1 } }
    private val main = Handler(Looper.getMainLooper())

    /** Versions waiting to be written, by document id: the newest wins. */
    private val unsaved = ConcurrentHashMap<String, Doc>()
    /** Deleted, but the file may not be gone yet. */
    private val deleted = ConcurrentHashMap.newKeySet<String>()

    /** Writes [d] soon (a newer version asked for before then replaces it). */
    fun save(store: PageStore, d: Doc, onError: (Throwable) -> Unit = {}) {
        if (d.id.isEmpty()) return
        deleted.remove(d.id)
        if (unsaved.put(d.id, d) != null) return   // already queued: that run takes this version
        val cause = Perf.lastInput
        io.execute {
            val latest = unsaved.remove(d.id) ?: return@execute
            Perf.span("save_doc", cause) { span ->
                span?.put("words", latest.words.size)
                runCatching { store.saveDoc(latest) }.onFailure { e ->
                    span?.put("error", e.javaClass.simpleName)
                    main.post { onError(e) }
                }
            }
        }
    }

    fun delete(store: PageStore, id: String) {
        unsaved.remove(id)
        deleted.add(id)
        io.execute { if (id in deleted) { store.deleteDoc(id); store.deleteThumb(id) } }   // after any save of it already under way
    }

    /** Every document, counting ones still waiting to be written for the first time. */
    fun ids(store: PageStore): List<String> = (store.docIds() + unsaved.keys).distinct().filter { it !in deleted }.sorted()

    fun newId(store: PageStore): String = "doc-%06d".format((ids(store).mapNotNull { it.removePrefix("doc-").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    /** The newest version of [id] (one waiting to be written, or from its file). Any thread. */
    fun load(store: PageStore, id: String): Doc = unsaved[id] ?: store.loadDoc(id)

    /** Runs [work] on the documents' thread, after every save asked for so far; [done] on the screen thread. */
    fun <T> run(work: () -> T, done: (Result<T>) -> Unit) {
        io.execute {
            val r = runCatching(work)
            main.post { done(r) }
        }
    }
}

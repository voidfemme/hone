package dev.voidfemme.hone.core.link

import dev.voidfemme.hone.core.wiki.Merge
import java.io.File
import java.util.Base64

/**
 * The tablet's end of what keeps a wiki on a computer and Hone's pages the same. The computer does the comparing (see
 * vimwiki-hone in this repository) and asks; this answers, and only to computers you said yes to on the tablet.
 *
 * Pairing: the computer sends a promise of a number, the tablet answers with one of its own, the computer tells the
 * number it promised, and both show the same six digits made from both numbers and the tablet's key. Someone in between
 * would have to have a key of their own, which makes other digits, and the promise keeps them from trying until they fit.
 */
class Link(dir: File, val shelf: Shelf, private val device: () -> String, private val theme: () -> Any?, private val kit: Kit? = null) {
    /** What else the wiki's folder keeps for the tablet: themes by name, and palettes as text. */
    interface Kit { fun palettes(): String; fun palettes(text: String); fun themes(all: Map<String, String>) }
    /** A computer that may ask. */
    data class Computer(val name: String, val since: Long, internal val token: String)
    /** One that would like to: [digits] are on its screen too, if nobody is in between. */
    class Asking internal constructor(val name: String, internal val promise: String, internal val mine: String, internal val at: Long) {
        var digits: String? = null; internal set
        internal var yes: Boolean? = null
    }

    private val book = File(dir, "computers.json").also { dir.mkdirs() }
    private val papers = Papers.of(dir)
    private val lock = Object()
    private val server = Server(papers.tls(), ::answer)
    val pin get() = papers.pin
    val port get() = server.port

    @Volatile var computers: List<Computer> = runCatching { (Json.read(book.readText()) as List<*>).map { (it as Map<*, *>).let { m -> Computer(m["name"] as String, (m["since"] as String).toLong(), m["token"] as String) } } }.getOrDefault(emptyList()); private set
    /** Whether new computers are listened to: only while you are looking at the page that says so. */
    @Volatile var pairing = false; set(v) { field = v; if (!v) synchronized(lock) { asking = null; lock.notifyAll() } }
    @Volatile var asking: Asking? = null; private set
    /** When a computer was last heard from, and what it last said of itself: "syncing 12 of 40", "in step". */
    @Volatile var heard = 0L; private set
    @Volatile var says = ""; private set
    /** Called, on any thread, when something here is to be shown anew. */
    @Volatile var changed: () -> Unit = {}
    /** Shows page id on the tablet; no when Hone isn't what it shows. */
    @Volatile var open: (String) -> Boolean = { false }
    private var news = 1; private var wanted = 0

    fun start(port: Int = 0) = server.start(port)
    fun stop() { server.stop(); synchronized(lock) { lock.notifyAll() } }

    /** Tells the computers something changed here; [sync]: you'd like them to sync now. */
    fun tell(sync: Boolean = false) = synchronized(lock) { news++; if (sync) wanted++; lock.notifyAll() }

    /** Your word on [asking]: that the digits are the same, or not. */
    fun say(yes: Boolean) = synchronized(lock) { asking?.yes = yes; lock.notifyAll() }
    fun forget(c: Computer) { synchronized(lock) { computers = computers - c; save() }; changed() }
    private fun save() { val t = File(book.path + ".new"); t.writeText(Json.write(computers.map { mapOf("name" to it.name, "since" to it.since.toString(), "token" to it.token) })); if (!t.renameTo(book)) { book.writeText(t.readText()); t.delete() } }

    private fun no(why: String, code: Int = 403) = Answer.json(mapOf("error" to why), code)

    private fun answer(a: Asked): Answer {
        if (a.path.startsWith("/pair/")) return pair(a)
        val token = a.head["authorization"]?.removePrefix("Bearer ").orEmpty()
        val proof = Papers.hex(Papers.sha256(token.toByteArray()))
        if (computers.none { java.security.MessageDigest.isEqual(it.token.toByteArray(), proof.toByteArray()) }) return no("Not paired with this tablet.", 401)
        heard = System.currentTimeMillis()
        fun body() = Json.read(a.body.toString(Charsets.UTF_8)) as? Map<*, *> ?: throw IllegalArgumentException("Not a question.")
        fun Map<*, *>.s(k: String) = this[k] as? String ?: throw IllegalArgumentException("No $k.")
        try {
            return when (a.method + " " + a.path) {
                "POST /hello" -> { val m = body(); shelf.settings((m["wiki"] as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.toString() }); changed()
                    Answer.json(mapOf("device" to device(), "version" to VERSION, "theme" to theme()) + synchronized(lock) { mapOf("news" to news, "wanted" to wanted) }) }
                "GET /pages" -> Answer.json(mapOf("pages" to shelf.list().map { mapOf("id" to it.id, "path" to it.path, "hash" to it.hash, "left" to shelf.isLeft(it.id), "ink" to it.ink) }))
                "GET /page" -> shelf.text(a.query["path"].orEmpty())?.let { (t, f) -> Answer.json(mapOf("text" to t, "hash" to Shelf.hash(t), "drawings" to f)) } ?: no("No such page.", 404)
                "POST /page" -> { val m = body()
                    when (val r = shelf.put(m.s("path"), m["base"] as? String, m.s("text"), (m["picks"] as? List<*>).orEmpty().map { p -> Merge.Pick.entries.first { it.name.equals(p.toString(), true) } }, m["here"] as? String)) {
                        is Shelf.Put.Kept -> Answer.json(mapOf("text" to r.text, "hash" to r.hash))
                        is Shelf.Put.Clash -> Answer.json(mapOf("here" to r.here, "parts" to r.parts.map { p -> when (p) { is Merge.Part.Same -> mapOf("text" to p.text); is Merge.Part.Clash -> mapOf("base" to p.base, "tablet" to p.here, "computer" to p.there) } }), 409)
                    } }
                "POST /remove" -> { val m = body(); if (shelf.remove(m.s("path"), m.s("hash"))) Answer.json(mapOf("ok" to true)) else no("Changed on the tablet since.", 409) }
                "POST /move" -> { val m = body(); Answer.json(mapOf("ok" to shelf.move(m.s("from"), m.s("to")))) }
                "POST /file" -> { shelf.file(a.query["path"].orEmpty(), a.body); Answer.json(mapOf("ok" to true)) }
                "GET /drawing" -> shelf.drawing(a.query["path"].orEmpty())?.let { Answer(200, it, "image/png") } ?: no("No such drawing.", 404)
                "POST /kit" -> { val m = body(); (m["themes"] as? Map<*, *>)?.let { t -> kit?.themes(t.entries.associate { it.key.toString() to it.value.toString() }) }
                    (m["palettes"] as? String)?.let { kit?.palettes(it) }; Answer.json(mapOf("theme" to theme(), "palettes" to kit?.palettes().orEmpty())) }
                "POST /open" -> { val id = body().s("path").let { p -> shelf.list().firstOrNull { it.path == p }?.id } ?: return no("No such page.", 404)
                    if (open(id)) Answer.json(mapOf("ok" to true)) else no("Hone isn't in front on the tablet.", 409) }
                "POST /says" -> { says = body().s("text").take(200); changed(); Answer.json(mapOf("ok" to true)) }
                "GET /wait" -> { val seen = a.query["news"]?.toIntOrNull() ?: 0; val until = System.nanoTime() + (a.query["for"]?.toLongOrNull() ?: 25).coerceIn(0, 55) * 1_000_000_000L
                    synchronized(lock) { while (news == seen) { val left = (until - System.nanoTime()) / 1_000_000; if (left <= 0) break; lock.wait(left) } }
                    val t = theme(); Answer.json(synchronized(lock) { mapOf("news" to news, "wanted" to wanted, "theme" to t) }) }
                else -> no("Nothing there.", 404)
            }
        } catch (e: Shelf.Busy) { return no(e.message!!, 503) } catch (e: Shelf.Kept) { return no(e.message!!) }
    }

    private fun pair(a: Asked): Answer {
        if (!pairing || a.method != "POST") return no("Open the wiki page of Hone's settings on the tablet first.")
        val m = Json.read(a.body.toString(Charsets.UTF_8)) as? Map<*, *> ?: return no("Not a question.", 400)
        when (a.path) {
            "/pair/start" -> {
                val name = (m["name"] as? String).orEmpty().filter { !it.isISOControl() }.take(40).ifBlank { "A computer" }
                val q = Asking(name, m["promise"] as? String ?: return no("No promise.", 400), Papers.hex(Papers.random(16)), System.currentTimeMillis())
                synchronized(lock) {
                    // one at a time: a stranger can't take the place of the digits you are looking at
                    asking?.let { if (it.yes == null && System.currentTimeMillis() - it.at < 120_000) return no("Another computer is being paired.", 409) }
                    asking = q
                }
                return Answer.json(mapOf("number" to q.mine, "pin" to pin, "device" to device()))
            }
            "/pair/open" -> {
                val n = m["number"] as? String ?: return no("No number.", 400)
                synchronized(lock) {
                    val q = asking ?: return no("Not asked.", 409)
                    if (q.digits != null || Papers.hex(Papers.sha256(n.toByteArray())) != q.promise) { asking = null; return no("That isn't the number that was promised.") }
                    q.digits = digits(pin, n, q.mine)
                }
                changed(); return Answer.json(mapOf("ok" to true))
            }
            "/pair/finish" -> {
                val n = m["number"] as? String ?: return no("No number.", 400)
                val until = System.nanoTime() + 25_000_000_000L
                synchronized(lock) {
                    while (true) {
                        val q = asking ?: return no("It was called off on the tablet.")
                        if (q.digits == null || digits(pin, n, q.mine) != q.digits) return no("Not asked.", 409)
                        if (q.yes == true) {
                            val token = Base64.getUrlEncoder().withoutPadding().encodeToString(Papers.random(32))
                            // only its fingerprint is kept
                            computers = computers + Computer(q.name, System.currentTimeMillis(), Papers.hex(Papers.sha256(token.toByteArray()))); save()
                            pairing = false   // the next one is let in by you again
                            changed(); return Answer.json(mapOf("token" to token))
                        }
                        if (q.yes == false) { asking = null; changed(); return no("You said no on the tablet.") }
                        val left = (until - System.nanoTime()) / 1_000_000; if (left <= 0) return Answer.json(mapOf("wait" to true)); lock.wait(left)
                    }
                    @Suppress("UNREACHABLE_CODE") return no("", 500)
                }
            }
        }
        return no("Nothing there.", 404)
    }

    companion object {
        /** Goes up when a computer has to know: what is asked and answered changed. */
        const val VERSION = 1
        /** How the tablet is called on the network. */
        const val SERVICE = "_hone._tcp"
        const val PORT = 48626
        fun digits(pin: String, computer: String, tablet: String) = "%06d".format(java.nio.ByteBuffer.wrap(Papers.sha256("$pin|$computer|$tablet".toByteArray())).int.toLong().and(0xffffffffL) % 1_000_000)
    }
}

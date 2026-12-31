package dev.voidfemme.hone.core.link

import dev.voidfemme.hone.core.*
import dev.voidfemme.hone.core.link.PagesInMemory.Companion.page
import dev.voidfemme.hone.core.link.PagesInMemory.Companion.word
import dev.voidfemme.hone.core.wiki.Merge
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URL
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/** A computer pairs with the tablet and keeps a wiki the same as its pages, over the wire. */
class LinkTest {
    @get:Rule val tmp = TemporaryFolder()
    private val pages = PagesInMemory()
    private val shelf by lazy { Shelf(File(tmp.root, "wiki"), pages) }
    private var link: Link? = null
    @After fun stop() { link?.stop() }

    /** Asks as the computer does: only a tablet with key [pin]. */
    private inner class Computer(val port: Int, var pin: String? = null) {
        var token = ""
        fun ask(method: String, path: String, body: Any? = null): Pair<Int, Any?> = raw(method, path, body?.let { Json.write(it).toByteArray() }).let { (c, b) -> c to Json.read(String(b)) }
        fun raw(method: String, path: String, body: ByteArray?): Pair<Int, ByteArray> {
            val c = URL("https://127.0.0.1:$port$path").openConnection(java.net.Proxy.NO_PROXY) as HttpsURLConnection
            c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) { val p = "sha256//" + java.util.Base64.getEncoder().encodeToString(Papers.sha256(c[0].publicKey.encoded)); if (pin != null && pin != p) throw java.security.cert.CertificateException("another key") }
                override fun getAcceptedIssuers() = arrayOf<X509Certificate>()
            }), null) }.socketFactory
            c.setHostnameVerifier { _, _ -> true }
            c.requestMethod = method; c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body) } }
            val code = c.responseCode
            return code to ((if (code < 400) c.inputStream else c.errorStream)?.readBytes() ?: ByteArray(0))
        }
        fun pair(l: Link, yes: Boolean = true): Pair<Int, Any?> {
            val n = "a number of its own"
            val a = ask("POST", "/pair/start", mapOf("name" to "desk", "promise" to Papers.hex(Papers.sha256(n.toByteArray())))).second as Map<*, *>
            pin = a["pin"] as String
            assertEquals(200, ask("POST", "/pair/open", mapOf("number" to n)).first)
            assertEquals("desk", l.asking!!.name); assertEquals("both show the same", Link.digits(pin!!, n, a["number"] as String), l.asking!!.digits)
            thread { Thread.sleep(100); l.say(yes) }
            return ask("POST", "/pair/finish", mapOf("number" to n)).also { token = (it.second as Map<*, *>)["token"] as? String ?: "" }
        }
        fun paths() = ((ask("GET", "/pages").second as Map<*, *>)["pages"] as List<*>).map { (it as Map<*, *>)["path"] as String }.sorted()
        fun text(path: String) = (ask("GET", "/page?path=" + java.net.URLEncoder.encode(path, "UTF-8")).second as Map<*, *>)["text"] as String?
    }
    private fun paired(): Computer { val l = Link(File(tmp.root, "link"), shelf, { "Tablet" }, { mapOf("name" to "paper") }); link = l; l.start(); l.pairing = true; return Computer(l.port).also { assertEquals(200, it.pair(l).first); l.pairing = false } }

    // ---------- pairing ----------

    @Test fun nobodyIsAnsweredWhoWasNotPaired() {
        val l = Link(File(tmp.root, "link"), shelf, { "Tablet" }, { null }); link = l; l.start()
        val c = Computer(l.port)
        assertEquals(401, c.ask("GET", "/pages").first)
        assertEquals("the page for it isn't open", 403, c.ask("POST", "/pair/start", mapOf("name" to "x", "promise" to "y")).first)
        l.pairing = true
        assertEquals("you said no", 403, c.pair(l, yes = false).first); assertEquals(401, c.ask("GET", "/pages").first)
        assertEquals(200, c.pair(l).first); assertEquals(200, c.ask("GET", "/pages").first)
        // the same after the app was closed
        l.stop(); val again = Link(File(tmp.root, "link"), shelf, { "Tablet" }, { null }); link = again; again.start()
        assertEquals(l.pin, again.pin)
        val d = Computer(again.port, c.pin).also { it.token = c.token }
        assertEquals(200, d.ask("GET", "/pages").first)
        assertFalse("its word isn't written down", File(tmp.root, "link/computers.json").readText().contains(c.token))
        again.forget(again.computers.single()); assertEquals(401, d.ask("GET", "/pages").first)
    }

    @Test fun aNumberThatWasNotPromisedEndsIt() {
        val l = Link(File(tmp.root, "link"), shelf, { "Tablet" }, { null }); link = l; l.start(); l.pairing = true
        val c = Computer(l.port)
        c.ask("POST", "/pair/start", mapOf("name" to "x", "promise" to Papers.hex(Papers.sha256("one".toByteArray()))))
        assertEquals(409, c.ask("POST", "/pair/start", mapOf("name" to "y", "promise" to "z")).first)
        assertEquals(403, c.ask("POST", "/pair/open", mapOf("number" to "two")).first)
        assertNull(l.asking)
    }

    @Test fun whatIsNoQuestionIsTurnedAway() {
        val c = paired()
        assertEquals(404, c.ask("GET", "/nothing").first)
        assertEquals(400, c.raw("POST", "/page", "{\"path\":".toByteArray()).first)
        for (p in listOf("../out.md", "/etc/x.md", "a/../../b.md", "a.txt", "")) assertEquals(p, 400, c.ask("POST", "/page", mapOf("path" to p, "text" to "x")).first)
        assertEquals(400, c.raw("POST", "/file?path=..%2Fkey", byteArrayOf(1)).first)
        assertEquals(200, c.ask("GET", "/pages").first)
    }

    // ---------- the pages ----------

    @Test fun pagesGoBothWays() {
        pages.set(page("doc-000001", "# Garden", "two words"))
        val c = paired()
        assertEquals(listOf("Hone/Garden.md"), c.paths())
        assertEquals("# Garden\n\ntwo words\n", c.text("Hone/Garden.md"))
        assertEquals(200, c.ask("POST", "/page", mapOf("path" to "diary/2026-12-30.md", "text" to "Went to [[/Hone/Garden|the garden]] and [[Nowhere]].\n")).first)
        val d = pages.docs["doc-000002"]!!
        assertEquals("2026-12-30", d.meta.title)
        assertEquals("doc:doc-000001", d.words.first { it.text?.text == "garden" }.style.link)
        assertEquals("wiki:/diary/Nowhere", d.words.last().style.link)
        assertEquals("Went to [[/Hone/Garden|the garden]] and [[Nowhere]].\n", c.text("diary/2026-12-30.md"))
        // changed on both
        val garden = pages.docs["doc-000001"]!!
        pages.set(garden.copy(paragraphs = garden.paragraphs + Paragraph(listOf(word("here")))))
        val r = c.ask("POST", "/page", mapOf("path" to "Hone/Garden.md", "base" to "# Garden\n\ntwo words\n", "text" to "# Garden\n\ntwo more words\n"))
        assertEquals("# Garden\n\ntwo more words\n\nhere\n", (r.second as Map<*, *>)["text"])
        val now = pages.docs["doc-000001"]!!
        assertEquals("# Garden two more words here", now.words.joinToString(" ") { it.text!!.text!! })
        assertTrue("what was there is the same ink", garden.words.all { w -> now.words.any { it === w } })
    }

    @Test fun theSameWordsChangedOnBothAreYoursToChoose() {
        pages.set(page("doc-000001", "a b c")); val c = paired(); val path = c.paths().single()
        val was = c.text(path)!!
        val d = pages.docs["doc-000001"]!!; pages.set(d.copy(paragraphs = listOf(Paragraph(listOf(d.words[0], word("tablet"), d.words[2])))))
        val (code, r) = c.ask("POST", "/page", mapOf("path" to path, "base" to was, "text" to "a computer c\n"))
        assertEquals(409, code); r as Map<*, *>
        assertEquals(mapOf("base" to "b", "tablet" to "tablet", "computer" to "computer"), (r["parts"] as List<*>)[1])
        assertEquals("nothing changed yet", "a tablet c\n", c.text(path))
        val ok = c.ask("POST", "/page", mapOf("path" to path, "base" to was, "text" to "a computer c\n", "picks" to listOf("both"), "here" to r["here"]))
        assertEquals("a tablet computer c\n", (ok.second as Map<*, *>)["text"])
        assertEquals("a tablet computer c\n", c.text(path))
        // a choice made about a page that has changed again since isn't taken
        assertEquals(409, c.ask("POST", "/page", mapOf("path" to path, "base" to was, "text" to "a computer c\n", "picks" to listOf("there"), "here" to r["here"])).first)
    }

    @Test fun writingOnThePageMeanwhileIsNotLost() {
        pages.set(page("doc-000001", "one two")); val c = paired(); val path = c.paths().single(); val was = c.text(path)!!
        pages.meanwhile = { val d = pages.docs["doc-000001"]!!; pages.set(d.copy(paragraphs = d.paragraphs + Paragraph(listOf(word("three"))))) }
        val r = c.ask("POST", "/page", mapOf("path" to path, "base" to was, "text" to "zero one two\n"))
        assertEquals("zero one two\n\nthree\n", (r.second as Map<*, *>)["text"])
    }

    @Test fun namesAndThrowingAwayGoAcross() {
        pages.set(page("doc-000001", "Garden plan")); val c = paired(); c.paths()
        c.ask("POST", "/page", mapOf("path" to "a/One.md", "text" to "see [[../Hone/Garden plan]]\n"))
        assertEquals(mapOf("ok" to true), c.ask("POST", "/move", mapOf("from" to "Hone/Garden plan.md", "to" to "a/Beds.md")).second)
        assertEquals("Beds", pages.docs["doc-000001"]!!.meta.title)
        c.paths(); assertEquals("what links to it says so", "see [[Beds]]\n", c.text("a/One.md"))
        // named on the tablet
        pages.docs["doc-000001"]!!.let { pages.set(it.copy(meta = it.meta.copy(title = "Rows: north/south"))) }
        assertEquals(listOf("a/One.md", "a/Rows north south.md"), c.paths())
        val t = c.text("a/One.md")!!
        assertEquals("changed on the tablet since", 409, c.ask("POST", "/remove", mapOf("path" to "a/One.md", "hash" to Shelf.hash("x"))).first)
        assertEquals(200, c.ask("POST", "/remove", mapOf("path" to "a/One.md", "hash" to Shelf.hash(t))).first)
        assertEquals(1, pages.removed.size); assertEquals(listOf("a/Rows north south.md"), c.paths())
    }

    @Test fun everyKindOfLinkFollowsARename() {
        val c = paired(); fun put(p: String, t: String) = assertEquals(200, c.ask("POST", "/page", mapOf("path" to p, "text" to t)).first)
        put("sub/Old name.md", "to [[Else]], [there](../Top.md#part) and ![](pic.png)\n"); put("Top.md", "top\n")
        put("a.md", "[[sub/Old name]] [[sub/Old name#here|so]] [t](sub/Old%20name.md) [[/sub/Old name]] `[[sub/Old name]]` [[Other]]\n\n```\n[[sub/Old name]]\n```\n")
        val ink = page("doc-000009", "see Old"); pages.set(ink.copy(paragraphs = ink.paragraphs.map { p -> p.copy(items = p.items.map { w -> (w as DocWord).let { if (it.text!!.text == "Old") it.copy(style = it.style.copy(link = WordStyle.docLink("doc-000001"))) else it } }) })); c.paths()
        assertEquals(mapOf("ok" to true), c.ask("POST", "/move", mapOf("from" to "sub/Old name.md", "to" to "New (1).md")).second); c.paths()
        assertEquals("[[New (1)]] [[New (1)#here|so]] [t](New%20%281%29.md) [[/New (1)]] `[[sub/Old name]]` [[Other]]\n\n```\n[[sub/Old name]]\n```\n", c.text("a.md"))
        assertEquals("what it links to is still there", "to [[sub/Else]], [there](Top.md#part) and ![](sub/pic.png)\n", c.text("New (1).md"))
        assertEquals("your ink stays", "see [Old](../New%20%281%29)\n", c.text("Hone/see Old.md")); assertTrue(pages.docs["doc-000009"]!!.words.all { it.main[0].tags.isEmpty() })
    }

    @Test fun picturesAndDrawingsGoAcross() {
        val fig = DocFigure(Doc.newId(), listOf(PagesInMemory.ink(9)))
        pages.set(Doc.empty("doc-000001").copy(paragraphs = listOf(Paragraph(listOf(word("Tree"))), Paragraph(listOf(fig)))))
        val c = paired(); val path = c.paths().single()
        val r = c.ask("GET", "/page?path=" + path).second as Map<*, *>
        val at = (r["drawings"] as Map<*, *>).keys.single() as String
        assertEquals("Tree\n\n![drawing](../$at)\n", r["text"])
        assertEquals("picture of ${fig.id}", String(c.raw("GET", "/drawing?path=$at", null).second))
        assertEquals(200, c.raw("POST", "/file?path=img%2Fa%20b.png", byteArrayOf(1, 2, 3)).first)
        c.ask("POST", "/page", mapOf("path" to "p/P.md", "text" to "x\n\n![](../img/a%20b.png)\n"))
        assertTrue(pages.docs["doc-000002"]!!.paragraphs[1].items.single() is DocFigure)
        assertEquals("x\n\n![](../img/a%20b.png)\n", c.text("p/P.md"))
    }

    @Test fun onlyWhatChangedIsLookedAt() {
        for (k in 1..30) pages.set(page("doc-%06d".format(k), "page $k"))
        val c = paired(); assertEquals(30, c.paths().size)
        val before = pages.loads; c.paths(); assertEquals(before, pages.loads)
        pages.set(page("doc-000007", "page 7 more")); c.paths(); assertTrue(pages.loads - before <= 3)
        // the same after the app was closed
        val again = Shelf(File(tmp.root, "wiki"), pages); val n = pages.loads; assertEquals(30, again.list().size); assertEquals(n, pages.loads)
    }

    /** The tablet's screen asks these: they can't wait for a look at every page to end. */
    @Test fun theScreenNeverWaitsForASync() {
        for (i in 1..3) pages.set(page("doc-00000$i", "page $i")); shelf.list()
        val at = shelf.path("doc-000001")!!; val began = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1)
        val look = Thread { shelf.list { _, _ -> began.countDown(); go.await() } }.apply { start() }; began.await()
        val asked = java.util.concurrent.FutureTask { shelf.leave("doc-000001", true) { Thread(it).start() }; Triple(shelf.isLeft("doc-000001"), shelf.path("doc-000001"), shelf.page(at.removeSuffix(".md"))) }
        Thread(asked).start()
        try { assertEquals(Triple(true, at, "doc-000001"), asked.get(5, java.util.concurrent.TimeUnit.SECONDS)) } finally { go.countDown() }
        look.join(); for (n in 1..200) if (runCatching { shelf.text(at) }.isFailure) break else Thread.sleep(10)
        assertTrue(runCatching { shelf.text(at) }.exceptionOrNull() is Shelf.Kept)
        shelf.leave("doc-000001", false); assertFalse(shelf.isLeft("doc-000001")); assertEquals("page 1\n", shelf.text(at)!!.first)
    }

    @Test fun aPageLeftOutIsLeftAlone() {
        pages.set(page("doc-000001", "mine")); val c = paired(); c.paths(); shelf.leave("doc-000001", true)
        assertEquals(true, (((c.ask("GET", "/pages").second as Map<*, *>)["pages"] as List<*>).single() as Map<*, *>)["left"])
        assertEquals(403, c.ask("GET", "/page?path=" + c.paths().single()).first)
        assertEquals(403, c.ask("POST", "/page", mapOf("path" to c.paths().single(), "text" to "other")).first)
        assertEquals("mine", pages.docs["doc-000001"]!!.toPlainText())
    }

    @Test fun waitingEndsWhenSomethingChanges() {
        val c = paired(); val n = ((c.ask("POST", "/hello", mapOf("wiki" to emptyMap<String, String>())).second as Map<*, *>)["news"] as Double).toInt()
        thread { Thread.sleep(200); link!!.tell(sync = true) }
        val t = System.nanoTime(); val r = c.ask("GET", "/wait?news=$n&for=20").second as Map<*, *>
        assertTrue(System.nanoTime() - t < 5_000_000_000); assertEquals(1.0, r["wanted"]); assertEquals(mapOf("name" to "paper"), r["theme"])
    }

    @Test fun jsonComesBackAsItWas() {
        val v = mapOf("a" to listOf(1.0, true, null, "q\"\\\n\u2028é"), "b" to emptyMap<String, Any>())
        assertEquals(v, Json.read(Json.write(v)))
        for (bad in listOf("", "{", "[1,]", "{\"a\"}", "nul", "[1] 2", "\"\\u12\"", "[".repeat(100))) assertThrows(IllegalArgumentException::class.java) { Json.read(bad) }
    }
}

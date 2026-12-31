package dev.voidfemme.hone

import dev.voidfemme.hone.core.Doc
import dev.voidfemme.hone.core.Tags
import dev.voidfemme.hone.core.TypedText
import dev.voidfemme.hone.core.isMade
import dev.voidfemme.hone.core.link.Json
import dev.voidfemme.hone.core.link.Link
import dev.voidfemme.hone.core.link.Papers
import dev.voidfemme.hone.core.wiki.WikiTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.FutureTask
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** A wiki on a computer kept the same as Hone's pages: turned on, paired and used through the screen and the network. */
class WikiSyncTest : Drawers() {
    private var token = ""
    private val wiki get() = Wiki.of(page.activity)

    /** Asked from a thread of its own while the tablet goes on: a computer doesn't wait for the test. */
    private fun raw(method: String, path: String, body: ByteArray? = null): Pair<Int, ByteArray> {
        val port = wiki.link!!.port
        val t = FutureTask {
            val c = URL("https://127.0.0.1:$port$path").openConnection(java.net.Proxy.NO_PROXY) as HttpsURLConnection
            c.sslSocketFactory = SSLContext.getInstance("TLS").apply { init(null, arrayOf(object : X509TrustManager {
                override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
                override fun checkServerTrusted(c: Array<X509Certificate>, a: String) = Unit
                override fun getAcceptedIssuers() = arrayOf<X509Certificate>()
            }), null) }.socketFactory
            c.setHostnameVerifier { _, _ -> true }
            c.requestMethod = method; c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body) } }
            val code = c.responseCode
            code to ((if (code < 400) c.inputStream else c.errorStream)?.readBytes() ?: ByteArray(0))
        }
        Thread(t).start(); wait("$method $path") { t.isDone }; return t.get()
    }
    private fun ask(method: String, path: String, body: Any? = null) = raw(method, path, body?.let { Json.write(it).toByteArray() }).let { (c, b) -> c to Json.read(String(b)) as Map<*, *> }
    private fun paths() = (ask("GET", "/pages").second["pages"] as List<*>).map { (it as Map<*, *>)["path"] as String }
    private fun text(path: String) = ask("GET", "/page?path=" + java.net.URLEncoder.encode(path, "UTF-8")).second["text"] as String?
    private fun saved(id: String): Doc { var d: Doc? = null; DocIo.run({ DocIo.load(Engine.get(page.activity).store, id) }) { d = it.getOrThrow() }; wait("page $id") { d != null }; return d!! }

    /** Turned on in settings, as a finger does. */
    private fun turnOn() {
        pull("settings", 6); pressIn("sync with a wiki")
        assertTrue(page.settings.wikiOn)
        val i = shadowOf(page.activity.application).nextStartedService; assertEquals(WikiService::class.java.name, i.component!!.className)
        Robolectric.buildService(WikiService::class.java, i).create().startCommand(0, 1)
        wait("the door") { wiki.link != null && find("pair a computer") != null }
    }
    private fun pair(answer: String = "the numbers are the same"): Int {
        pressIn("pair a computer"); assertNotNull(find("stop pairing")); picture("wiki-pairing")
        val n = "its own number"
        val a = ask("POST", "/pair/start", mapOf("name" to "desk", "promise" to Papers.hex(Papers.sha256(n.toByteArray())))).second
        ask("POST", "/pair/open", mapOf("number" to n)); idle(200)
        val digits = Link.digits(a["pin"] as String, n, a["number"] as String)
        assertNotNull("both show $digits", find(digits.toList().joinToString(" "))); picture("wiki-digits")
        pressIn(answer)
        val (code, r) = ask("POST", "/pair/finish", mapOf("number" to n)); token = r["token"] as? String ?: ""; idle(200)
        return code
    }
    private fun ready() { turnOn(); assertEquals(200, pair()); press("settings"); idle(300); ask("POST", "/hello", mapOf("wiki" to mapOf("syntax" to "markdown", "ext" to ".md", "colour" to "labels"))) }

    @org.junit.Before fun fresh() { Wiki.forget(); Wiki.shows(page) }
    @After fun over() { Wiki.forget(); var o = false; DocIo.run({}) { o = true }; wait("the saves") { o } }

    @Test fun itIsOffUntilYouTurnItOn() {
        assertFalse(page.settings.wikiOn); assertNull(wiki.link)
        turnOn(); assertEquals(401, raw("GET", "/pages").first)
        assertEquals(403, pair("the numbers are not the same")); assertEquals(401, raw("GET", "/pages").first)
        pressIn("stop pairing"); assertEquals(200, pair()); assertEquals(200, raw("GET", "/pages").first)
        key("ask the computer to sync now"); key("forget desk"); picture("wiki-paired")
        press("settings"); idle(300); assertFalse("nobody new once the drawer is in", wiki.link!!.pairing)
        pull("settings", 6); pressIn("sync with a wiki"); wait("the door shut") { wiki.link == null }
    }

    @Test fun anEditOnTheComputerIsOnThePageInFront() {
        given("hello there old friend"); page.setDetails("Letter", ""); ready()
        val at = paths().single { "Letter" in it }; val was = text(at)!!; assertEquals("hello there old friend\n", was)
        val had = words
        val (code, r) = ask("POST", "/page", mapOf("path" to at, "base" to was, "text" to "hello **there** my old friend\n\n- [ ] write back\n- [X] ;;by hand;;\n\n```\nx  =  1\n```\n"))
        assertEquals(200, code); idle(600)
        assertEquals("hello there my old friend [] write back [] by hand ``` x = 1 ```", words.joinToString(" ") { it.text?.text ?: "…" })
        for (w in had) assertSame("the same ink", w.main, words.first { it.id == w.id }.main)
        assertTrue(words[1].style.bold)
        val my = words[2]; assertEquals(WikiTags.WIKI, my.main[0].tags[WikiTags.BY]); assertEquals("labels", my.main[0].tags[Tags.TINT]); assertTrue(TypedText.isTypeface(my))
        assertFalse("in your letters", TypedText.isTypeface(words.first { it.text?.text == "hand" }))
        idle(1000); picture("wiki-edited")
        assertEquals("nothing left to say", r["text"], text(at))
        // written on the tablet since: only that line is another
        page.undoLast(); idle(400); assertEquals(had.map { it.id }, words.map { it.id }); page.redoLast(); idle(400)
        page.caretAtEnd(); page.paragraphBreak(); given("bye"); page.removeCaret()
        assertEquals("" + r["text"] + "\nbye\n", text(at))
    }

    @Test fun aWikiComesInAndGoesBackLetterForLetter() {
        ready()
        val a = "# Garden   plan\n\nSee [[Tools]] and [the seeds](seeds/2027) *soon*,\nor not.\n\n* one\n* two\n  - deep\n\n| a | b |\n|:--|--:|\n| 1 | 2 |\n\n> said\n"; val b = "Tools: spade, rake\n"
        assertEquals(200, ask("POST", "/page", mapOf("path" to "Garden.md", "text" to a)).first)
        assertEquals(200, ask("POST", "/page", mapOf("path" to "Tools.md", "text" to b)).first)
        assertEquals(a, text("Garden.md")); assertEquals(b, text("Tools.md"))
        val id = wiki.shelf.page("Garden")!!
        page.openAt(id); wait("the page") { page.document.id == id && words.isNotEmpty() }; idle(600); picture("wiki-garden")
        assertEquals("Garden", page.title()); assertEquals("opening it changed nothing", a, text("Garden.md"))
        // the link was made before there was such a page
        page.openLink(words.first { it.text?.text == "Tools" }.style.link!!); wait("Tools") { page.document.id == wiki.shelf.page("Tools") }
    }

    @Test fun aPageThatIsNotInFrontKeepsACopyOfHowItWas() {
        ready(); ask("POST", "/page", mapOf("path" to "One.md", "text" to "one\n")); val id = wiki.shelf.page("One")!!
        ask("POST", "/page", mapOf("path" to "One.md", "base" to "one\n", "text" to "one two\n"))
        assertEquals(listOf("one", "two"), saved(id).words.map { it.text?.text })
        assertEquals("before syncing", Engine.get(page.activity).store.checkpoints(id).single().note)
        ask("POST", "/remove", mapOf("path" to "One.md", "hash" to dev.voidfemme.hone.core.link.Shelf.hash("one two\n"))); idle(200)
        assertFalse(page.exists(id)); assertTrue("it can be brought back", Engine.get(page.activity).store.discarded().any { it.id == id })
    }

    @Test fun drawingsPicturesThemesAndPalettes() {
        ready()
        val png = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(40, 20, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        assertEquals(200, raw("POST", "/file?path=img%2Fa.png", png).first)
        ask("POST", "/page", mapOf("path" to "P.md", "text" to "![](img/a.png)\n\n![](img/none.png)\n"))
        val d = saved(wiki.shelf.page("P")!!); assertNotNull(d.items.filterIsInstance<dev.voidfemme.hone.core.DocFigure>().single().imageFile)
        assertEquals("![](img/a.png)\n\n![](img/none.png)\n", text("P.md"))
        val r = ask("POST", "/kit", mapOf("themes" to mapOf("Dusk" to "seed = #334455\nmode = dark\npage = #101820\n"), "palettes" to "= garden\n#f5c518 yellow")).second; idle(100)
        assertEquals("Bauhaus", (r["theme"] as Map<*, *>)["name"]); assertEquals("garden", page.settings.palettes.all.single().name)
        pull("settings", 5); pressIn("theme from your wiki: Dusk"); assertTrue(Ui.theme.dark); picture("wiki-theme")
        assertTrue((ask("GET", "/wait?news=0&for=0").second["theme"] as Map<*, *>)["conf"].toString().contains("#101820"))
    }

    /** On the page of settings where it was paired, with a sync that takes its time. */
    @Test fun theScreenGoesOnWhileAComputerSyncs() {
        given("hello"); turnOn(); assertEquals(200, pair()); ask("GET", "/pages")
        val began = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1)
        val sync = FutureTask { wiki.shelf.list { _, _ -> began.countDown(); go.await(12, java.util.concurrent.TimeUnit.SECONDS) } }
        Thread(sync).start(); wait("the sync") { began.count == 0L }
        try {
            val t = System.nanoTime()
            ask("POST", "/says", mapOf("text" to "Syncing 1 of 40.")); idle(1500); assertTrue("it says how far", views().filterIsInstance<android.widget.TextView>().any { "Syncing 1 of 40." in it.text.toString() })
            pressIn("this page in the wiki"); idle(200)
            page.openLink("wiki:/Nowhere"); page.undoLast(); page.redoLast(); idle(300)
            val took = (System.nanoTime() - t) / 1_000_000; assertTrue("the screen stood still for $took ms", took < 6000); assertFalse(sync.isDone)
            assertTrue("it shows at once", wiki.shelf.isLeft(page.document.id))
        } finally { go.countDown() }
        wait("the sync's end") { sync.isDone }; val at = sync.get().single { it.id == page.document.id }.path
        wait("left out") { raw("GET", "/page?path=" + java.net.URLEncoder.encode(at, "UTF-8")).first == 403 }
    }

    @Test fun aPageCanBeLeftOut() {
        given("private"); ready(); val at = paths().single { "Index" in it }
        pull("settings", 6); pressIn("this page in the wiki"); assertEquals(403, raw("GET", "/page?path=" + java.net.URLEncoder.encode(at, "UTF-8")).first)
        pressIn("this page in the wiki"); assertEquals("private\n", text(at))
    }
}

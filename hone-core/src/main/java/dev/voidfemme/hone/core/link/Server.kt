package dev.voidfemme.hone.core.link

import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext

class Asked(val method: String, val path: String, val query: Map<String, String>, val head: Map<String, String>, val body: ByteArray, val from: String)
class Answer(val code: Int, val body: ByteArray, val type: String = "application/json") {
    companion object { fun json(v: Any?, code: Int = 200) = Answer(code, Json.write(v).toByteArray()) }
}

/** A small HTTPS server: one question to a connection, which is all curl needs. */
class Server(private val tls: SSLContext, private val answer: (Asked) -> Answer) {
    private var socket: ServerSocket? = null
    // a few at a time: more than any computer in use asks, and no stranger can use the tablet up
    private val pool = ThreadPoolExecutor(0, 24, 30, TimeUnit.SECONDS, SynchronousQueue()) { r -> Thread(r, "hone-link").apply { isDaemon = true } }
    val port get() = socket?.localPort ?: 0

    /** Listens on [port], or on any free one when that's taken. */
    fun start(port: Int = 0) {
        val s = tls.serverSocketFactory.createServerSocket()
        s.reuseAddress = true
        try { s.bind(InetSocketAddress(port)) } catch (e: java.io.IOException) { if (port == 0) throw e; s.bind(InetSocketAddress(0)) }
        socket = s
        Thread({
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: java.io.IOException) { if (s.isClosed) break; Thread.sleep(50); continue }
                try { pool.execute { c.use { runCatching { serve(it) } } } } catch (_: java.util.concurrent.RejectedExecutionException) { runCatching { c.close() } }
            }
        }, "hone-link-door").apply { isDaemon = true }.start()
    }
    fun stop() { runCatching { socket?.close() }; socket = null; pool.shutdownNow() }

    private fun serve(c: Socket) {
        c.soTimeout = 20_000
        val i = BufferedInputStream(c.getInputStream())
        val out = c.getOutputStream()
        fun send(a: Answer) {
            out.write("HTTP/1.1 ${a.code} ${if (a.code < 300) "OK" else "No"}\r\nContent-Type: ${a.type}\r\nContent-Length: ${a.body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            out.write(a.body); out.flush()
        }
        val first = line(i)?.split(' ') ?: return
        if (first.size < 3) return send(Answer(400, ByteArray(0)))
        val head = HashMap<String, String>()
        while (true) { val l = line(i) ?: return; if (l.isEmpty()) break; if (head.size > 60) return; l.indexOf(':').let { if (it > 0) head[l.substring(0, it).trim().lowercase()] = l.substring(it + 1).trim() } }
        val size = head["content-length"]?.toLongOrNull() ?: 0
        if (size < 0 || size > MOST || head.containsKey("transfer-encoding")) return send(Answer(413, ByteArray(0)))
        if (head["expect"].equals("100-continue", true)) { out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); out.flush() }
        val body = ByteArray(size.toInt()); var n = 0
        while (n < body.size) { val r = i.read(body, n, body.size - n); if (r < 0) return; n += r }
        fun plain(s: String) = java.net.URLDecoder.decode(s, "UTF-8")
        val (path, q) = first[1].split('?', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val a = try {
            answer(Asked(first[0], plain(path), q.split('&').filter { '=' in it }.associate { plain(it.substringBefore('=')) to plain(it.substringAfter('=')) }, head, body, c.inetAddress?.hostAddress ?: ""))
        } catch (e: IllegalArgumentException) { Answer.json(mapOf("error" to (e.message ?: "not understood")), 400)
        // out of memory too: the computer is told, instead of finding the line dead
        } catch (e: Throwable) { Answer.json(mapOf("error" to if (e is OutOfMemoryError) "Hone ran out of memory on this page." else if (e is Error) (e.cause ?: e).toString().take(300) else e.message ?: e.javaClass.simpleName), 500) }
        send(a)
    }
    private fun line(i: InputStream): String? {
        val b = java.io.ByteArrayOutputStream()
        while (b.size() < 8192) { val c = i.read(); if (c < 0) return null; if (c == '\n'.code) return b.toString("UTF-8").trimEnd('\r'); b.write(c) }
        return null
    }
    companion object { const val MOST = 40_000_000L }
}

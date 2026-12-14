package mcc.app

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Test
import java.net.InetSocketAddress
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NtfyTest {
    private val msg = Ntfy.Message("Ready!", "Sopa de legumes is ready.", listOf("white_check_mark"), 4)

    @Test fun requestGoesToServerSlashTopicWithHeaders() {
        val r = Ntfy("https://ntfy.example.org/", " kitchen-mcc ", "tk_1").request(msg)
        assertEquals("https://ntfy.example.org/kitchen-mcc", r.url)
        assertEquals("Ready!", r.headers["Title"])
        assertEquals("white_check_mark", r.headers["Tags"])
        assertEquals("4", r.headers["Priority"])
        assertEquals("Bearer tk_1", r.headers["Authorization"])
        assertEquals("Sopa de legumes is ready.", r.body)
    }

    @Test fun defaultsAndOff() {
        assertEquals("https://ntfy.sh/t", Ntfy("", "t").request(msg).url)
        assertEquals("https://ntfy.lan/t", Ntfy("ntfy.lan", "t").request(msg).url)
        assertFalse("Authorization" in Ntfy("", "t").request(msg).headers)
        assertFalse(Ntfy("", "  ").enabled)
        assertEquals("no topic", Ntfy("", "").send(msg))
    }

    @Test fun nonAsciiTitlesAreEncodedWords() {
        assertEquals("=?UTF-8?B?RXN0w6EgcHJvbnRhIQ==?=", Ntfy.headerValue("Está pronta!"))
        assertEquals("plain", Ntfy.headerValue("plain"))
    }

    private var got: Triple<String, Map<String, String?>, String>? = null
    private var status = 200
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            got = Triple(x.requestURI.path, listOf("Title", "Priority", "Authorization").associateWith { x.requestHeaders.getFirst(it) },
                x.requestBody.readBytes().toString(Charsets.UTF_8))
            x.sendResponseHeaders(status, -1); x.close()
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"

    @After fun stop() = server.stop(0)

    @Test fun sendPostsTheText() {
        assertNull(Ntfy(base, "mcc", "abc").send(msg.copy(text = "Junte a cebola")))
        val (path, headers, body) = got!!
        assertEquals("/mcc", path)
        assertEquals("Ready!", headers["Title"]); assertEquals("4", headers["Priority"]); assertEquals("Bearer abc", headers["Authorization"])
        assertEquals("Junte a cebola", body)
    }

    @Test fun failuresAreReportedNotThrown() {
        status = 403
        assertEquals("HTTP 403", Ntfy(base, "mcc").send(msg))
        assertTrue(Ntfy("http://127.0.0.1:1", "mcc").send(msg)!!.isNotEmpty())
    }
}

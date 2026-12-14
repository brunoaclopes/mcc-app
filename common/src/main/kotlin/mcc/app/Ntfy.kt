package mcc.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.io.encoding.Base64

/**
 * Push alerts through an ntfy server (https://ntfy.sh or your own): one POST per alert, no account and no Home
 * Assistant needed. Anyone who knows the topic can read it, so the topic is the secret unless the server needs a
 * [token]. An empty [topic] means off.
 */
class Ntfy(server: String, topic: String, private val token: String = "") {
    data class Message(val title: String, val text: String, val tags: List<String> = emptyList(), val priority: Int = 3)
    data class Request(val url: String, val headers: Map<String, String>, val body: String)

    companion object {
        const val DEFAULT_SERVER = "https://ntfy.sh"

        /**
         * HTTP header values are Latin-1 at best; ntfy decodes RFC 2047 encoded words, so a title with "está" or a
         * recipe name with any accent goes as =?UTF-8?B?…?=. Plain ASCII stays readable.
         */
        fun headerValue(v: String): String =
            if (v.all { it.code in 0x20..0x7E }) v else "=?UTF-8?B?${Base64.encode(v.toByteArray(Charsets.UTF_8))}?="
    }

    private val server = server.trim().trimEnd('/').ifEmpty { DEFAULT_SERVER }
        .let { if ("://" in it) it else "https://$it" }
    private val topic = topic.trim().trim('/')

    val enabled get() = topic.isNotEmpty()

    fun request(m: Message): Request {
        val h = LinkedHashMap<String, String>()
        h["Title"] = headerValue(m.title)
        if (m.tags.isNotEmpty()) h["Tags"] = m.tags.joinToString(",")
        h["Priority"] = m.priority.coerceIn(1, 5).toString()
        if (token.isNotBlank()) h["Authorization"] = "Bearer ${token.trim()}"
        h["Content-Type"] = "text/plain; charset=utf-8"
        return Request("$server/${URLEncoder.encode(topic, "UTF-8")}", h, m.text)
    }

    /** Sends [m] on the calling thread (never the UI or serial thread). Returns null when sent, else why not. */
    fun send(m: Message): String? {
        if (!enabled) return "no topic"
        val r = request(m)
        return try {
            val c = URL(r.url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 5_000; c.readTimeout = 5_000; c.doOutput = true
            c.setRequestProperty("User-Agent", "mcc-app")
            r.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(r.body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            c.disconnect()
            if (code in 200..299) null else "HTTP $code"
        } catch (e: Exception) { e.message ?: e.javaClass.simpleName }
    }
}

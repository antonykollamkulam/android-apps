package app.phoneagent.remote

import app.phoneagent.data.SettingsStore
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Outbound-only mailbox. The phone calls the server. Nothing dials the phone.
 * The default server is the public ntfy.sh service, which needs no account.
 */
class MailboxClient(private val settings: SettingsStore) {
    data class Publish(val code: Int, val body: String, val error: String?)

    fun poll(topic: String, since: String): List<NtfyMessage> {
        val url = endpoint(topic) + "/json?poll=1&since=" + encode(since.ifBlank { "all" })
        val connection = open(url, "GET")
        connection.readTimeout = 25_000
        try {
            val code = connection.responseCode
            val text = read(connection, code)
            if (code !in 200..299) error("Mailbox returned HTTP $code")
            return TaskMessages.parsePoll(text)
        } finally {
            connection.disconnect()
        }
    }

    fun publish(topic: String, body: String, title: String): Publish =
        send(topic, body.toByteArray(StandardCharsets.UTF_8), "text/plain; charset=utf-8", title, null)

    fun publishJpeg(topic: String, jpeg: ByteArray, title: String, filename: String): Publish =
        send(topic, jpeg, "image/jpeg", title, filename)

    private fun send(topic: String, bytes: ByteArray, contentType: String, title: String, filename: String?): Publish {
        val connection = open(endpoint(topic), "POST")
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", contentType)
        connection.setRequestProperty("Title", title)
        if (filename != null) connection.setRequestProperty("Filename", filename)
        return try {
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            Publish(code, read(connection, code), null)
        } catch (e: Exception) {
            Publish(-1, "", e.message ?: e.javaClass.simpleName)
        } finally {
            connection.disconnect()
        }
    }

    fun resultJson(id: String, status: String, message: String, screen: String?, screenshot: String): String {
        val obj = JSONObject()
        obj.put("id", id)
        obj.put("status", status)
        obj.put("message", message)
        if (screen != null) obj.put("screen", cap(screen))
        obj.put("screenshot", screenshot)
        return obj.toString()
    }

    private fun cap(text: String): String =
        if (text.length <= 3500) text else text.take(3400) + "\n... (truncated)"

    private fun open(url: String, method: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", "Tailspin/1.5.1")
        val token = settings.token
        if (token.isNotBlank()) connection.setRequestProperty("Authorization", "Bearer $token")
        return connection
    }

    private fun endpoint(topic: String): String = settings.baseUrl.trimEnd('/') + "/" + encode(topic)

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun read(connection: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
    }
}

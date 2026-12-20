package site.shoyabsiddique.wristplanner.rules

import java.net.HttpURLConnection
import java.net.URL

private const val MOST_BYTES = 64 * 1024

/** One request made by a rule. Redirects are not followed, so headers with keys go only where written. */
object Http {
    data class Reply(val code: Int, val body: String)

    /** Throws an IOException when the address cannot be reached. */
    fun send(method: String, url: String, headers: List<Pair<String, String>>, body: String): Reply {
        val connection = URL(url.trim()).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", "DhakDhak")
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (method != "GET" && body.isNotEmpty()) {
                if (headers.none { it.first.equals("Content-Type", ignoreCase = true) }) {
                    val type = if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) "application/json" else "text/plain"
                    connection.setRequestProperty("Content-Type", "$type; charset=utf-8")
                }
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val text = stream?.use { input ->
                val buffer = ByteArray(MOST_BYTES)
                var size = 0
                while (size < buffer.size) {
                    val read = input.read(buffer, size, buffer.size - size)
                    if (read < 0) break
                    size += read
                }
                String(buffer, 0, size)
            }.orEmpty()
            return Reply(code, text)
        } finally {
            connection.disconnect()
        }
    }
}

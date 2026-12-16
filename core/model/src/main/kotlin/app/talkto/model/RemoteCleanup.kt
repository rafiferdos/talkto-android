package app.talkto.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** How a cleanup is asked for: where, with what model, the instruction, and how long to wait. */
data class CleanupOptions(val baseUrl: String, val model: String, val apiKey: String, val prompt: String, val timeoutMs: Int)

/** The text is always usable: on any failure it is the original, and [error] says why. */
data class CleanupResult(val text: String, val error: String?)

fun interface HttpTransport {
    /** POSTs [body] as JSON and returns the status and the reply text. Throws on connection trouble and timeouts. */
    fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): Pair<Int, String>
}

/** The real thing: HttpURLConnection, https only except for the phone itself and the local network (a PC running Ollama). */
object UrlTransport : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Int): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally { c.disconnect() }
    }
}

/**
 * Optional cleanup through an OpenAI-compatible /chat/completions endpoint (off by default; the phone's own models need no server).
 * A server on port 11434 at the phone itself is spoken to through Ollama's own /api/chat, which lets "thinking" be switched off.
 */
object RemoteCleanup {
    fun isLocalOllama(baseUrl: String): Boolean = runCatching { URI(baseUrl) }.getOrNull()?.let { it.port == 11434 && (it.host == "localhost" || it.host == "127.0.0.1") } == true

    /** Plain http is allowed only for loopback and private-network addresses; everything else must be https. */
    fun urlAllowed(baseUrl: String): Boolean {
        val u = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return false
        val host = u.host ?: return false
        if (u.scheme == "https") return true
        if (u.scheme != "http") return false
        // the numeric ranges count only for a literal address: a public name such as 10.example.com is not "your own network"
        val literal = Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(host)
        return host == "localhost" || host.endsWith(".local") || (literal && (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.") || Regex("""172\.(1[6-9]|2\d|3[01])\..*""").matches(host)))
    }

    /** The request body, public so a test can check exactly what an endpoint is sent. */
    fun body(o: CleanupOptions, text: String, native: Boolean, think: Boolean?): String = buildJsonObject {
        put("model", o.model)
        if (native) {
            put("stream", false)
            if (think != null) put("think", think)
            put("keep_alive", "5m")
            put("options", buildJsonObject { put("temperature", 0) })
        } else put("temperature", 0)
        put("messages", buildJsonArray {
            add(buildJsonObject { put("role", "system"); put("content", o.prompt) })
            add(buildJsonObject { put("role", "user"); put("content", CleanupStyles.userMessage(o.prompt, text)) })
        })
    }.toString()

    private fun content(json: String, native: Boolean): String? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        if (native) root["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        else (root["choices"] as? JsonArray)?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    /** [raw] returns the model's reply untouched (no tidy-up, no guard): for answers that are data, like JSON. */
    fun clean(o: CleanupOptions, text: String, transport: HttpTransport = UrlTransport, raw: Boolean = false): CleanupResult {
        if (text.isBlank()) return CleanupResult(text, null)
        if (o.baseUrl.isBlank() || o.model.isBlank()) return CleanupResult(text, "AI cleanup is on but the server address or model is not set.")
        if (!urlAllowed(o.baseUrl)) return CleanupResult(text, "AI cleanup needs an https address (plain http only works inside your own network).")
        return try {
            val native = isLocalOllama(o.baseUrl)
            val origin = if (native) URI(o.baseUrl).let { "${it.scheme}://${it.host}:${it.port}" } else null
            val headers = if (o.apiKey.isNotBlank()) mapOf("Authorization" to "Bearer ${o.apiKey}") else emptyMap()
            fun send(think: Boolean?) = transport.post(if (native) "$origin/api/chat" else o.baseUrl.trimEnd('/') + "/chat/completions", headers, body(o, text, native, think), o.timeoutMs)
            var resp = send(false)
            if (native && resp.first == 400) resp = send(null)   // an older Ollama can refuse "think": ask once more without it
            if (resp.first !in 200..299) return CleanupResult(text, "AI cleanup failed (HTTP ${resp.first}).")
            if (raw) content(resp.second, native)?.takeIf { it.isNotBlank() }?.let { CleanupResult(it, null) } ?: CleanupResult(text, "AI cleanup returned an empty reply.")
            else Cleanup.finish(content(resp.second, native), text, o.prompt)
        } catch (e: java.net.SocketTimeoutException) { CleanupResult(text, "AI cleanup timed out.") }
        catch (e: Exception) { CleanupResult(text, "AI cleanup failed: ${e.message}") }
    }
}

/** What both kinds of cleanup (on the phone, on a server) do with a model's reply. */
object Cleanup {
    /** Tidies the reply, then applies the guard: a built-in style may not turn the dictation into an answer; a custom instruction (no tag) may rewrite freely. */
    fun finish(reply: String?, original: String, prompt: String): CleanupResult {
        val clean = reply?.let(CleanupGuard::tidy)
        if (clean.isNullOrEmpty()) return CleanupResult(original, "AI cleanup returned an empty reply.")
        if (prompt.contains(CleanupStyles.TAG) && !CleanupGuard.accept(original, clean)) return CleanupResult(original, "AI cleanup changed the text too much, so the original was kept.")
        return CleanupResult(clean, null)
    }
}

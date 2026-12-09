package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Error returned by the Gemini API (or a blocked prompt). [httpCode] is 0 for non-HTTP errors. */
class GeminiApiException(val httpCode: Int, message: String) : Exception(message)

/** One conversation turn. [role] is "user" or "model". */
data class GeminiTurn(
    val role: String,
    val text: String,
    val image: Bitmap? = null
)

/**
 * Minimal Gemini Developer API client (REST). It needs only the user's own API key,
 * so no Firebase project or google-services.json is required.
 */
object GeminiClient {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000

    /** Streams a text reply, calling [onDelta] with every new piece of text. */
    suspend fun streamChat(
        apiKey: String,
        modelId: String,
        turns: List<GeminiTurn>,
        maxTokens: Int,
        thinkingLevel: String?,
        onDelta: (String) -> Unit
    ) {
        val body = withContext(Dispatchers.IO) {
            JSONObject()
                .put("contents", buildContents(turns))
                .put("generationConfig", JSONObject().apply {
                    put("maxOutputTokens", maxTokens)
                    if (thinkingLevel != null) {
                        put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel.lowercase()))
                    }
                })
                .toString()
        }
        val url = "$BASE_URL/$modelId:streamGenerateContent?alt=sse"

        coroutineScope {
            val conn = createConnection(url, apiKey)
            // Closes the socket as soon as this scope is cancelled (timeout / user action),
            // which unblocks the read below.
            val watcher = launch(Dispatchers.IO) {
                try {
                    awaitCancellation()
                } finally {
                    conn.disconnect()
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    sendBody(conn, body)
                    if (conn.responseCode !in 200..299) throw errorFrom(conn)
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val payload = line.removePrefix("data:").trim()
                            if (payload.isEmpty() || payload == "[DONE]") continue
                            val json = JSONObject(payload)
                            json.optJSONObject("error")?.let { err ->
                                throw GeminiApiException(
                                    err.optInt("code", 0),
                                    err.optString("message", "Unknown error")
                                )
                            }
                            blockReason(json)?.let { throw GeminiApiException(0, it) }
                            val delta = extractText(json)
                            if (delta.isNotEmpty()) onDelta(delta)
                        }
                    }
                }
            } finally {
                watcher.cancel()
                conn.disconnect()
            }
        }
    }

    /** Generates an image (optionally editing [inputImage]). Returns null if no image came back. */
    suspend fun generateImage(
        apiKey: String,
        modelId: String,
        prompt: String,
        inputImage: Bitmap?
    ): Bitmap? {
        val turn = GeminiTurn(role = "user", text = prompt, image = inputImage)
        val body = withContext(Dispatchers.IO) {
            JSONObject()
                .put("contents", buildContents(listOf(turn)))
                .put(
                    "generationConfig",
                    JSONObject().put("responseModalities", JSONArray().put("IMAGE"))
                )
                .toString()
        }
        val url = "$BASE_URL/$modelId:generateContent"

        return coroutineScope {
            val conn = createConnection(url, apiKey)
            val watcher = launch(Dispatchers.IO) {
                try {
                    awaitCancellation()
                } finally {
                    conn.disconnect()
                }
            }
            try {
                withContext(Dispatchers.IO) {
                    sendBody(conn, body)
                    if (conn.responseCode !in 200..299) throw errorFrom(conn)
                    val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(raw)
                    blockReason(json)?.let { throw GeminiApiException(0, it) }
                    extractImage(json)
                }
            } finally {
                watcher.cancel()
                conn.disconnect()
            }
        }
    }

    /** Creates the connection object. No network traffic happens until [sendBody]. */
    private fun createConnection(url: String, apiKey: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        return conn
    }

    /** Must be called from an IO thread: this connects and writes the request body. */
    private fun sendBody(conn: HttpURLConnection, body: String) {
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
    }

    private fun errorFrom(conn: HttpURLConnection): GeminiApiException {
        val code = conn.responseCode
        val raw: String = try {
            (conn.errorStream ?: conn.inputStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
        } catch (_: Exception) {
            ""
        }
        val message: String? = try {
            JSONObject(raw).optJSONObject("error")?.optString("message")
        } catch (_: Exception) {
            null
        }
        return GeminiApiException(code, message?.takeIf { it.isNotBlank() } ?: raw.take(300).ifBlank { "HTTP $code" })
    }

    /** Builds the "contents" array. Neighbouring turns with the same role are merged. */
    private fun buildContents(turns: List<GeminiTurn>): JSONArray {
        val contents = JSONArray()
        var lastRole: String? = null
        var lastParts: JSONArray? = null
        for (turn in turns) {
            val parts = JSONArray()
            turn.image?.let { parts.put(imagePart(it)) }
            if (turn.text.isNotBlank()) parts.put(JSONObject().put("text", turn.text))
            if (parts.length() == 0) continue
            if (turn.role == lastRole && lastParts != null) {
                for (i in 0 until parts.length()) lastParts.put(parts.get(i))
            } else {
                contents.put(JSONObject().put("role", turn.role).put("parts", parts))
                lastRole = turn.role
                lastParts = parts
            }
        }
        return contents
    }

    private fun imagePart(bitmap: Bitmap): JSONObject {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        val data = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return JSONObject().put(
            "inlineData",
            JSONObject().put("mimeType", "image/jpeg").put("data", data)
        )
    }

    private fun blockReason(json: JSONObject): String? {
        val reason = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        return if (reason.isNotBlank()) "অনুরোধ ব্লক হয়েছে (Safety): $reason" else null
    }

    private fun candidateParts(json: JSONObject): JSONArray? =
        json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")

    private fun extractText(json: JSONObject): String {
        val parts = candidateParts(json) ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    private fun extractImage(json: JSONObject): Bitmap? {
        val parts = candidateParts(json) ?: return null
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data") ?: continue
            val data = inline.optString("data", "")
            if (data.isEmpty()) continue
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { return it }
        }
        return null
    }
}

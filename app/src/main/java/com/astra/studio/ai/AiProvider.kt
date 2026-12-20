package com.astra.studio.ai
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

interface AiProvider { suspend fun complete(prompt: String): String }

/** Optional OpenAI-compatible adapter. No API key is embedded or stored by the app. */
class OpenAICompatibleAdapter(
    private val apiKey: String,
    private val model: String = "gpt-4o-mini",
    private val endpoint: String = "https://api.openai.com/v1/chat/completions"
) : AiProvider {
    override suspend fun complete(prompt: String): String = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "API key belum diisi." }
        require(prompt.isNotBlank()) { "Prompt tidak boleh kosong." }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Authorization", "Bearer " + apiKey)
        connection.setRequestProperty("Content-Type", "application/json")
        try {
            val payload = JSONObject().put("model", model).put("messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream.bufferedReader().use { it.readText() }
            check(code in 200..299) { "AI provider HTTP " + code + ": " + body }
            JSONObject(body).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
        } finally { connection.disconnect() }
    }
}

package com.quickkahoot.app.ai

import com.quickkahoot.app.data.AiProvider
import com.quickkahoot.app.data.ApiConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AiAnswerClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /**
     * Pre-warms DNS, TCP, and TLS connection to the configured AI provider.
     */
    fun warmUpConnection(config: ApiConfig) {
        val url = config.baseUrl.trimEnd('/')
        if (!url.startsWith("http")) return

        val request = Request.Builder()
            .url(url)
            .head()
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) {
                response.close()
            }
        })
    }

    suspend fun resolveAnswer(ocrText: String, config: ApiConfig): Result<String> =
        withContext(Dispatchers.IO) {
            if (config.apiKey.isBlank()) {
                return@withContext Result.failure(IllegalStateException("API key not configured"))
            }
            if (ocrText.isBlank()) {
                return@withContext Result.failure(IllegalStateException("No text detected on screen"))
            }

            runCatching {
                val request = when (config.provider) {
                    AiProvider.GEMINI -> buildGeminiRequest(ocrText, config)
                    AiProvider.OPENAI_COMPATIBLE -> buildOpenAiRequest(ocrText, config)
                }

                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errorMsg = extractApiError(bodyString, response.code)
                        throw IOException(errorMsg)
                    }

                    val rawAnswer = when (config.provider) {
                        AiProvider.GEMINI -> parseGeminiResponse(bodyString)
                        AiProvider.OPENAI_COMPATIBLE -> parseOpenAiResponse(bodyString)
                    }

                    cleanAnswer(rawAnswer)
                        .takeIf { it.isNotEmpty() }
                        ?: throw IllegalStateException("Empty answer returned by AI")
                }
            }
        }

    private fun buildGeminiRequest(ocrText: String, config: ApiConfig): Request {
        val generationConfig = JSONObject().apply {
            put("temperature", 0.0)
            put("maxOutputTokens", 64)
            if (config.model.contains("2.5") || config.model.contains("3")) {
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", ocrText)))
                    }
                )
            )
            put("generationConfig", generationConfig)
        }

        val url = "${config.baseUrl.trimEnd('/')}/v1beta/models/${config.model}:generateContent"
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun buildOpenAiRequest(ocrText: String, config: ApiConfig): Request {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            put(JSONObject().put("role", "user").put("content", ocrText))
        }

        val payload = JSONObject().apply {
            put("model", config.model)
            put("temperature", 0.0)
            put("max_tokens", 64)
            put("messages", messages)
        }

        val url = "${config.baseUrl.trimEnd('/')}/chat/completions"
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${config.apiKey}")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private const val SYSTEM_PROMPT =
            "You are a fast, accurate quiz solver. Given OCR text from a Kahoot screen with a question and answer options, respond with ONLY the exact text of the single correct answer option. Output nothing else: no explanation, no prefix, no markdown, no extra quotes."

        internal fun parseGeminiResponse(json: String): String {
            val root = JSONObject(json)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            if (parts.length() == 0) return ""
            return parts.getJSONObject(0).optString("text", "")
        }

        internal fun parseOpenAiResponse(json: String): String {
            val root = JSONObject(json)
            val choices = root.optJSONArray("choices") ?: return ""
            if (choices.length() == 0) return ""
            val message = choices.getJSONObject(0).optJSONObject("message") ?: return ""
            return message.optString("content", "")
        }

        internal fun cleanAnswer(raw: String): String {
            return raw.trim()
                .removePrefix("CORRECT ANSWER")
                .removePrefix("Correct Answer:")
                .removePrefix("Answer:")
                .trim()
                .trim('"', '\'')
                .trim()
        }

        private fun extractApiError(body: String, code: Int): String {
            return runCatching {
                val obj = JSONObject(body)
                val msg = obj.optJSONObject("error")?.optString("message")
                    ?: obj.optString("message")
                if (!msg.isNullOrBlank()) "API $code: $msg" else "API error $code"
            }.getOrDefault("API error $code")
        }
    }
}

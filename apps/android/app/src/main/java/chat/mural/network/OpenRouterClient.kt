package chat.mural.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Text-only helper calls through OpenRouter's chat completions API, used for personal analysis and lessons.
 * Voice stays on OpenAI: OpenRouter has no realtime WebRTC sessions.
 */
class OpenRouterClient internal constructor(
    private val readKey: () -> String?,
    private val model: () -> String,
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: HttpUrl = BASE_URL,
) : TeachingClient {
    constructor(credentials: CredentialStore, model: () -> String) : this(credentials::read, model)

    override suspend fun respond(instructions: String, input: String, schema: JsonObject?, search: Boolean, purpose: HelperPurpose?): APIResult {
        val key = readKey() ?: throw OpenRouterException.MissingKey
        val body = buildJsonObject {
            put("model", model())
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", instructions) }
                addJsonObject { put("role", "user"); put("content", input) }
            }
            put("max_tokens", if (schema == null) 1_400 else 3_000)
            if (schema != null) {
                putJsonObject("response_format") {
                    put("type", "json_schema")
                    putJsonObject("json_schema") { put("name", "mural_result"); put("strict", true); put("schema", schema) }
                }
                // Only route to providers that honour the schema.
                putJsonObject("provider") { put("require_parameters", true) }
            }
        }
        val request = Request.Builder().url(baseUrl.newBuilder().addPathSegments("chat/completions").build())
            .header("Authorization", "Bearer $key").header("X-Title", "Mural")
            .post(body.toString().toRequestBody(JSON_TYPE)).build()
        return decode(execute(request), schema != null)
    }

    private suspend fun execute(request: Request): JsonObject = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                try {
                    val value = response.use {
                        val text = it.body?.let { b -> if (b.contentLength() > MAX_BYTES) null else b.string() }
                            ?: throw OpenRouterException.InvalidResponse
                        if (text.length > MAX_BYTES) throw OpenRouterException.InvalidResponse
                        if (it.code !in 200..299) throw OpenRouterException.Http(it.code)
                        try { JSON.parseToJsonElement(text).jsonObject } catch (_: Exception) { throw OpenRouterException.InvalidResponse }
                    }
                    if (continuation.isActive) continuation.resume(value)
                } catch (e: Exception) { if (continuation.isActive) continuation.resumeWithException(e) }
            }
        })
    }

    sealed class OpenRouterException(message: String) : IOException(message) {
        data object MissingKey : OpenRouterException("Add your OpenRouter key in Settings, or switch it off.")
        data object InvalidResponse : OpenRouterException("OpenRouter returned an incomplete response. Please try again.")
        class Http(val status: Int) : OpenRouterException(when (status) {
            401 -> "Your OpenRouter key wasn't accepted. Check it in Settings."
            402 -> "Your OpenRouter account is out of credit."
            404 -> "That OpenRouter model isn't available. Pick another in Settings."
            429 -> "OpenRouter's rate limit was reached. Please try again shortly."
            else -> "OpenRouter couldn't complete the request (HTTP $status)."
        })
    }

    companion object {
        val MODELS = listOf(
            "deepseek/deepseek-v4-pro-0813" to "DeepSeek V4 Pro",
            "deepseek/deepseek-v4.1-flash" to "DeepSeek V4.1 Flash",
            "anthropic/claude-sonnet-5" to "Claude Sonnet 5",
            "google/gemini-3.8-flash" to "Gemini 3.8 Flash",
            "openai/gpt-6-luna" to "GPT-6 Luna",
        )
        const val DEFAULT_MODEL = "deepseek/deepseek-v4-pro-0813"
        private val MODEL_ID = Regex("~?[a-z0-9][a-z0-9._-]*/[a-z0-9][a-z0-9._:-]*")
        fun validModel(id: String) = id.length <= 100 && MODEL_ID.matches(id)

        private val BASE_URL = "https://openrouter.ai/api/v1/".toHttpUrl()
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private val JSON = Json { ignoreUnknownKeys = true }
        private const val MAX_BYTES = 1_048_576L

        /** Plain text, or the JSON object inside it (some models wrap JSON in a code fence). */
        internal fun decode(response: JsonObject, json: Boolean): APIResult {
            val choice = (response["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: throw OpenRouterException.InvalidResponse
            if ((choice["finish_reason"] as? JsonPrimitive)?.contentOrNull == "length") throw OpenRouterException.InvalidResponse
            val message = choice["message"] as? JsonObject ?: throw OpenRouterException.InvalidResponse
            var text = (message["content"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (json) {
                val start = text.indexOf('{'); val end = text.lastIndexOf('}')
                if (start < 0 || end <= start) throw OpenRouterException.InvalidResponse
                text = text.substring(start, end + 1)
            }
            if (text.isEmpty()) throw OpenRouterException.InvalidResponse
            val usage = response["usage"] as? JsonObject
            fun count(name: String) = ((usage?.get(name) as? JsonPrimitive)?.intOrNull ?: 0).coerceIn(0, 1_000_000_000)
            return APIResult(text, emptyList(), APIUsage(count("prompt_tokens"), count("completion_tokens")))
        }

        private fun defaultClient() = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).callTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES).cache(null).build()
    }
}

package chat.mural.network

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class OpenRouterClientTest {
    private lateinit var server: MockWebServer
    private var key: String? = "sk-or-v1-fake-test-only"
    private lateinit var client: OpenRouterClient
    @Before fun setup() {
        server = MockWebServer(); server.start()
        client = OpenRouterClient({ key }, { "deepseek/deepseek-v4-pro-0813" }, OkHttpClient(), server.url("/api/v1/"))
    }
    @After fun teardown() { server.shutdown() }
    private fun completion(content: String, finish: String = "stop") = buildJsonObject {
        putJsonArray("choices") { addJsonObject { put("finish_reason", finish); putJsonObject("message") { put("role", "assistant"); put("content", content) } } }
        putJsonObject("usage") { put("prompt_tokens", 40); put("completion_tokens", 9) }
    }.toString()

    @Test fun sendsSchemaRequestAndDecodesFencedJson() = runBlocking {
        server.enqueue(MockResponse().setBody(completion("```json\n{\"mistakes\":[]}\n```")))
        val schema = buildJsonObject { put("type", "object") }
        val result = client.respond("instructions", "input", schema)
        assertEquals("{\"mistakes\":[]}", result.text)
        assertEquals(40, result.usage.input); assertEquals(9, result.usage.output)
        val request = server.takeRequest()
        assertEquals("/api/v1/chat/completions", request.path)
        assertEquals("Bearer sk-or-v1-fake-test-only", request.getHeader("Authorization"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("deepseek/deepseek-v4-pro-0813", body["model"]!!.jsonPrimitive.content)
        assertEquals("json_schema", body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(true, body["provider"]!!.jsonObject["require_parameters"]!!.jsonPrimitive.boolean)
        assertEquals("system", body["messages"]!!.jsonArray[0].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test fun plainTextAndFailures() = runBlocking {
        server.enqueue(MockResponse().setBody(completion("Hola")))
        assertEquals("Hola", client.respond("i", "x").text)
        server.enqueue(MockResponse().setBody(completion("{\"a\":", finish = "length")))
        assertThrows(OpenRouterClient.OpenRouterException.InvalidResponse::class.java) { runBlocking { client.respond("i", "x", buildJsonObject {}) } }
        server.enqueue(MockResponse().setResponseCode(402).setBody("{\"error\":{\"message\":\"private\"}}"))
        val error = assertThrows(OpenRouterClient.OpenRouterException.Http::class.java) { runBlocking { client.respond("i", "x") } }
        assertEquals(402, error.status); assertFalse(error.message!!.contains("private"))
        server.enqueue(MockResponse().setBody(completion("no json here")))
        assertThrows(OpenRouterClient.OpenRouterException.InvalidResponse::class.java) { runBlocking { client.respond("i", "x", buildJsonObject {}) } }
        key = null
        assertThrows(OpenRouterClient.OpenRouterException.MissingKey::class.java) { runBlocking { client.respond("i", "x") } }
        assertEquals(4, server.requestCount)
    }

    @Test fun modelIDsAreValidated() {
        assertTrue(OpenRouterClient.MODELS.all { OpenRouterClient.validModel(it.first) })
        assertTrue(OpenRouterClient.validModel("~deepseek/deepseek-pro-latest"))
        assertTrue(OpenRouterClient.validModel("qwen/qwen3.8-27b:free"))
        assertFalse(OpenRouterClient.validModel("no-slash"))
        assertFalse(OpenRouterClient.validModel("a/b c"))
        assertFalse(OpenRouterClient.validModel("../etc/passwd"))
    }
}

package com.nestfinder.voice

import com.nestfinder.voice.ai.GeminiClient
import com.nestfinder.voice.ai.GeminiConfig
import com.nestfinder.voice.ai.GeminiError
import com.nestfinder.voice.ai.GeminiOutcome
import com.nestfinder.voice.ai.GeminiProtocol
import com.nestfinder.voice.ai.HttpResult
import com.nestfinder.voice.ai.HttpTransport
import com.nestfinder.voice.ai.Turn
import com.nestfinder.voice.util.AssistantLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.ZoneId
import java.time.ZonedDateTime

class GeminiProtocolTest {
    private val now = ZonedDateTime.of(2026, 12, 20, 9, 30, 0, 0, ZoneId.of("Asia/Kolkata"))

    @Test fun request_declares_only_the_catalog_functions_and_current_time() {
        val req = GeminiProtocol.buildRequest("turn on the torch", AssistantLanguage.TAMIL, now)
        val decl = req.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")
        assertEquals(14, decl.length())
        val system = req.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(system.contains("2026-12-20")); assertTrue(system.contains("Asia/Kolkata")); assertTrue(system.contains("Tamil"))
        assertEquals("turn on the torch", req.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))
    }

    @Test fun follow_up_sends_the_earlier_exchange_in_order() {
        val contents = GeminiProtocol.buildRequest("I'm late", AssistantLanguage.ENGLISH_INDIA, now,
            listOf(Turn("send a message to Priya", "What should it say?"))).getJSONArray("contents")
        val got = (0 until contents.length()).map { contents.getJSONObject(it).let { c -> c.getString("role") to c.getJSONArray("parts").getJSONObject(0).getString("text") } }
        assertEquals(listOf("user" to "send a message to Priya", "model" to "What should it say?", "user" to "I'm late"), got)
    }

    @Test fun request_never_contains_an_api_key() {
        assertFalse(GeminiProtocol.buildRequest("hi", AssistantLanguage.ENGLISH_INDIA, now).toString().contains("AIza"))
    }

    @Test fun parses_function_call() {
        val body = """{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"name":"set_alarm","args":{"hour":6,"minute":30,"label":"gym"}}}]}}]}"""
        val out = GeminiProtocol.parseResponse(body) as GeminiOutcome.Calls
        assertEquals("set_alarm", out.calls.single().name)
        assertEquals(6, out.calls.single().args["hour"])
        assertEquals("gym", out.calls.single().args["label"])
    }

    @Test fun parses_plain_text_clarification_and_ignores_thought_parts() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"internal","thought":true},{"text":"What time should I set the alarm for?"}]}}]}"""
        assertEquals("What time should I set the alarm for?", (GeminiProtocol.parseResponse(body) as GeminiOutcome.Text).text)
    }

    @Test fun reports_blocked_and_malformed_responses() {
        assertEquals(GeminiError.BLOCKED, (GeminiProtocol.parseResponse("""{"promptFeedback":{"blockReason":"SAFETY"}}""") as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.BAD_RESPONSE, (GeminiProtocol.parseResponse("not json") as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.BAD_RESPONSE, (GeminiProtocol.parseResponse("""{"candidates":[]}""") as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.BAD_RESPONSE, (GeminiProtocol.parseResponse("""{"candidates":[{"content":{"parts":[{"text":"  "}]}}]}""") as GeminiOutcome.Failure).error)
    }

    @Test fun http_errors_map_to_friendly_categories() {
        assertEquals(GeminiError.RATE_LIMITED, GeminiProtocol.errorForStatus(429, "{}").error)
        assertEquals(GeminiError.AUTH, GeminiProtocol.errorForStatus(403, "{}").error)
        assertEquals(GeminiError.AUTH, GeminiProtocol.errorForStatus(400, """{"error":{"message":"API key not valid. Please pass a valid API key."}}""").error)
        assertEquals(GeminiError.SERVER, GeminiProtocol.errorForStatus(503, "").error)
        assertEquals(GeminiError.BAD_RESPONSE, GeminiProtocol.errorForStatus(404, "").error)
    }
}

class GeminiClientTest {
    private val ok = """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"set_flashlight","args":{"state":"on"}}}]}}]}"""
    private fun client(key: String = "test-key", proxy: String = "", t: HttpTransport) = GeminiClient(GeminiConfig(key, "gemini-test", proxy), t)
    private fun run(c: GeminiClient) = runBlocking { c.interpret("torch on", AssistantLanguage.ENGLISH_INDIA) }

    @Test fun missing_key_fails_before_any_network_call() {
        var called = false
        val out = run(client(key = "  ") { _, _, _ -> called = true; HttpResult(200, ok) })
        assertEquals(GeminiError.MISSING_KEY, (out as GeminiOutcome.Failure).error)
        assertFalse(called)
    }

    @Test fun key_is_sent_in_header_not_url() {
        var url = ""; var headers = emptyMap<String, String>()
        val out = run(client { u, h, _ -> url = u; headers = h; HttpResult(200, ok) })
        assertTrue(out is GeminiOutcome.Calls)
        assertEquals("test-key", headers["x-goog-api-key"])
        assertFalse(url.contains("test-key"))
        assertTrue(url.endsWith("/models/gemini-test:generateContent"))
    }

    @Test fun proxy_mode_sends_no_key_and_uses_proxy_url() {
        var url = ""; var headers = emptyMap<String, String>()
        run(client(key = "", proxy = "https://proxy.example.com/assist") { u, h, _ -> url = u; headers = h; HttpResult(200, ok) })
        assertEquals("https://proxy.example.com/assist", url)
        assertFalse(headers.containsKey("x-goog-api-key"))
    }

    @Test fun network_timeout_and_http_failures_become_typed_errors() {
        assertEquals(GeminiError.NETWORK, ((run(client { _, _, _ -> throw IOException("offline") })) as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.TIMEOUT, ((run(client { _, _, _ -> throw SocketTimeoutException() })) as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.AUTH, ((run(client { _, _, _ -> HttpResult(403, "{}") })) as GeminiOutcome.Failure).error)
        assertEquals(GeminiError.RATE_LIMITED, ((run(client { _, _, _ -> HttpResult(429, "{}") })) as GeminiOutcome.Failure).error)
    }
}

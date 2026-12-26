package com.nestfinder.voice.ai

import com.nestfinder.voice.util.AssistantLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.time.ZonedDateTime

/** Where requests go. Direct = Gemini REST with an API key; proxy = your own backend that holds the key. */
data class GeminiConfig(val apiKey: String, val model: String, val proxyUrl: String) {
    val usesProxy get() = proxyUrl.isNotBlank()
    val isConfigured get() = usesProxy || apiKey.isNotBlank()
}

data class HttpResult(val code: Int, val body: String)

fun interface HttpTransport {
    @Throws(IOException::class)
    fun post(url: String, headers: Map<String, String>, body: String): HttpResult
}

class UrlConnectionTransport(private val connectTimeoutMs: Int = 10_000, private val readTimeoutMs: Int = 30_000) : HttpTransport {
    override fun post(url: String, headers: Map<String, String>, body: String): HttpResult {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpResult(code, text)
        } finally {
            conn.disconnect()
        }
    }
}

/** Sends the user's utterance to Gemini with the declared functions and returns a typed outcome. */
class GeminiClient(
    private val config: GeminiConfig,
    private val transport: HttpTransport = UrlConnectionTransport(),
) {
    suspend fun interpret(
        utterance: String, language: AssistantLanguage, earlier: List<Turn> = emptyList(), now: ZonedDateTime = ZonedDateTime.now(),
    ): GeminiOutcome {
        if (!config.isConfigured) return GeminiOutcome.Failure(GeminiError.MISSING_KEY)
        val body = GeminiProtocol.buildRequest(utterance, language, now, earlier).toString()
        val url: String
        val headers = mutableMapOf("Content-Type" to "application/json")
        if (config.usesProxy) {
            url = config.proxyUrl
        } else {
            url = "https://generativelanguage.googleapis.com/v1beta/models/${config.model}:generateContent"
            headers["x-goog-api-key"] = config.apiKey // header, not query string, so it is not logged in URLs
        }
        return withContext(Dispatchers.IO) {
            try {
                val res = transport.post(url, headers, body)
                if (res.code in 200..299) GeminiProtocol.parseResponse(res.body)
                else GeminiProtocol.errorForStatus(res.code, res.body)
            } catch (e: SocketTimeoutException) {
                GeminiOutcome.Failure(GeminiError.TIMEOUT)
            } catch (e: IOException) {
                GeminiOutcome.Failure(GeminiError.NETWORK, e.javaClass.simpleName)
            }
        }
    }
}

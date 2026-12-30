package com.lyrq.player.data.sources

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class HttpResponse(
    val code: Int,
    val body: String,
    val contentType: String = "",
) {
    val isOk: Boolean get() = code in 200..299
}

/**
 * Minimal HttpURLConnection wrapper (ponytail: zero Retrofit/OkHttp boilerplate for Phase 1 JSON calls).
 */
object HttpUtil {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): HttpResponse = execute("GET", url, null, headers, connectTimeoutMs, readTimeoutMs)

    fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
    ): HttpResponse {
        val merged = LinkedHashMap<String, String>(headers.size + 1)
        merged["Content-Type"] = "application/json; charset=UTF-8"
        merged.putAll(headers)
        return execute("POST", url, jsonBody, merged, connectTimeoutMs, readTimeoutMs)
    }

    private fun execute(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(
                code = code,
                body = text,
                contentType = conn.contentType.orEmpty(),
            )
        } catch (e: IOException) {
            throw e
        } finally {
            conn.disconnect()
        }
    }
}

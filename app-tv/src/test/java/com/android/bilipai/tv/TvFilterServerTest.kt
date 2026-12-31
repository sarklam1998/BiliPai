package com.android.bilipai.tv

import java.util.concurrent.atomic.AtomicReference
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvFilterServerTest {
    @Test fun `local management requires a per-session secret and accepts only filter rules`() {
        val saved = AtomicReference(TvContentFilters(titles = "news"))
        val server = TvFilterServer("127.0.0.1", "page", saved::get) { saved.set(it); true }
        val client = OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build()
        server.start(2000, true)
        try {
            val url = server.qrUrl.substringBefore('#')
            val secret = server.qrUrl.substringAfter('#')
            fun send(body: String? = null, auth: String = secret, origin: String? = null): Pair<Int, String> {
                val req = Request.Builder().url(url + "rules")
                    .header("Authorization", "Bearer $auth")
                origin?.let { req.header("Origin", it) }
                body?.let { req.post(it.toRequestBody("application/json".toMediaType())) }
                return client.newCall(req.build()).execute().use { it.code to it.body.string() }
            }
            assertEquals(403, send(auth = "wrong").first)
            assertEquals(403, send(origin = "https://example.com").first)
            assertEquals(400, send("""{"mids":"not-a-uid"}""").first)
            assertEquals(400, send("""{"cookies":"x"}""").first)
            assertEquals(400, send(Json.encodeToString(TvContentFilters(titles = "a".repeat(501)))).first)
            assertEquals("news", saved.get().titles)
            val update = TvContentFilters("标题","UP","=打卡,剧透","123,456")
            assertEquals(200, send(Json.encodeToString(update), origin = url.trimEnd('/')).first)
            assertEquals(update, saved.get())
            assertEquals(update, Json.decodeFromString<TvContentFilters>(send().second))
        } finally {
            server.stop()
            client.connectionPool.evictAll()
        }
        assertFalse(server.isAlive)
    }
}

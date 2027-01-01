package com.android.bilipai.tv

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TvMediaTransportTest {
    @Test fun `partial responses must cover the requested range at the exact offset`() {
        assertTrue(validTvRange("bytes=20-29", 206, "bytes 20-29/100", 10))
        assertTrue(validTvRange("bytes=20-", 206, "bytes 20-99/100", -1))
        assertTrue(validTvRange("bytes=0-19", 200, null, 100))
        assertFalse(validTvRange("bytes=20-29", 200, null, 100))
        assertFalse(validTvRange("bytes=20-29", 206, "bytes 0-9/100", 10))
        assertFalse(validTvRange("bytes=20-29", 206, "bytes 20-29/100", 9))
        assertFalse(validTvRange("bytes=20-29", 206, "bytes 20-25/100", 6))
        assertFalse(validTvRange("bytes=20-29", 206, "bytes 20-29/29", 10))
        assertFalse(validTvRange("bytes=20-29", 206, null, 10))
        assertFalse(validTvRange(null, 403, null, 0))
    }

    @Test fun `a broken second segment moves video to its own signed backup with no offset loss`() {
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            val start = range.substringAfter('=').substringBefore('-').toInt()
            val path = exchange.requestURI.toString()
            requests += "$path $range"
            val ignored = path == "/video" && start > 0
            if (!ignored) exchange.responseHeaders.add("Content-Range", "bytes $start-${start+3}/12")
            exchange.sendResponseHeaders(if (ignored) 200 else 206, 4)
            exchange.responseBody.use { it.write(ByteArray(4) { i -> (i + start).toByte() }) }
        }
        server.start()
        val root = "http://127.0.0.1:${server.address.port}"
        val alternate = "/backup?signature=two"
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .addInterceptor(TvCdnInterceptor(listOf(listOf("$root/video", root + alternate),
                listOf("$root/audio", "$root/other-audio")))).build()
        fun bytes(track: String, offset: Int) = client.newCall(Request.Builder().url(root + track)
            .header("Range", "bytes=$offset-${offset+3}").build()).execute().use { it.body.bytes() }
        try {
            val data = bytes("/video", 0) + bytes("/video", 4) + bytes("/video", 8)
            assertArrayEquals(ByteArray(12) { it.toByte() }, data)
            bytes("/audio", 4)
            assertEquals(listOf("/video bytes=0-3", "/video bytes=4-7", "$alternate bytes=4-7",
                "$alternate bytes=8-11", "/audio bytes=4-7"), requests.toList())
        } finally {
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }
}

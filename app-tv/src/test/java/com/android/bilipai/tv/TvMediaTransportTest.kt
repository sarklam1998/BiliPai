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

    @Test fun continuousReadAndOpenEndedResumeKeepTheOriginalOffsetAcrossNodes() {
        val seen = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val body = ByteArray(12) { it.toByte() }
        server.createContext("/") { exchange ->
            val range = exchange.requestHeaders.getFirst("Range")
            val path = exchange.requestURI.path
            seen += "$path ${range ?: "full"}"
            val partial = path == "/backup" && range == "bytes=4-"
            val offset = if (partial) 4 else 0
            if (partial) exchange.responseHeaders.add("Content-Range", "bytes 4-11/12")
            val size = body.size - offset
            exchange.sendResponseHeaders(if (partial) 206 else 200, size.toLong())
            exchange.responseBody.use { it.write(body, offset, size) }
        }
        server.start()
        val root = "http://127.0.0.1:${server.address.port}"
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .addInterceptor(TvCdnInterceptor(listOf(listOf("$root/main", "$root/backup")))).build()
        try {
            val full = Request.Builder().url("$root/main").build()
            val resume = full.newBuilder().header("Range", "bytes=4-").build()
            client.newCall(full).execute().use { assertArrayEquals(body, it.body.bytes()) }
            client.newCall(resume).execute().use { assertArrayEquals(body.copyOfRange(4, 12), it.body.bytes()) }
            assertEquals(listOf("/main full", "/main bytes=4-", "/backup bytes=4-"), seen.toList())
        } finally {
            client.connectionPool.evictAll()
            server.stop(0)
        }
    }

    @Test fun truncatedBodyMovesTheResumedRequestToBackup() {
        val main = "https://one.example/video"
        val backup = "https://two.example/video"
        val seen = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(TvCdnInterceptor(listOf(listOf(main, backup))))
            .addInterceptor { chain ->
                val request = chain.request()
                seen += "${request.url} ${request.header("Range")}"
                val first = request.url.host == "one.example"
                val data = okio.Buffer().writeUtf8(if (first) "ab" else "cd")
                val body = object : okhttp3.ResponseBody() {
                    override fun contentLength() = if (first) 4L else 2L
                    override fun contentType() = null
                    override fun source() = data
                }
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(206).message("Partial Content").body(body)
                    .header("Content-Range", if (first) "bytes 0-3/4" else "bytes 2-3/4").build()
            }.build()
        fun range(offset: Int) = client.newCall(Request.Builder().url(main)
            .header("Range", "bytes=$offset-3").build()).execute().use { it.body.string() }
        assertThrows(java.io.EOFException::class.java) { range(0) }
        assertEquals("cd", range(2))
        assertEquals(listOf("$main bytes=0-3", "$backup bytes=2-3"), seen)
    }
}

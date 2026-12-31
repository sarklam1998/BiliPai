package com.android.bilipai.tv

import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status
import java.security.SecureRandom
import kotlinx.serialization.json.Json
import okio.buffer
import okio.source

private const val MAX_RULE_BYTES = 16_384L
private val ruleJson = Json { encodeDefaults = true }

/** One short-lived session. The QR secret stays in the fragment, never in request URLs. */
internal class TvFilterServer(
    private val address: String,
    private val page: String,
    private val read: () -> TvContentFilters,
    private val save: (TvContentFilters) -> Boolean,
) : NanoHTTPD(address, 0) {
    private val secret = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val host get() = "$address:$listeningPort"
    val qrUrl get() = "http://$host/#$secret"

    init {
        setAsyncRunner(object : DefaultAsyncRunner() {
            override fun exec(handler: ClientHandler) {
                if (running.size < 6) super.exec(handler) else handler.close()
            }
        })
    }

    private fun reply(status: Status, text: String = "", html: Boolean = false) =
        newFixedLengthResponse(status, if (html) "text/html; charset=utf-8" else "application/json; charset=utf-8", text).apply {
            closeConnection(true)
            addHeader("Cache-Control", "no-store")
            addHeader("Referrer-Policy", "no-referrer")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        }

    override fun serve(session: IHTTPSession): Response {
        val headers = session.headers
        if (headers["host"] != host || headers["origin"]?.let { it != "http://$host" } == true ||
            "transfer-encoding" in headers) return reply(Status.FORBIDDEN)
        if (session.method == Method.GET && session.uri == "/") return reply(Status.OK, page, html = true)
        if (session.uri != "/rules" || headers["authorization"] != "Bearer $secret") return reply(Status.FORBIDDEN)
        if (session.method == Method.GET) return reply(Status.OK, ruleJson.encodeToString(read()))
        if (session.method != Method.POST || headers["content-type"]?.substringBefore(';') != "application/json")
            return reply(Status.BAD_REQUEST)
        val length = headers["content-length"]?.toLongOrNull() ?: return reply(Status.BAD_REQUEST)
        if (length !in 1..MAX_RULE_BYTES) return reply(Status.BAD_REQUEST)
        val rules = try {
            val body = session.inputStream.source().buffer().readUtf8(length)
            ruleJson.decodeFromString<TvContentFilters>(body)
        } catch (_: Exception) {
            return reply(Status.BAD_REQUEST)
        }
        if (!rules.validForLan()) return reply(Status.BAD_REQUEST)
        return if (save(rules)) reply(Status.OK, "{}") else reply(Status.FORBIDDEN)
    }
}

internal fun TvContentFilters.validForLan(): Boolean =
    listOf(titles, creators, mids, danmaku).all { it.length <= 500 && it.none(Char::isISOControl) } &&
        mids.split(',', '，').all { it.isBlank() || (it.trim().toLongOrNull() ?: 0) > 0 }

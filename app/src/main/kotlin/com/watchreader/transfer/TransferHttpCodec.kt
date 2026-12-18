package com.watchreader.transfer

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * 局域网传书 HTTP 报文编解码、查询参数解析、常量时间鉴权与下载头安全构造工具。
 */
internal object TransferHttpCodec {
    private const val MAX_HEADER_BYTES = 16 * 1024
    private const val IO_BUFFER_SIZE = 32 * 1024
    private val headerTerminator = intArrayOf(13, 10, 13, 10)

    data class Request(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val token: String?,
        val length: Long,
        val name: String?
    )

    fun readHeaders(input: BufferedInputStream): Request {
        val bytes = ByteArrayOutputStream()
        var terminatorMatched = 0
        var complete = false
        while (bytes.size() < MAX_HEADER_BYTES) {
            val value = input.read()
            if (value < 0) break
            bytes.write(value)
            terminatorMatched = when {
                value == headerTerminator[terminatorMatched] -> terminatorMatched + 1
                value == headerTerminator[0] -> 1
                else -> 0
            }
            if (terminatorMatched == headerTerminator.size) {
                complete = true
                break
            }
        }
        if (!complete) return Request("", "", emptyMap(), null, -1, null)
        val lines = String(bytes.toByteArray(), Charsets.ISO_8859_1).split("\r\n")
        val first = lines.firstOrNull()?.split(' ').orEmpty()
        val rawTarget = first.getOrNull(1).orEmpty()
        val qIndex = rawTarget.indexOf('?')
        val path = if (qIndex >= 0) rawTarget.substring(0, qIndex) else rawTarget
        val query = if (qIndex >= 0) rawTarget.substring(qIndex + 1) else ""
        val queryParams = parseQueryParams(query)
        val headers = lines.drop(1).mapNotNull { line ->
            line.indexOf(':').takeIf { it > 0 }?.let {
                line.substring(0, it).lowercase() to line.substring(it + 1).trim()
            }
        }.toMap()
        val headerToken = headers["x-transfer-token"]
            ?: headers["authorization"]?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim()
        val token = if (queryParams.containsKey("token")) queryParams["token"] else headerToken
        val name = headers["x-filename"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf {
                it.length in 1..160 &&
                    it != "." &&
                    it != ".." &&
                    it.none { char -> char == '/' || char == '\\' || char.isISOControl() }
            }
        return Request(
            method = first.getOrNull(0).orEmpty(),
            path = path,
            queryParams = queryParams,
            token = token,
            length = headers["content-length"]?.toLongOrNull() ?: -1,
            name = name
        )
    }

    fun isValidToken(provided: String?, expected: String): Boolean {
        if (provided.isNullOrEmpty()) return false
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    fun copyExactly(input: InputStream, output: OutputStream, length: Long, progress: (Long) -> Unit) {
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var total = 0L
        while (total < length) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - total).toInt())
            require(n > 0) { "request truncated" }
            output.write(buffer, 0, n)
            total += n
            progress(total)
        }
    }

    fun respond(
        output: BufferedOutputStream,
        code: Int,
        body: String,
        contentType: String = "text/plain; charset=utf-8"
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        output.write(
            ("HTTP/1.1 $code ${reasonPhrase(code)}\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
        )
        output.write(bytes)
        output.flush()
    }

    fun sanitizeDownloadName(raw: String): String {
        val cleaned = raw
            .filterNot { it.isISOControl() || it == '"' || it == ';' || it == '/' || it == '\\' }
            .trim()
            .trimStart('.')
            .take(160)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "book.bin" else cleaned
    }

    fun buildContentDisposition(safeName: String): String {
        val ascii = safeName.map { ch ->
            if (ch.code in 0x20..0x7E && ch != '"' && ch != ';' && ch != '\\') ch else '_'
        }.joinToString("").ifBlank { "book.bin" }
        val encoded = URLEncoder.encode(safeName, "UTF-8").replace("+", "%20")
        return "attachment; filename=\"$ascii\"; filename*=UTF-8''$encoded"
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        return buildMap {
            query.split('&').forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val key = runCatching { URLDecoder.decode(part.substring(0, eq), "UTF-8") }.getOrNull()
                    val value = runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull()
                    if (key != null && value != null && !containsKey(key)) {
                        put(key, value)
                    }
                }
            }
        }
    }

    private fun reasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        500 -> "Internal Server Error"
        else -> "Error"
    }
}

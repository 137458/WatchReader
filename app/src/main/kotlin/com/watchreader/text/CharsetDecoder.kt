package com.watchreader.text

import java.io.File
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * 文本与标记语言的编码嗅探、BOM 识别与流式安全解码器。
 */
internal object CharsetDecoder {
    private const val STREAM_BUFFER_CHARS = 16 * 1024
    private const val MARKUP_SNIFF_BYTES = 4096

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val UTF16LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val UTF16BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

    private val XML_ENCODING_REGEX = Regex(
        """<\?xml[^>]*encoding\s*=\s*["']([A-Za-z0-9._-]+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val META_CHARSET_REGEX = Regex(
        """<meta[^>]*charset\s*=\s*["']?\s*([A-Za-z0-9._-]+)""",
        RegexOption.IGNORE_CASE
    )

    private data class BomSignature(val charset: Charset, val skipBytes: Int)

    fun decode(bytes: ByteArray, maxChars: Int = FormatParser.MAX_TEXT_CHARS): String {
        val bom = detectBom(bytes, bytes.size)
        if (bom != null) {
            val decoded = bom.charset.decode(ByteBuffer.wrap(bytes, bom.skipBytes, bytes.size - bom.skipBytes)).toString()
            require(decoded.length <= maxChars) { "正文过长，超过设备安全上限" }
            return decoded
        }
        val utf8 = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        val result = if (utf8 != null && utf8.count { it == '\uFFFD' } < 3) {
            utf8
        } else {
            runCatching { Charset.forName("GB18030").decode(ByteBuffer.wrap(bytes)).toString() }
                .getOrElse { utf8 ?: String(bytes, StandardCharsets.UTF_8) }
        }
        require(result.length <= maxChars) { "正文过长，超过设备安全上限" }
        return result
    }

    fun decode(source: File, maxChars: Int = FormatParser.MAX_TEXT_CHARS): String {
        val prefix = readHeadBytes(source, 3)
        val bom = detectBom(prefix.first, prefix.second)
        if (bom != null) {
            return readText(source, bom.charset, bom.skipBytes.toLong(), maxChars, strict = false)
        }
        return try {
            readText(source, StandardCharsets.UTF_8, 0L, maxChars, strict = true)
        } catch (_: CharacterCodingException) {
            readText(source, Charset.forName("GB18030"), 0L, maxChars, strict = false)
        }
    }

    fun decodeMarkupBytes(bytes: ByteArray, maxChars: Int = FormatParser.MAX_TEXT_CHARS): String {
        val bom = detectBom(bytes, bytes.size)
        if (bom != null) {
            val text = bom.charset.decode(ByteBuffer.wrap(bytes, bom.skipBytes, bytes.size - bom.skipBytes)).toString()
            require(text.length <= maxChars) { "正文过长，超过设备安全上限" }
            return text
        }
        val declared = detectDeclaredCharset(bytes, bytes.size)
        if (declared != null) {
            val decoded = runCatching {
                declared.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrNull()
            if (decoded != null) {
                require(decoded.length <= maxChars) { "正文过长，超过设备安全上限" }
                return decoded
            }
        }
        return decode(bytes, maxChars)
    }

    /**
     * 先嗅探头部（最多 4KB）的 BOM 与 XML/HTML 编码声明，再流式解码整文件并校验字符数上限。
     */
    fun readMarkup(source: File, maxChars: Int = FormatParser.MAX_TEXT_CHARS): String {
        val (head, headLen) = readHeadBytes(source, MARKUP_SNIFF_BYTES)
        val bom = detectBom(head, headLen)
        if (bom != null) {
            return readText(source, bom.charset, bom.skipBytes.toLong(), maxChars, strict = false)
        }
        val declared = detectDeclaredCharset(head, headLen)
        if (declared != null) {
            try {
                return readText(source, declared, 0L, maxChars, strict = true)
            } catch (_: CharacterCodingException) {
                // 声明编码存在损坏字节时回退到 UTF-8 / GB18030 检测
            }
        }
        return try {
            readText(source, StandardCharsets.UTF_8, 0L, maxChars, strict = true)
        } catch (_: CharacterCodingException) {
            readText(source, Charset.forName("GB18030"), 0L, maxChars, strict = false)
        }
    }

    fun detectDeclaredCharset(bytes: ByteArray, length: Int = bytes.size): Charset? {
        val headLen = minOf(length, MARKUP_SNIFF_BYTES)
        if (headLen <= 0) return null
        val asciiHead = String(bytes, 0, headLen, StandardCharsets.ISO_8859_1)
        val xmlMatch = XML_ENCODING_REGEX.find(asciiHead)
        val metaMatch = META_CHARSET_REGEX.find(asciiHead)
        val name = (xmlMatch ?: metaMatch)?.groupValues?.get(1)?.trim() ?: return null
        return runCatching { if (Charset.isSupported(name)) Charset.forName(name) else null }.getOrNull()
    }

    fun sniffBytesCharset(bytes: ByteArray, length: Int = bytes.size): Charset {
        val len = minOf(length, bytes.size)
        val bom = detectBom(bytes, len)
        if (bom != null) return bom.charset
        val utf8 = runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes, 0, len))
                .toString()
        }.getOrNull()
        return if (utf8 != null && utf8.count { it == '\uFFFD' } < 3) {
            StandardCharsets.UTF_8
        } else {
            runCatching { Charset.forName("GB18030") }.getOrElse { StandardCharsets.UTF_8 }
        }
    }

    private fun readHeadBytes(source: File, limit: Int): Pair<ByteArray, Int> {
        val buf = ByteArray(limit)
        var offset = 0
        source.inputStream().use { input ->
            while (offset < limit) {
                val n = input.read(buf, offset, limit - offset)
                if (n < 0) break
                offset += n
            }
        }
        return buf to offset
    }

    private fun detectBom(bytes: ByteArray, length: Int): BomSignature? = when {
        bytes.startsWith(UTF8_BOM, length) -> BomSignature(StandardCharsets.UTF_8, 3)
        bytes.startsWith(UTF16LE_BOM, length) -> BomSignature(Charsets.UTF_16LE, 2)
        bytes.startsWith(UTF16BE_BOM, length) -> BomSignature(Charsets.UTF_16BE, 2)
        else -> null
    }

    private fun readText(
        source: File,
        charset: Charset,
        skipBytes: Long,
        maxChars: Int,
        strict: Boolean
    ): String {
        val builder = StringBuilder(minOf(source.length(), 1024L * 1024).toInt())
        source.inputStream().buffered().use { input ->
            var skipped = 0L
            while (skipped < skipBytes) {
                val count = input.skip(skipBytes - skipped)
                if (count > 0) skipped += count else if (input.read() >= 0) skipped++ else break
            }
            val action = if (strict) CodingErrorAction.REPORT else CodingErrorAction.REPLACE
            val decoder = charset.newDecoder()
                .onMalformedInput(action)
                .onUnmappableCharacter(action)
            InputStreamReader(input, decoder).use { reader ->
                val buffer = CharArray(STREAM_BUFFER_CHARS)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    require(builder.length.toLong() + count <= maxChars) { "正文过长，超过设备安全上限" }
                    builder.append(buffer, 0, count)
                }
            }
        }
        return builder.toString()
    }

    private fun ByteArray.startsWith(prefix: ByteArray, availableLength: Int): Boolean =
        availableLength >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}

/**
 * 跨记录分块多字节流式解码器，支持 UTF-8、GB18030、UTF-16 等多字节边界衔接。
 */
internal class StreamingByteDecoder(
    charset: Charset,
    private val maxChars: Int,
    initialCapacity: Int = 4096
) {
    private val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    private val carry = ByteArray(16)
    private var carryLen = 0
    private val charBuf = CharBuffer.allocate(8192)
    val output = StringBuilder(initialCapacity)

    fun feed(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size, isEnd: Boolean = false) {
        var curOffset = offset
        var curLen = length

        if (carryLen > 0) {
            val take = minOf(curLen, carry.size - carryLen)
            if (take > 0) {
                bytes.copyInto(carry, destinationOffset = carryLen, startIndex = curOffset, endIndex = curOffset + take)
            }
            val bridgeLen = carryLen + take
            val bridgeBuf = ByteBuffer.wrap(carry, 0, bridgeLen)
            decodeBuffer(bridgeBuf, endOfInput = isEnd && take == curLen)

            val pos = bridgeBuf.position()
            if (pos >= carryLen) {
                val consumedFromBytes = pos - carryLen
                carryLen = 0
                curOffset += consumedFromBytes
                curLen -= consumedFromBytes
            } else {
                val rem = bridgeBuf.remaining()
                for (k in 0 until rem) {
                    carry[k] = carry[pos + k]
                }
                carryLen = rem
                curOffset += take
                curLen -= take
            }
        }

        if (curLen > 0) {
            val mainBuf = ByteBuffer.wrap(bytes, curOffset, curLen)
            decodeBuffer(mainBuf, endOfInput = isEnd)
            val rem = mainBuf.remaining()
            if (rem > 0) {
                val start = mainBuf.position()
                bytes.copyInto(carry, destinationOffset = 0, startIndex = start, endIndex = start + rem)
                carryLen = rem
            }
        } else if (isEnd) {
            // 即便输入为空，也必须以 endOfInput = true 驱动一次 decode，再安全 flush
            val tailBuf = ByteBuffer.wrap(carry, 0, carryLen)
            decodeBuffer(tailBuf, endOfInput = true)
            carryLen = 0
        }

        if (isEnd) {
            flushDecoder()
        }
    }

    private fun decodeBuffer(byteBuf: ByteBuffer, endOfInput: Boolean) {
        while (true) {
            charBuf.clear()
            val result = decoder.decode(byteBuf, charBuf, endOfInput)
            drainCharBuffer()
            if (result.isOverflow) continue
            break
        }
    }

    private fun flushDecoder() {
        while (true) {
            charBuf.clear()
            val result = decoder.flush(charBuf)
            drainCharBuffer()
            if (result.isOverflow) continue
            break
        }
    }

    private fun drainCharBuffer() {
        charBuf.flip()
        val count = charBuf.remaining()
        if (count > 0) {
            require(output.length.toLong() + count <= maxChars) { "正文过长，超过设备安全上限" }
            output.append(charBuf)
        }
    }
}

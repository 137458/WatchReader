package com.watchreader.text

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

class PalmMobiParserTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun decodesMultibyteCharactersSplitAcrossPalmRecordsWithoutCorruption() {
        val original = "<h1>第一章</h1><p>你好世界，春风吹过山海与星辰。</p><mbp:pagebreak/><h2>第二章</h2><p>长夜将明。</p>"
        val rawBytes = original.toByteArray(Charsets.UTF_8)
        // 故意在多字节 UTF-8 汉字中间切分记录，验证跨记录流式解码无乱码
        val splitPoint = original.indexOf("世界").let { original.substring(0, it).toByteArray(Charsets.UTF_8).size + 1 }
        val rec1 = rawBytes.copyOfRange(0, splitPoint)
        val rec2 = rawBytes.copyOfRange(splitPoint, rawBytes.size)

        val mobi = buildMobi(
            encodingCode = 65001,
            compression = 1,
            encryption = 0,
            fullName = "跨记录测试".toByteArray(Charsets.UTF_8),
            records = listOf(rec1, rec2)
        )
        val file = temporary.newFile("split.mobi").apply { writeBytes(mobi) }
        val parsed = FormatParser.parse("split.mobi", file)

        assertFalse("不得包含替换字符 U+FFFD", parsed.text.contains('\uFFFD'))
        assertTrue(parsed.text.contains("你好世界，春风吹过山海与星辰。"))
        assertTrue(parsed.text.contains("长夜将明。"))
        assertEquals(listOf("第一章", "第二章"), parsed.chapters.map { it.title })
        parsed.chapters.forEach { ch ->
            assertTrue(
                "章节 '${ch.title}' 偏移未对齐，实际: ${parsed.text.substring(ch.start, minOf(ch.end, ch.start + 16))}",
                parsed.text.substring(ch.start, ch.end).startsWith(ch.title)
            )
        }
    }

    @Test fun supportsExtendedMobiCodepages() {
        val cases = listOf(
            936 to Pair("GB18030", "<h1>第一章</h1><p>简体中文测试</p>"),
            54936 to Pair("GB18030", "<p>GB18030五四九三六</p>"),
            950 to Pair("Big5", "<p>繁體中文測試</p>"),
            932 to Pair("Shift_JIS", "<p>日本語のテスト</p>"),
            949 to Pair("EUC-KR", "<p>한국어 테스트</p>"),
            1200 to Pair("UTF-16LE", "<p>Unicode小端测试</p>"),
            1201 to Pair("UTF-16BE", "<p>Unicode大端测试</p>"),
            1251 to Pair("windows-1251", "<p>Привет мир</p>")
        )

        cases.forEach { (codePage, pair) ->
            val (charsetName, html) = pair
            val charset = Charset.forName(charsetName)
            val bodyBytes = html.toByteArray(charset)
            // 同时测试将记录切分在奇数偏移（对 UTF-16 和 GB18030 尤其严苛）
            val mid = (bodyBytes.size / 2).coerceAtLeast(1)
            val rec1 = bodyBytes.copyOfRange(0, mid)
            val rec2 = bodyBytes.copyOfRange(mid, bodyBytes.size)
            val mobi = buildMobi(
                encodingCode = codePage,
                compression = 1,
                encryption = 0,
                fullName = "CodePage$codePage".toByteArray(charset),
                records = listOf(rec1, rec2)
            )

            val parsed = FormatParser.parse("cp_$codePage.mobi", mobi)
            val expectedPlain = html.replace(Regex("<[^>]+>"), "\n").trim().replace(Regex("\\n+"), "\n")
            assertEquals("CodePage $codePage 解码失败", expectedPlain, parsed.text)
            assertFalse("CodePage $codePage 存在乱码", parsed.text.contains('\uFFFD'))
        }
    }

    @Test fun extractsChaptersFromAnchorsPagebreaksAndHeadingsInPalmHtml() {
        val html = """
            <p>扉页说明</p>
            <mbp:pagebreak/>
            <p>第1章 启航</p>
            <p>船只离开港口。</p>
            <a id="chap2"></a><h3>第二章 暗礁</h3>
            <p>海面起雾。</p>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val mobi = buildMobi(
            encodingCode = 65001,
            compression = 1,
            encryption = 0,
            fullName = "目录书".toByteArray(Charsets.UTF_8),
            records = listOf(html)
        )
        val parsed = FormatParser.parse("chapters.azw", mobi)

        assertEquals(listOf("开篇", "第1章 启航", "第二章 暗礁"), parsed.chapters.map { it.title })
        for (ch in parsed.chapters.drop(1)) {
            assertTrue(
                "章节 '${ch.title}' 偏移未对齐，实际: ${parsed.text.substring(ch.start, minOf(ch.end, ch.start + 16))}",
                parsed.text.substring(ch.start, ch.end).startsWith(ch.title)
            )
        }
    }

    @Test fun rejectsHuffCdicCompressionAndDrmWithClearChineseErrors() {
        val huffMobi = buildMobi(
            encodingCode = 65001,
            compression = 17480,
            encryption = 0,
            fullName = "HuffBook".toByteArray(),
            records = listOf(byteArrayOf(1, 2, 3))
        )
        try {
            FormatParser.parse("huff.azw", huffMobi)
            fail("expected HUFF/CDIC rejection")
        } catch (error: IllegalArgumentException) {
            val msg = error.message.orEmpty()
            assertTrue("异常应提示不支持 HUFF/CDIC，实际=$msg", msg.contains("不支持") && msg.contains("HUFF/CDIC"))
        }

        val drmMobi = buildMobi(
            encodingCode = 65001,
            compression = 2,
            encryption = 2,
            fullName = "DrmBook".toByteArray(),
            records = listOf(byteArrayOf(1, 2, 3))
        )
        try {
            FormatParser.parse("drm.mobi", drmMobi)
            fail("expected DRM rejection")
        } catch (error: IllegalArgumentException) {
            val msg = error.message.orEmpty()
            assertTrue("异常应提示 DRM 不受支持，实际=$msg", msg.contains("DRM") && msg.contains("不受支持"))
        }
    }

    private fun buildMobi(
        encodingCode: Int,
        compression: Int,
        encryption: Int,
        fullName: ByteArray,
        records: List<ByteArray>
    ): ByteArray {
        val textLength = records.sumOf { it.size }
        val mobiHeaderLength = 232
        val fullNameOffset = 16 + mobiHeaderLength
        val record0 = ByteBuffer.allocate(fullNameOffset + fullName.size).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(0, compression.toShort())
            putInt(4, textLength)
            putShort(8, records.size.toShort())
            putShort(10, 4096)
            putShort(12, encryption.toShort())
            put(16, 'M'.code.toByte())
            put(17, 'O'.code.toByte())
            put(18, 'B'.code.toByte())
            put(19, 'I'.code.toByte())
            putInt(20, mobiHeaderLength)
            putInt(28, encodingCode)
            putInt(84, fullNameOffset)
            putInt(88, fullName.size)
            position(fullNameOffset)
            put(fullName)
        }.array()

        val allRecords = listOf(record0) + records
        val tableSize = allRecords.size * 8
        val dataStart = 78 + tableSize
        val totalSize = dataStart + allRecords.sumOf { it.size }
        return ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN).apply {
            put("PalmTest".toByteArray(Charsets.US_ASCII))
            putShort(76, allRecords.size.toShort())
            var cursor = dataStart
            allRecords.forEachIndexed { idx, rec ->
                putInt(78 + idx * 8, cursor)
                cursor += rec.size
            }
            position(dataStart)
            allRecords.forEach { put(it) }
        }.array()
    }
}

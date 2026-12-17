package com.watchreader

import com.watchreader.text.DocumentBuilder
import com.watchreader.text.FormatParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class FormatParserTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun parsesTextFilesWithoutLoadingTheSourceBytesAsOneArray() {
        val text = "第一章 海风\n灯塔仍然亮着"
        val source = temporary.newFile("book.txt").apply { writeBytes(text.toByteArray(Charsets.UTF_8)) }

        val parsed = FormatParser.parse("book.txt", source)

        assertEquals(text, parsed.text)
        assertEquals(source.length(), parsed.sourceBytes)
    }

    @Test fun detectsUtf16AndGb18030() {
        val sample = "第一章 海风"
        assertEquals(sample, FormatParser.parse("a.txt", ("\uFEFF" + sample).toByteArray(Charsets.UTF_16LE)).text)
        assertTrue(FormatParser.parse("a.txt", sample.toByteArray(Charset.forName("GB18030"))).text.contains("海风"))
    }

    @Test fun parsesHtmlWithoutScriptAndStyle() {
        val parsed = FormatParser.parse("a.html", "<html><title>书</title><body><h1>章</h1><script>x</script><p>海风</p></body></html>".toByteArray())
        assertEquals("书", parsed.title)
        assertFalse(parsed.text.contains("x"))
        assertTrue(parsed.text.contains("海风"))
    }

    @Test fun parsesEpubSpine() {
        val bytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) { zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry() }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='O/book.opf'/></rootfiles></container>")
            add("O/book.opf", "<package><metadata><dc:title>潮声</dc:title></metadata><manifest><item id='a' href='a.xhtml'/></manifest><spine><itemref idref='a'/></spine></package>")
            add("O/a.xhtml", "<html><body><h1>第一章</h1><p>海风</p></body></html>")
        }}.toByteArray()
        val parsed = FormatParser.parse("a.epub", bytes)
        assertEquals("潮声", parsed.title)
        assertTrue(parsed.text.contains("海风"))
    }

    @Test fun parsesEpubManifestAttributesInEitherOrderFromAFile() {
        val bytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) { zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry() }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='O/book.opf'/></rootfiles></container>")
            add("O/book.opf", "<package><metadata><dc:title>潮声</dc:title></metadata><manifest><item href='a.xhtml' id='a'/></manifest><spine><itemref idref='a'/></spine></package>")
            add("O/a.xhtml", "<html><body><p>海风</p></body></html>")
        }}.toByteArray()
        val source = temporary.newFile("book.epub").apply { writeBytes(bytes) }

        val parsed = FormatParser.parse("book.epub", source)

        assertEquals("潮声", parsed.title)
        assertTrue(parsed.text.contains("海风"))
        assertEquals(bytes.size.toLong(), parsed.sourceBytes)
    }

    @Test fun rejectsEpubSpineBeforeAggregatingPastTextLimit() {
        val bytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) { zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry() }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='O/book.opf'/></rootfiles></container>")
            add("O/book.opf", "<package><metadata/><manifest><item id='a' href='a.xhtml'/></manifest><spine><itemref idref='a'/></spine></package>")
            add("O/a.xhtml", "<html><body>${"x".repeat(12_000_001)}</body></html>")
        }}.toByteArray()

        try {
            FormatParser.parse("large.epub", bytes)
            fail("expected oversized EPUB text to be rejected")
        } catch (error: IllegalArgumentException) {
            assertEquals("正文过长，超过设备安全上限", error.message)
        }
    }

    @Test fun parsesPalmDocLz77Records() {
        val expected = "海风海风".toByteArray()
        val raw = byteArrayOf(8) + expected.copyOfRange(0, 8) + byteArrayOf(4) + expected.copyOfRange(8, 12)
        val headerOffset = 78 + 16
        val recordOffset = headerOffset + 16
        val bytes = ByteBuffer.allocate(recordOffset + raw.size).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(headerOffset, 2)
            putInt(headerOffset + 4, expected.size)
            putShort(headerOffset + 8, 1)
            putShort(headerOffset + 12, 0)
            putShort(76, 2)
            putInt(78, headerOffset)
            putInt(86, recordOffset)
            position(recordOffset)
            put(raw)
        }.array()
        assertEquals("海风海风", FormatParser.parse("a.mobi", bytes).text)
    }

    @Test fun rejectsPalmDocDeclaredExpansionBeyondTheTextLimitBeforeDecoding() {
        val headerOffset = 78 + 16
        val recordOffset = headerOffset + 16
        val bytes = ByteBuffer.allocate(recordOffset + 1).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(headerOffset, 2)
            putInt(headerOffset + 4, FormatParser.MAX_TEXT_CHARS * 4 + 1)
            putShort(headerOffset + 8, 1)
            putShort(headerOffset + 12, 0)
            putShort(76, 2)
            putInt(78, headerOffset)
            putInt(86, recordOffset)
            put(recordOffset, 1)
        }.array()

        try {
            FormatParser.parse("oversized.mobi", bytes)
            fail("declared PalmDOC expansion must be bounded before decoding")
        } catch (error: IllegalArgumentException) {
            assertEquals("PalmDOC 正文超过安全上限", error.message)
        }
    }

    @Test fun treatsPalmDocDeclaredLengthAsUnsignedAndAllowsTheExactLimit() {
        val maximum = FormatParser.MAX_TEXT_CHARS * 4
        assertEquals(
            "PalmDOC 正文长度不完整",
            assertPalmDocFailure(maximum).message
        )
        assertEquals(
            "PalmDOC 正文超过安全上限",
            assertPalmDocFailure(-1).message
        )
    }

    private fun assertPalmDocFailure(textLength: Int): IllegalArgumentException {
        val headerOffset = 78 + 16
        val recordOffset = headerOffset + 16
        val bytes = ByteBuffer.allocate(recordOffset).order(ByteOrder.BIG_ENDIAN).apply {
            putShort(headerOffset, 2)
            putInt(headerOffset + 4, textLength)
            putShort(headerOffset + 8, 1)
            putShort(headerOffset + 12, 0)
            putShort(76, 2)
            putInt(78, headerOffset)
            putInt(86, recordOffset)
        }.array()
        try {
            FormatParser.parse("boundary.mobi", bytes)
        } catch (error: IllegalArgumentException) {
            return error
        }
        fail("expected PalmDOC failure for declared size $textLength")
        throw AssertionError("unreachable")
    }
}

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

    @Test fun parsesEpub3NavTocAndMapsAccurateUtf16Offsets() {
        val bytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>")
            add(
                "OEBPS/content.opf",
                """
                <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>海上灯塔</dc:title></metadata>
                  <manifest>
                    <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    <item id="c1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="chap2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="c1"/>
                    <itemref idref="c2"/>
                  </spine>
                </package>
                """.trimIndent()
            )
            add(
                "OEBPS/nav.xhtml",
                """
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                  <nav epub:type="toc">
                    <ol>
                      <li><a href="chap1.xhtml">序幕</a></li>
                      <li><a href="chap1.xhtml#sec2">风起之时</a></li>
                      <li><a href="chap2.xhtml">归航</a></li>
                    </ol>
                  </nav>
                </body>
                </html>
                """.trimIndent()
            )
            add("OEBPS/chap1.xhtml", "<html><body><p>开场白</p><h2 id='sec2'>第二节</h2><p>浪涌</p></body></html>")
            add("OEBPS/chap2.xhtml", "<html><body><p>尾声正文</p></body></html>")
        } }.toByteArray()

        val parsed = FormatParser.parse("nav.epub", bytes)

        assertEquals(listOf("序幕", "风起之时", "归航"), parsed.chapters.map { it.title })
        val second = parsed.chapters[1]
        val third = parsed.chapters[2]
        assertTrue(parsed.text.substring(second.start, second.end).startsWith("第二节"))
        assertTrue(parsed.text.substring(third.start, third.end).startsWith("尾声正文"))
    }

    @Test fun parsesEpub2TocNcxWithNestedNavPointsAndPercentEncodedHref() {
        val gb = Charset.forName("GB18030")
        val bytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value)
                zip.closeEntry()
            }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='O/book.opf'/></rootfiles></container>".toByteArray())
            add(
                "O/book.opf",
                """
                <package>
                  <metadata><dc:title>编码测试</dc:title></metadata>
                  <manifest>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="c1" href="%E7%AC%AC%E4%B8%80%E7%AB%A0%20%E6%B5%B7%E9%A3%8E.xhtml"/>
                  </manifest>
                  <spine toc="ncx"><itemref idref="c1"/></spine>
                </package>
                """.trimIndent().toByteArray()
            )
            add(
                "O/toc.ncx",
                """
                <ncx>
                  <navMap>
                    <navPoint id="n1" playOrder="1">
                      <navLabel><text>第一卷</text></navLabel>
                      <content src="%E7%AC%AC%E4%B8%80%E7%AB%A0%20%E6%B5%B7%E9%A3%8E.xhtml"/>
                      <navPoint id="n2" playOrder="2">
                        <navLabel><text>子节</text></navLabel>
                        <content src="%E7%AC%AC%E4%B8%80%E7%AB%A0%20%E6%B5%B7%E9%A3%8E.xhtml#sub"/>
                      </navPoint>
                    </navPoint>
                  </navMap>
                </ncx>
                """.trimIndent().toByteArray()
            )
            add(
                "O/第一章 海风.xhtml",
                "<?xml version='1.0' encoding='GB18030'?><html><body><p>你好世界</p><p id='sub'>子节内容</p></body></html>".toByteArray(gb)
            )
        } }.toByteArray()

        val parsed = FormatParser.parse("gb.epub", bytes)

        assertTrue(parsed.text.contains("你好世界"))
        assertTrue(parsed.text.contains("子节内容"))
        assertEquals(listOf("第一卷", "子节"), parsed.chapters.map { it.title })
        assertTrue(parsed.text.substring(parsed.chapters[1].start).startsWith("子节内容"))
    }

    @Test fun preservesBlockLineBreaksInHtmlAndEpubWithoutParagraphGluing() {
        val html = "<html><body><h1>标题</h1><p>第一段</p><p>第二段<br/>换行</p><ul><li>条目一</li><li>条目二</li></ul></body></html>"
        val parsedHtml = FormatParser.parse("a.html", html.toByteArray())
        assertEquals("标题\n第一段\n第二段\n换行\n条目一\n条目二", parsedHtml.text)

        val epubBytes = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>")
            add("book.opf", "<package><metadata><dc:title>排版</dc:title></metadata><manifest><item id='a' href='a.xhtml'/></manifest><spine><itemref idref='a'/></spine></package>")
            add("a.xhtml", html)
        } }.toByteArray()
        val parsedEpub = FormatParser.parse("layout.epub", epubBytes)
        assertTrue(parsedEpub.text.contains("第一段\n第二段\n换行\n条目一\n条目二"))
    }

    @Test fun parsesMobiFileStreamingWithMobiAndExthMetadataAndHtmlCleanup() {
        val bodyBytes = "<p>第一段&amp;测试</p><p>第二段<br/>换行&lt;ok&gt;</p>".toByteArray(Charsets.UTF_8)
        val fullName = "FullNameTitle".toByteArray(Charsets.UTF_8)
        val exthTitle = "潮汐之书".toByteArray(Charsets.UTF_8)
        val exthAuthor = "林海".toByteArray(Charsets.UTF_8)

        val exthRecords = ByteArrayOutputStream().apply {
            fun writeRec(type: Int, payload: ByteArray) {
                val buf = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
                buf.putInt(type)
                buf.putInt(8 + payload.size)
                buf.put(payload)
                write(buf.array())
            }
            writeRec(503, exthTitle)
            writeRec(100, exthAuthor)
        }.toByteArray()

        val mobiHeaderLength = 232
        val exthLength = 12 + exthRecords.size
        val fullNameOffset = 16 + mobiHeaderLength + exthLength
        val record0 = ByteBuffer.allocate(fullNameOffset + fullName.size).order(ByteOrder.BIG_ENDIAN).apply {
            // PalmDOC 16B
            putShort(0, 1) // no compression
            putInt(4, bodyBytes.size)
            putShort(8, 1)
            putShort(10, 4096)
            putShort(12, 0)
            // MOBI header
            put(16, 'M'.code.toByte())
            put(17, 'O'.code.toByte())
            put(18, 'B'.code.toByte())
            put(19, 'I'.code.toByte())
            putInt(20, mobiHeaderLength)
            putInt(28, 65001) // UTF-8
            putInt(84, fullNameOffset)
            putInt(88, fullName.size)
            putInt(128, 0x40) // has EXTH
            // EXTH header
            val exthStart = 16 + mobiHeaderLength
            put(exthStart, 'E'.code.toByte())
            put(exthStart + 1, 'X'.code.toByte())
            put(exthStart + 2, 'T'.code.toByte())
            put(exthStart + 3, 'H'.code.toByte())
            putInt(exthStart + 4, exthLength)
            putInt(exthStart + 8, 2)
            position(exthStart + 12)
            put(exthRecords)
            position(fullNameOffset)
            put(fullName)
        }.array()

        val headerOffset = 78 + 16
        val record1Offset = headerOffset + record0.size
        val mobiFileBytes = ByteBuffer.allocate(record1Offset + bodyBytes.size).order(ByteOrder.BIG_ENDIAN).apply {
            val dbName = "PalmFallback".toByteArray(Charsets.UTF_8)
            position(0)
            put(dbName)
            putShort(76, 2)
            putInt(78, headerOffset)
            putInt(86, record1Offset)
            position(headerOffset)
            put(record0)
            position(record1Offset)
            put(bodyBytes)
        }.array()

        val file = temporary.newFile("book.mobi").apply { writeBytes(mobiFileBytes) }
        val parsed = FormatParser.parse("book.mobi", file)

        assertEquals("潮汐之书", parsed.title)
        assertEquals("林海", parsed.author)
        assertEquals("第一段&测试\n第二段\n换行<ok>", parsed.text)
    }
}

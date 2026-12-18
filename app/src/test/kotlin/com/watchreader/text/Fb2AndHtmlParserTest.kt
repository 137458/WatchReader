package com.watchreader.text

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset

class Fb2AndHtmlParserTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun parsesFb2WithWindows1251EncodingAndExtractsAuthorsAndNestedSections() {
        val win1251 = Charset.forName("windows-1251")
        val fb2Xml = """
            <?xml version="1.0" encoding="windows-1251"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <author><first-name>Лев</first-name><last-name>Толстой</last-name></author>
                  <author><first-name>Анна</first-name></author>
                  <book-title>Война и мир</book-title>
                </title-info>
              </description>
              <body>
                <epigraph><p>Эпиграф</p></epigraph>
                <section>
                  <title><p>Часть 1</p></title>
                  <section>
                    <title><p>Глава 1</p></title>
                    <p>Первый абзац.</p>
                    <p>Второй абзац.</p>
                  </section>
                </section>
              </body>
              <body name="notes">
                <section><title><p>Примечания</p></title><p>Скрытый текст примечания</p></section>
              </body>
              <body name="comments">
                <section><p>Скрытый комментарий</p></section>
              </body>
              <binary id="cover.jpg" content-type="image/jpeg">AQIDBAUGBwgJ</binary>
            </FictionBook>
        """.trimIndent()

        val bytes = fb2Xml.toByteArray(win1251)
        val file = temporary.newFile("cyrillic.fb2").apply { writeBytes(bytes) }

        listOf(FormatParser.parse("cyrillic.fb2", bytes), FormatParser.parse("cyrillic.fb2", file)).forEach { parsed ->
            assertEquals("FB2", parsed.format)
            assertEquals("Война и мир", parsed.title)
            assertEquals("Лев Толстой / Анна", parsed.author)
            assertFalse(parsed.text.contains("Скрытый текст примечания"))
            assertFalse(parsed.text.contains("Скрытый комментарий"))
            assertFalse(parsed.text.contains("AQIDBAUGBwgJ"))
            assertTrue(parsed.text.contains("Первый абзац.\nВторой абзац."))
            assertEquals(listOf("开篇", "Часть 1", "Глава 1"), parsed.chapters.map { it.title })
            parsed.chapters.forEach { ch ->
                assertTrue(ch.start < ch.end)
                val slice = parsed.text.substring(ch.start, ch.end)
                if (ch.title != "开篇") assertTrue(slice.startsWith(ch.title)) else assertTrue(slice.startsWith("Эпиграф"))
            }
        }
    }

    @Test fun parsesFb2WithGb18030EncodingFiltersNotesAndBinaryAndExtractsNestedSections() {
        val gb = Charset.forName("GB18030")
        val fb2Xml = """
            <?xml version="1.0" encoding="GB18030"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <author><first-name>林</first-name><last-name>海</last-name></author>
                  <author><nickname>渔夫</nickname></author>
                  <book-title>潮汐之书</book-title>
                </title-info>
              </description>
              <body>
                <epigraph><p>卷首语</p></epigraph>
                <section>
                  <title><p>第一部</p></title>
                  <section>
                    <title><p>第一章 黎明</p></title>
                    <p>第一段正文。</p>
                    <p>第二段正文。</p>
                  </section>
                  <section>
                    <title><p>第二章 正午</p></title>
                    <poem><stanza><v>诗行一</v><v>诗行二</v></stanza></poem>
                  </section>
                </section>
              </body>
              <body name="notes">
                <section><title><p>附注</p></title><p>不应出现在正文中的注释内容</p></section>
              </body>
              <body name="comments">
                <section><p>不应出现在正文中的评论内容</p></section>
              </body>
              <binary id="cover.jpg" content-type="image/jpeg">AQIDBAUGBwgJ</binary>
            </FictionBook>
        """.trimIndent()

        val bytes = fb2Xml.toByteArray(gb)
        val file = temporary.newFile("novel.fb2").apply { writeBytes(bytes) }

        val fromBytes = FormatParser.parse("novel.fb2", bytes)
        val fromFile = FormatParser.parse("novel.fb2", file)

        listOf(fromBytes, fromFile).forEach { parsed ->
            assertEquals("FB2", parsed.format)
            assertEquals("潮汐之书", parsed.title)
            assertEquals("林 海 / 渔夫", parsed.author)
            assertFalse("附注 body 应被过滤", parsed.text.contains("不应出现在正文中的注释内容"))
            assertFalse("评论 body 应被过滤", parsed.text.contains("不应出现在正文中的评论内容"))
            assertFalse("binary 节点应被过滤", parsed.text.contains("AQIDBAUGBwgJ"))
            assertTrue("段落换行应保留", parsed.text.contains("第一段正文。\n第二段正文。"))
            assertTrue("诗行换行应保留", parsed.text.contains("诗行一\n诗行二"))

            assertEquals(listOf("开篇", "第一部", "第一章 黎明", "第二章 正午"), parsed.chapters.map { it.title })
            for (ch in parsed.chapters) {
                assertTrue(ch.start < ch.end)
                val slice = parsed.text.substring(ch.start, ch.end)
                if (ch.title != "开篇") {
                    assertTrue("章节 '${ch.title}' 偏移未对齐，实际开头: ${slice.take(16)}", slice.startsWith(ch.title))
                } else {
                    assertTrue(slice.startsWith("卷首语"))
                }
            }
        }
    }

    @Test fun parsesFb2WithUtf16BomFromFileStream() {
        val fb2Xml = """
            <?xml version="1.0" encoding="utf-16"?>
            <FictionBook>
              <description><title-info><book-title>星海</book-title><author><nickname>渔夫</nickname></author></title-info></description>
              <body>
                <section>
                  <title><p>序幕</p></title>
                  <p>海浪声。</p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent()
        val file = temporary.newFile("utf16.fb2").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + fb2Xml.toByteArray(Charsets.UTF_16LE))
        }
        val parsed = FormatParser.parse("utf16.fb2", file)
        assertEquals("星海", parsed.title)
        assertEquals("渔夫", parsed.author)
        assertEquals(listOf("序幕"), parsed.chapters.map { it.title })
        assertTrue(parsed.text.startsWith("序幕"))
    }

    @Test fun parsesHtmlFileStreamingWithMetaCharsetAndExtractsHeadingsAligned() {
        val gb = Charset.forName("GB18030")
        val html = """
            <html>
              <head><meta http-equiv="Content-Type" content="text/html; charset=GB18030"><title>山海志</title></head>
              <body>
                <p>前言简介</p>
                <h1>第一卷 东海</h1>
                <p>浪涛拍岸。</p>
                <p>   </p>
                <p>   </p>
                <p>   </p>
                <h2>第二节 归舟</h2>
                <p>灯塔明亮。</p>
                <h3>尾注</h3>
                <p>全书完。</p>
              </body>
            </html>
        """.trimIndent()
        val file = temporary.newFile("book.html").apply { writeBytes(html.toByteArray(gb)) }

        val parsed = FormatParser.parse("book.html", file)

        assertEquals("HTML", parsed.format)
        assertEquals("山海志", parsed.title)
        assertEquals(listOf("开篇", "第一卷 东海", "第二节 归舟", "尾注"), parsed.chapters.map { it.title })
        for (ch in parsed.chapters.drop(1)) {
            assertTrue(
                "HTML 章节 '${ch.title}' 偏移未对齐，实际=${parsed.text.substring(ch.start, minOf(ch.end, ch.start + 20))}",
                parsed.text.substring(ch.start, ch.end).startsWith(ch.title)
            )
        }
    }

    @Test fun rejectsOversizedHtmlStreamExceedingMaxChars() {
        val file = temporary.newFile("huge.html")
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write("<html><body><p>")
            val chunk = "a".repeat(100_000)
            repeat(121) { writer.write(chunk) } // 12,100,000 > MAX_TEXT_CHARS
            writer.write("</p></body></html>")
        }
        try {
            FormatParser.parse("huge.html", file)
            fail("expected oversized HTML file to be rejected")
        } catch (error: IllegalArgumentException) {
            assertEquals("正文过长，超过设备安全上限", error.message)
        }
    }
}

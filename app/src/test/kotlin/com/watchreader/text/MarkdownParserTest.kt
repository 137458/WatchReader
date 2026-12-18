package com.watchreader.text

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset

class MarkdownParserTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun extractsAtxHeadingsSkipsCodeFencesCleansInlineNoiseAndAlignsOffsets() {
        val md = """
            引子段落带有 `inline_code` 与 **加粗文本**。

            # 第一章 [风起](https://example.com)

            > 这是一段 *斜体* 引用，保留 snake_case_name 下划线。
            > > 嵌套引用与 ![插图](img.png) 文字。

            ```python
            # 代码块中的注释不应该成为章节
            def greet_user():
                return "**不要清理代码块**"
            ```

            ~~~
            ## 波浪线围栏中的二级标题也不应成为章节
            ~~~

            ## 第二节 🌊 沧海 ##

            正文结尾含 ~~删除线~~ 和 __下划线粗体__。
        """.trimIndent()

        val bytes = md.toByteArray(Charsets.UTF_8)
        val file = temporary.newFile("notes.md").apply { writeBytes(bytes) }

        val fromBytes = FormatParser.parse("notes.md", bytes)
        val fromFile = FormatParser.parse("notes.md", file)

        listOf(fromBytes, fromFile).forEach { parsed ->
            assertEquals("Markdown", parsed.format)
            assertEquals("第一章 风起", parsed.title)
            assertEquals(listOf("开篇", "第一章 风起", "第二节 🌊 沧海"), parsed.chapters.map { it.title })

            // 标记清洗校验
            assertFalse(parsed.text.contains("# 第一章"))
            assertFalse(parsed.text.contains("https://example.com"))
            assertFalse(parsed.text.contains("img.png"))
            assertFalse(parsed.text.contains("`inline_code`"))
            assertTrue(parsed.text.contains("inline_code"))
            assertTrue(parsed.text.contains("加粗文本"))
            assertTrue(parsed.text.contains("snake_case_name"))
            assertTrue(parsed.text.contains("文字"))
            assertTrue(parsed.text.contains("# 代码块中的注释不应该成为章节"))
            assertTrue(parsed.text.contains("**不要清理代码块**"))

            // UTF-16 偏移严格对齐校验
            assertEquals(0, parsed.chapters.first().start)
            assertEquals(parsed.text.length, parsed.chapters.last().end)
            for (i in parsed.chapters.indices) {
                val ch = parsed.chapters[i]
                assertTrue(ch.start < ch.end)
                if (i < parsed.chapters.lastIndex) {
                    assertEquals(ch.end, parsed.chapters[i + 1].start)
                }
                val slice = parsed.text.substring(ch.start, ch.end)
                if (ch.title != "开篇") {
                    assertTrue("Markdown 章节 '${ch.title}' 偏移未对齐，实际开头: ${slice.take(24)}", slice.startsWith(ch.title))
                } else {
                    assertTrue(slice.startsWith("引子段落"))
                }
            }
        }
    }

    @Test fun fallsBackToFirstNonBlankLineWhenNoHeadingsExistAndSupportsGb18030() {
        val md = "\n\n> 首行引用作为标题\n\n普通正文 [链接](https://a.b)"
        val bytes = md.toByteArray(Charset.forName("GB18030"))
        val parsed = FormatParser.parse("plain.markdown", bytes)

        assertEquals("Markdown", parsed.format)
        assertEquals("首行引用作为标题", parsed.title)
        assertTrue(parsed.chapters.isEmpty())
        assertEquals("首行引用作为标题\n\n普通正文 链接", parsed.text)
    }
}

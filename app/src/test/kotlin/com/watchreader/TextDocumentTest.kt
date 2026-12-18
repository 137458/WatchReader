package com.watchreader

import com.watchreader.core.ChapterInfo
import com.watchreader.text.DocumentBuilder
import com.watchreader.text.TextDocument
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextDocumentTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun normalizesAndReadsExactOffsets() {
        val root = temporary.newFolder()
        val text = "第一章 海\r\n风\r第二章 夜\n星"
        val index = DocumentBuilder.write(text, root)
        val doc = TextDocument.load(root)
        assertEquals("第一章 海\n风\n第二章 夜\n星", doc.read(0, 100))
        assertEquals(2, index.chapters.size)
        assertEquals("第二章 夜", index.chapterAt(8).title)
    }

    @Test fun normalizeRemovesLineEndWhitespaceWithoutChangingNewlines() {
        assertEquals("alpha\nbeta\ngamma", DocumentBuilder.normalize("alpha  \nbeta\t\r\ngamma"))
        assertEquals("alpha\nbeta", DocumentBuilder.normalize("alpha\nbeta"))
        assertEquals("alpha\nbeta", DocumentBuilder.normalize("alpha  \nbeta\t"))
    }

    @Test fun searchCrossesReadChunkBoundary() {
        val root = temporary.newFolder()
        val text = "雨".repeat(8190) + "海风" + "云".repeat(100)
        DocumentBuilder.write(text, root)
        val doc = TextDocument.load(root)
        assertEquals(listOf(8190), doc.search("海风").map { it.first })
    }

    @Test fun indexRoundTrips() {
        val root = temporary.newFolder()
        val index = DocumentBuilder.write("序章\n内容", root)
        assertEquals(index, com.watchreader.text.IndexCodec.decode(java.io.File(root, "index.json").readText()))
    }

    @Test fun recognizesExtendedChapterHeadingsAndSegmentsLongHeadinglessText() {
        val root1 = temporary.newFolder()
        val headed = "引子\n前情提要\nPart 1 Arrival\n正文内容\nPrologue\n最后一段"
        val index1 = DocumentBuilder.write(headed, root1)
        assertEquals(listOf("引子", "Part 1 Arrival", "Prologue"), index1.chapters.map { it.title })

        val root2 = temporary.newFolder()
        val paragraph = "这是一段没有章节标题的长篇正文内容，用来测试超长无标题分段。\n"
        val longText = paragraph.repeat(700) // ~22,400 chars
        val index2 = DocumentBuilder.write(longText, root2)
        assertTrue("expected multiple virtual chapters for long headingless text", index2.chapters.size >= 2)
        assertEquals(0, index2.chapters.first().start)
        assertEquals(index2.length, index2.chapters.last().end)
        for (i in 0 until index2.chapters.size - 1) {
            assertEquals(index2.chapters[i].end, index2.chapters[i + 1].start)
        }
    }

    @Test fun usesExplicitChaptersWhenProvidedAndFallsBackWhenEmpty() {
        val root = temporary.newFolder()
        val text = "前置说明\n正文第一部分\n正文第二部分"
        val explicit = listOf(
            ChapterInfo("真实目录一", 5, 12),
            ChapterInfo("真实目录二", 12, text.length)
        )
        val index = DocumentBuilder.write(text, root, explicit)
        assertEquals(listOf("开篇", "真实目录一", "真实目录二"), index.chapters.map { it.title })
        assertEquals(0, index.chapters.first().start)
        assertEquals(5, index.chapters.first().end)
    }

    @Test fun cachesBlocksInLruAndClosesFileHandleOnClose() {
        val root = temporary.newFolder()
        val text = (0 until 20).joinToString("") { idx ->
            val tag = "B%02d".format(idx)
            tag + "字".repeat(4096 - tag.length)
        }
        DocumentBuilder.write(text, root)
        val doc = TextDocument.load(root)

        val firstRead = doc.read(0, 5000)
        assertEquals(text.substring(0, 5000), firstRead)
        val tailOffset = 18 * 4096 + 100
        assertEquals(text.substring(tailOffset, tailOffset + 300), doc.read(tailOffset, 300))
        // 再次读取开头（即使被 LRU 淘汰也能正确重新加载）
        assertEquals(text.substring(0, 100), doc.read(0, 100))

        doc.close()
        try {
            doc.read(0, 10)
            fail("expected read after close to fail")
        } catch (_: IllegalStateException) {
            // expected
        }
        assertTrue("file handle should be released after close", java.io.File(root, "body.txt").delete())
    }

    @Test fun snippetsAtOffsetSkipBlankLinesCollapseSpacesAndClampToMaxChars() {
        val root = temporary.newFolder()
        val text = "第一行忽略\n   \n\u3000\t\n  海风   吹过   灯塔旁的   远方航道  \n下一行"
        DocumentBuilder.write(text, root)
        val doc = TextDocument.load(root)

        assertEquals("海风 吹过 灯塔旁的 远", doc.snippetAt(offset = 6, maxChars = 12))
        assertEquals("第一行忽略", doc.snippetAt(offset = 0, maxChars = 36))
        assertEquals("", doc.snippetAt(offset = doc.index.length, maxChars = 36))

        // 代理对截断保护与跨块读取
        val emojiRoot = temporary.newFolder()
        val emojiText = "🌊".repeat(4100) + "  海🌊风  "
        DocumentBuilder.write(emojiText, emojiRoot)
        val emojiDoc = TextDocument.load(emojiRoot)
        val snippet = emojiDoc.snippetAt(offset = 8200, maxChars = 3)
        assertEquals("海🌊", snippet)
        assertEquals("海", emojiDoc.snippetAt(offset = 8200, maxChars = 2))

        doc.close()
        emojiDoc.close()
    }

    @Test fun explicitOversizedChapterSplitsStablyWithoutLosingStartOffset() {
        val root = temporary.newFolder()
        val prefix = "序幕导读\n"
        val bodyParagraph = "这是一段很长的单章小说正文内容，包含自然换行分隔。\n"
        val text = prefix + bodyParagraph.repeat(800)
        val explicit = listOf(
            ChapterInfo("唯一超长正文章", prefix.length, text.length)
        )
        val index = DocumentBuilder.write(text, root, explicit)

        assertTrue("超长显式单章应稳健分节", index.chapters.size >= 3)
        assertEquals("开篇", index.chapters.first().title)
        assertEquals(0, index.chapters.first().start)
        assertEquals("唯一超长正文章", index.chapters[1].title)
        assertEquals(prefix.length, index.chapters[1].start)
        assertTrue(index.chapters[2].title.contains("续 2"))
        assertEquals(index.length, index.chapters.last().end)
        for (i in 0 until index.chapters.size - 1) {
            assertEquals(index.chapters[i].end, index.chapters[i + 1].start)
        }
    }
}

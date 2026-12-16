package com.watchreader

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
}

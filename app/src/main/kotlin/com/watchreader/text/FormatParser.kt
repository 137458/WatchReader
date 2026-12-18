package com.watchreader.text

import com.watchreader.core.ChapterInfo
import java.io.File

/**
 * 解析后的电子书文本、元数据与目录偏移结果。
 */
data class ParsedBook(
    val title: String,
    val author: String,
    val format: String,
    val text: String,
    val sourceBytes: Long,
    val chapters: List<ChapterInfo> = emptyList()
)

/**
 * 书籍格式统一解析入口。
 */
object FormatParser {
    const val MAX_TEXT_CHARS = 12_000_000
    private val extension = Regex("\\.([A-Za-z0-9]{1,8})$")

    fun parse(name: String, bytes: ByteArray): ParsedBook {
        val ext = extension.find(name.lowercase())?.groupValues?.get(1) ?: "txt"
        val parsed = when (ext) {
            "epub" -> EpubParser.parse(bytes)
            "html", "htm", "xhtml" -> MarkupFb2Parser.parseHtml(bytes, "HTML")
            "fb2" -> MarkupFb2Parser.parseFb2(bytes)
            "mobi", "prc", "azw" -> PalmMobiParser.parse(bytes, ext.uppercase())
            "md", "markdown" -> MarkdownTextParser.parse(bytes)
            else -> parsePlainText(CharsetDecoder.decode(bytes), "TXT", bytes.size.toLong())
        }
        require(parsed.text.length <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        return parsed.copy(sourceBytes = bytes.size.toLong())
    }

    fun parse(name: String, source: File): ParsedBook {
        require(source.isFile && source.length() in 1..(64L * 1024 * 1024)) { "源文件大小无效" }
        val ext = extension.find(name.lowercase())?.groupValues?.get(1) ?: "txt"
        val parsed = when (ext) {
            "epub" -> EpubParser.parse(source)
            "html", "htm", "xhtml" -> MarkupFb2Parser.parseHtmlFile(source, "HTML")
            "fb2" -> MarkupFb2Parser.parseFb2(source)
            "mobi", "prc", "azw" -> PalmMobiParser.parse(source, ext.uppercase())
            "md", "markdown" -> MarkdownTextParser.parse(source)
            else -> parsePlainText(CharsetDecoder.decode(source), "TXT", source.length())
        }
        require(parsed.text.length <= MAX_TEXT_CHARS) { "正文过长，超过设备安全上限" }
        return parsed.copy(sourceBytes = source.length())
    }

    private fun parsePlainText(text: String, format: String, sourceBytes: Long): ParsedBook {
        val title = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(100) ?: "未命名"
        return ParsedBook(title, "", format, text, sourceBytes)
    }
}

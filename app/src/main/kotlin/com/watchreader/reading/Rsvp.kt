package com.watchreader.reading

import kotlin.math.max
import kotlin.math.roundToLong

data class Token(val text: String, val start: Int, val end: Int, val pause: Float)

data class RsvpWindowChunk(
    val tokens: List<Token>,
    val nextWindowStart: Int,
    val reachesDocumentEnd: Boolean
)

object Rsvp {
    const val WINDOW_CHARS = 64 * 1024

    /**
     * 计算 RSVP 微步跳转后的目标索引，并在空列表时安全返回 0。
     */
    fun stepIndex(currentIndex: Int, delta: Int, tokenCount: Int): Int {
        if (tokenCount <= 0) return 0
        return (currentIndex + delta).coerceIn(0, tokenCount - 1)
    }

    private val SENTENCE_END_PUNCTUATION = setOf('。', '！', '？', '.', '!', '?', '…')
    private val CLAUSE_PUNCTUATION = setOf('，', '、', '；', '：', ',', ';', ':', '—')
    private val LEADING_PUNCTUATION = setOf('“', '‘', '「', '『', '（', '(', '【', '《', '[', '<')
    private val TRAILING_PUNCTUATION = setOf(
        '。', '！', '？', '.', '!', '?', '…',
        '，', '、', '；', '：', ',', ';', ':', '—',
        '”', '’', '」', '』', '）', ')', '】', '》', ']', '>', '"', '\''
    )
    private val PHRASE_TAIL_PARTICLES = setOf(
        '的', '了', '着', '过', '地', '得', '们',
        '吗', '呢', '吧', '啊', '呀', '哇', '哦', '嘛'
    )

    fun tokenize(text: String, base: Int = 0): List<Token> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<Token>()
        var i = 0
        val n = text.length

        while (i < n) {
            if (text[i].isWhitespace()) {
                i++
                continue
            }

            // 收集紧邻的前置标点（如左引号、左括号）
            val leadStart = i
            while (i < n && text[i] in LEADING_PUNCTUATION) {
                i++
            }
            val hasLeading = i > leadStart

            if (i >= n || text[i].isWhitespace()) {
                if (hasLeading) {
                    appendOrAttachToken(result, text, leadStart, i, base, attachToPrevious = false)
                }
                continue
            }

            val tokenStart = if (hasLeading) leadStart else i

            if (isCjkChar(text[i])) {
                var cjkEnd = i
                while (cjkEnd < n && isCjkChar(text[cjkEnd])) {
                    cjkEnd++
                }
                var cursor = i
                var firstChunk = true
                while (cursor < cjkEnd) {
                    val remaining = cjkEnd - cursor
                    val step = chooseCjkStep(text, cursor, remaining)
                    val chunkStart = if (firstChunk) tokenStart else cursor
                    var chunkEnd = cursor + step
                    firstChunk = false
                    cursor = chunkEnd

                    // 仅在当前 CJK 段末尾附着紧随的后置标点
                    if (cursor == cjkEnd) {
                        while (cursor < n && isTrailingPunctuation(text, cursor)) {
                            cursor++
                        }
                        chunkEnd = cursor
                    }
                    appendOrAttachToken(result, text, chunkStart, chunkEnd, base, attachToPrevious = false)
                }
                i = cursor
            } else if (isWordChar(text[i])) {
                var wordEnd = i
                while (wordEnd < n) {
                    val c = text[wordEnd]
                    if (isWordChar(c)) {
                        wordEnd++
                    } else if (isWordInternalConnector(text, wordEnd)) {
                        wordEnd++
                    } else {
                        break
                    }
                }
                while (wordEnd < n && isTrailingPunctuation(text, wordEnd)) {
                    wordEnd++
                }
                appendOrAttachToken(result, text, tokenStart, wordEnd, base, attachToPrevious = false)
                i = wordEnd
            } else {
                // 其他独立符号或后置标点
                var symEnd = i + 1
                while (symEnd < n && !text[symEnd].isWhitespace() && !isCjkChar(text[symEnd]) &&
                    !isWordChar(text[symEnd]) && text[symEnd] !in LEADING_PUNCTUATION
                ) {
                    symEnd++
                }
                val attach = result.isNotEmpty() &&
                    result.last().end == base + tokenStart &&
                    (tokenStart until symEnd).all { text[it] in TRAILING_PUNCTUATION }
                appendOrAttachToken(result, text, tokenStart, symEnd, base, attachToPrevious = attach)
                i = symEnd
            }
        }
        return result
    }

    fun planWindow(chunkText: String, chunkStart: Int, documentLength: Int): RsvpWindowChunk {
        val safeLength = documentLength.coerceAtLeast(0)
        val safeStart = chunkStart.coerceIn(0, safeLength)
        val allTokens = tokenize(chunkText, safeStart)
        val chunkEnd = (safeStart + chunkText.length).coerceAtMost(safeLength)
        val reachesEnd = chunkEnd >= safeLength
        if (reachesEnd || allTokens.size <= 1) {
            return RsvpWindowChunk(
                tokens = allTokens,
                nextWindowStart = chunkEnd,
                reachesDocumentEnd = reachesEnd
            )
        }
        val lastChar = chunkText.lastOrNull()
        val splitAtBoundary = lastChar != null && !lastChar.isWhitespace() && lastChar !in SENTENCE_END_PUNCTUATION
        return if (splitAtBoundary) {
            val trimmed = allTokens.dropLast(1)
            RsvpWindowChunk(
                tokens = trimmed,
                nextWindowStart = allTokens.last().start,
                reachesDocumentEnd = false
            )
        } else {
            RsvpWindowChunk(
                tokens = allTokens,
                nextWindowStart = chunkEnd,
                reachesDocumentEnd = false
            )
        }
    }

    fun millis(token: Token, wpm: Int): Long =
        max(35L, (60_000.0 / wpm.coerceIn(60, 900) * token.pause).roundToLong())

    fun focusIndex(token: Token): Int = when {
        token.text.length <= 1 -> 0
        token.text.length % 2 == 0 -> token.text.length / 2 - 1
        else -> token.text.length / 2
    }

    private fun chooseCjkStep(text: String, cursor: Int, remaining: Int): Int {
        if (remaining <= 3) return remaining
        if (remaining == 4) return 2
        if (remaining >= 5 && text[cursor + 2] in PHRASE_TAIL_PARTICLES) return 3
        if (remaining >= 4 && text[cursor + 1] in PHRASE_TAIL_PARTICLES) return 2
        return 2
    }

    private fun appendOrAttachToken(
        out: MutableList<Token>,
        source: String,
        start: Int,
        end: Int,
        base: Int,
        attachToPrevious: Boolean
    ) {
        val slice = source.substring(start, end)
        if (attachToPrevious && out.isNotEmpty()) {
            val prev = out.removeAt(out.lastIndex)
            val merged = prev.text + slice
            out.add(Token(merged, prev.start, base + end, computePause(merged)))
        } else {
            out.add(Token(slice, base + start, base + end, computePause(slice)))
        }
    }

    private fun computePause(value: String): Float {
        var hasSentenceEnd = false
        var hasClause = false
        value.forEachIndexed { index, c ->
            if (c in SENTENCE_END_PUNCTUATION) {
                val isDecimalPoint = c == '.' &&
                    index > 0 && index + 1 < value.length &&
                    value[index - 1].isDigit() && value[index + 1].isDigit()
                if (!isDecimalPoint) hasSentenceEnd = true
            } else if (c in CLAUSE_PUNCTUATION) {
                hasClause = true
            }
        }
        return when {
            hasSentenceEnd -> 1.8f
            hasClause -> 1.35f
            value.length >= 12 -> 1.2f
            else -> 1f
        }
    }

    private fun isCjkChar(c: Char): Boolean {
        val code = c.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF ||
            code in 0x3040..0x309F ||
            code in 0x30A0..0x30FF ||
            code in 0xAC00..0xD7AF
    }

    private fun isWordChar(c: Char): Boolean = !c.isWhitespace() && !isCjkChar(c) &&
        c !in LEADING_PUNCTUATION && c !in TRAILING_PUNCTUATION &&
        (c.isLetterOrDigit())

    private fun isWordInternalConnector(text: String, index: Int): Boolean {
        val c = text[index]
        if (c != '\'' && c != '-' && c != '_' && c != '.') return false
        return index > 0 && index + 1 < text.length &&
            isWordChar(text[index - 1]) && isWordChar(text[index + 1])
    }

    private fun isTrailingPunctuation(text: String, index: Int): Boolean {
        val c = text[index]
        if (c !in TRAILING_PUNCTUATION) return false
        // 避免把数字中间的小数点当作后置标点
        if (c == '.' && index > 0 && index + 1 < text.length &&
            text[index - 1].isDigit() && text[index + 1].isDigit()
        ) {
            return false
        }
        return true
    }
}

class StrongDamper(private val units: Float = 2.5f, private val windowMs: Long = 120L) {
    private var carry = 0f
    private var last = 0L
    fun step(delta: Float, now: Long): Int {
        if (last != 0L && now - last > windowMs) carry = 0f
        last = now
        carry += delta
        if (kotlin.math.abs(carry) < units) return 0
        val result = carry.toInt().coerceIn(-4, 4)
        carry -= result
        return result
    }
}

data class RsvpCrownResponse(val rateDelta: Int, val vibrationPixels: Int)

class RsvpCrownInput(private val damper: StrongDamper = StrongDamper()) {
    fun consume(delta: Float, now: Long, hapticsEnabled: Boolean): RsvpCrownResponse =
        RsvpCrownResponse(
            rateDelta = damper.step(delta, now),
            vibrationPixels = if (hapticsEnabled) delta.toInt() else 0
        )
}

/**
 * 记录前后台活跃阅读时长，切后台或暂停时立即结算并清零起点，避免息屏挂机计入阅读时长。
 */
class ReadingSessionTracker(private val maxSegmentSeconds: Long = 1800L) {
    private var activeSinceMs: Long? = null

    fun onResume(nowMs: Long) {
        if (activeSinceMs == null) {
            activeSinceMs = nowMs
        }
    }

    fun onPauseOrStop(nowMs: Long): Long {
        val started = activeSinceMs ?: return 0L
        activeSinceMs = null
        return ((nowMs - started) / 1000L).coerceIn(0L, maxSegmentSeconds)
    }

    fun isActive(): Boolean = activeSinceMs != null
}

package com.watchreader

import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import com.watchreader.reading.StrongDamper
import com.watchreader.reading.Token
import org.junit.Assert.*
import org.junit.Test

class RsvpTest {
    @Test fun punctuationAddsPause() {
        val tokens = Rsvp.tokenize("海风。 远方")
        assertTrue(Rsvp.millis(tokens[0], 300) > Rsvp.millis(tokens[1], 300))
    }

    @Test fun focusIndexCentersToken() {
        assertEquals(0, Rsvp.focusIndex(Token("海", 0, 1, 1f)))
        assertEquals(0, Rsvp.focusIndex(Token("海风", 0, 2, 1f)))
    }

    @Test fun strongDamperRequiresAccumulation() {
        val damper = StrongDamper()
        assertEquals(0, damper.step(1f, 100))
        assertTrue(damper.step(2f, 110) > 0)
    }

    @Test fun crownHapticsCanChangeWithoutResettingRateDamping() {
        val input = RsvpCrownInput()

        val enabled = input.consume(1f, 100, hapticsEnabled = true)
        val disabled = input.consume(2f, 110, hapticsEnabled = false)
        val reenabled = input.consume(1f, 120, hapticsEnabled = true)

        assertEquals(0, enabled.rateDelta)
        assertEquals(1, enabled.vibrationPixels)
        assertEquals(3, disabled.rateDelta)
        assertEquals(0, disabled.vibrationPixels)
        assertEquals(0, reenabled.rateDelta)
        assertEquals(1, reenabled.vibrationPixels)
    }

    @Test fun chineseParagraphSplitsIntoReadablePhraseTokens() {
        val text = "春天的微风吹过平静的湖面，远处的山峦渐渐清晰。"
        val tokens = Rsvp.tokenize(text, base = 100)

        assertTrue("中文无空格段落应拆分为多个短语 Token，实际=${tokens.size}", tokens.size >= 6)
        tokens.forEach { token ->
            val coreLength = token.text.count { !it.isWhitespace() && Character.getType(it) != Character.OTHER_PUNCTUATION.toInt() }
            assertTrue("单个中文短语核心长度应在 1..3 字之间，实际=${token.text}", coreLength in 1..3)
            assertEquals(token.text, text.substring(token.start - 100, token.end - 100))
        }
        assertEquals(text, tokens.joinToString("") { it.text })
    }

    @Test fun mixedChineseEnglishAndNumbersTokenizeCleanly() {
        val text = "使用WatchReader在2026年阅读第1章，体验很好！"
        val tokens = Rsvp.tokenize(text)

        assertTrue(tokens.any { it.text == "WatchReader" })
        assertTrue(tokens.any { it.text == "2026" })
        assertTrue(tokens.any { it.text.endsWith("！") && it.pause >= 1.7f })
        assertEquals(text, tokens.joinToString("") { it.text })
        tokens.forEach { token ->
            assertEquals(token.text, text.substring(token.start, token.end))
        }
    }

    @Test fun punctuationPauseWeightsSentenceAndClauseBreaks() {
        val tokens = Rsvp.tokenize("你好，世界。Hello!")
        val commaToken = tokens.first { it.text.contains("，") }
        val periodToken = tokens.first { it.text.contains("。") }
        val bangToken = tokens.first { it.text.contains("!") }

        assertTrue(periodToken.pause > commaToken.pause)
        assertTrue(bangToken.pause > commaToken.pause)
        assertFalse(tokens.any { it.text == "，" || it.text == "。" || it.text == "!" })
    }

    @Test fun rsvpWindowPlanAdvancesAcrossBoundaryWithoutSplittingWord() {
        val chunkText = "alpha beta gam"
        val documentLength = 30
        val plan = Rsvp.planWindow(chunkText, chunkStart = 0, documentLength = documentLength)

        assertEquals(listOf("alpha", "beta"), plan.tokens.map { it.text })
        assertEquals(11, plan.nextWindowStart)
        assertFalse(plan.reachesDocumentEnd)

        val finalChunk = "gamma delta"
        val finalPlan = Rsvp.planWindow(finalChunk, chunkStart = 11, documentLength = 22)
        assertEquals(listOf("gamma", "delta"), finalPlan.tokens.map { it.text })
        assertEquals(22, finalPlan.nextWindowStart)
        assertTrue(finalPlan.reachesDocumentEnd)
    }

    @Test fun stepIndexClampsWithinTokenBounds() {
        assertEquals(0, Rsvp.stepIndex(0, -5, 10))
        assertEquals(7, Rsvp.stepIndex(2, 5, 10))
        assertEquals(9, Rsvp.stepIndex(7, 5, 10))
        assertEquals(0, Rsvp.stepIndex(3, 5, 0))
    }
}

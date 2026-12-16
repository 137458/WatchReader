package com.watchreader.reading

import kotlin.math.max
import kotlin.math.roundToLong

data class Token(val text: String, val start: Int, val end: Int, val pause: Float)

object Rsvp {
    fun tokenize(text: String, base: Int = 0): List<Token> = Regex("\\S+").findAll(text).map { match ->
        val value = match.value
        val pause = when {
            value.any { it in "。！？" } -> 1.8f
            value.any { it in "，、；：" } -> 1.35f
            value.length >= 12 -> 1.2f
            else -> 1f
        }
        Token(value, base + match.range.first, base + match.range.last + 1, pause)
    }.toList()

    fun millis(token: Token, wpm: Int): Long = max(35L, (60_000.0 / wpm.coerceIn(60, 900) * token.pause).roundToLong())
    fun focusIndex(token: Token): Int = when { token.text.length <= 1 -> 0; token.text.length % 2 == 0 -> token.text.length / 2 - 1; else -> token.text.length / 2 }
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

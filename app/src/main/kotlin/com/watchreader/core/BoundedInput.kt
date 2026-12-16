package com.watchreader.core

import java.io.InputStream

class SizeLimitExceeded(val limit: Long) : IllegalArgumentException("文件超过 ${limit / (1024 * 1024)} MiB 限制")

fun InputStream.readBounded(limit: Long, onBytes: (Long) -> Unit = {}): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        total += n
        if (total > limit) throw SizeLimitExceeded(limit)
        out.write(buffer, 0, n)
        onBytes(total)
    }
    return out.toByteArray()
}

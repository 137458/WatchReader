package com.watchreader.app

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import com.watchreader.core.FontMode
import java.io.File

/**
 * 遵循 ADR-010 零包体策略，优先探测系统内置简中宋体衬线文件并缓存加载结果；
 * 当设备不存在可用宋体文件或加载异常时静默返回 `null` 并回退到 [FontFamily.Serif]。
 */
internal object CjkSerifFont {
    val CANDIDATE_PATHS: List<String> = listOf(
        "/system/fonts/SourceHanSerifCN-Regular.otf",
        "/system/fonts/SourceHanSerifSC-Regular.otf",
        "/system/fonts/NotoSerifSC-Regular.otf",
        "/system/fonts/NotoSerifSC-Regular.ttf",
        "/system/fonts/FZSongS-Regular.ttf",
        "/system/fonts/OppoSerif-Regular.ttf",
        "/system/fonts/NotoSerifCJK-Regular.ttc"
    )

    @Volatile
    private var resolved: Boolean = false

    @Volatile
    private var cachedFamily: FontFamily? = null

    fun findFirstReadableFontPath(
        paths: List<String> = CANDIDATE_PATHS,
        isReadableFile: (String) -> Boolean = ::defaultIsReadableFile
    ): String? = paths.firstOrNull { isReadableFile(it) }

    fun resolveCustomSerifFamily(
        paths: List<String> = CANDIDATE_PATHS,
        isReadableFile: (String) -> Boolean = ::defaultIsReadableFile,
        typefaceLoader: (String) -> Typeface = { path -> Typeface.createFromFile(path) }
    ): FontFamily? {
        for (path in paths) {
            if (!isReadableFile(path)) continue
            val loaded = runCatching { typefaceLoader(path) }.getOrNull() ?: continue
            return FontFamily(loaded)
        }
        return null
    }

    fun resolvedFontFamily(): FontFamily? {
        if (resolved) return cachedFamily
        return synchronized(this) {
            if (!resolved) {
                cachedFamily = resolveCustomSerifFamily()
                resolved = true
            }
            cachedFamily
        }
    }

    private fun defaultIsReadableFile(path: String): Boolean {
        val file = File(path)
        return file.isFile && file.canRead()
    }
}

/**
 * 统一解析阅读器与设置预览的字体族。
 */
internal fun resolveReaderFontFamily(
    font: FontMode,
    customSerif: FontFamily? = CjkSerifFont.resolvedFontFamily()
): FontFamily = when (font) {
    FontMode.SERIF -> customSerif ?: FontFamily.Serif
    FontMode.MONO -> FontFamily.Monospace
    FontMode.SANS -> FontFamily.SansSerif
}

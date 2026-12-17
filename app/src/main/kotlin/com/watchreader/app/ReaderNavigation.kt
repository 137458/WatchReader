package com.watchreader.app

import com.watchreader.core.TapMode

enum class ReaderPage {
    SHELF,
    READER,
    SEARCH,
    SETTINGS,
    CHAPTERS,
    BOOKMARKS,
    RSVP,
    TRANSFER
}

object ReaderNavigation {
    fun backTarget(page: ReaderPage): ReaderPage? = when (page) {
        ReaderPage.SHELF -> null
        ReaderPage.READER,
        ReaderPage.SEARCH,
        ReaderPage.SETTINGS,
        ReaderPage.TRANSFER -> ReaderPage.SHELF
        ReaderPage.CHAPTERS,
        ReaderPage.BOOKMARKS,
        ReaderPage.RSVP -> ReaderPage.READER
    }
}

object ReaderTapInput {
    fun direction(mode: TapMode, x: Float, y: Float, width: Float, height: Float): Int =
        when (mode) {
            TapMode.LEFT_RIGHT -> if (width <= 0f) 0 else if (x < width / 2f) -1 else 1
            TapMode.VERTICAL -> if (height <= 0f) 0 else if (y < height / 2f) -1 else 1
            TapMode.OFF -> 0
        }
}

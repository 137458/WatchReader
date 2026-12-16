package com.watchreader.app

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharedImportUrisTest {
    @Test fun sendMultipleImportsEveryStreamUri() {
        val first = Uri.parse("content://books/one")
        val second = Uri.parse("content://books/two")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(
            Intent.EXTRA_STREAM,
            arrayListOf(first, second)
        )

        assertEquals(listOf(first, second), SharedImportUris.extract(intent))
    }

    @Test fun clipDataAndStreamExtrasAreCombinedWithoutDuplicateUris() {
        val first = Uri.parse("content://books/one")
        val second = Uri.parse("content://books/two")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(first, second))
        intent.clipData = android.content.ClipData.newRawUri("book", first)

        assertEquals(listOf(first, second), SharedImportUris.extract(intent))
    }

    @Test fun sendAndViewIntentsReturnTheirSingleUri() {
        val shared = Uri.parse("content://books/shared")
        val viewed = Uri.parse("content://books/viewed")

        assertEquals(
            listOf(shared),
            SharedImportUris.extract(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, shared))
        )
        assertEquals(listOf(viewed), SharedImportUris.extract(Intent(Intent.ACTION_VIEW, viewed)))
    }
}

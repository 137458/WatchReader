package com.watchreader.transfer

import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferQrCodeTest {
    @Test
    fun encodesAReadableSquareForThePhoneAddress() {
        val address = "http://192.168.1.42:8888"
        val matrix = TransferQrCode.encode(address, 160)

        assertEquals(160, matrix.width)
        assertEquals(160, matrix.height)
        var darkModules = 0
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) darkModules++
            }
        }
        assertTrue("QR output must contain encoded modules", darkModules > 0)

        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) 0xFF000000.toInt() else -1
        }
        val decoded = MultiFormatReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(matrix.width, matrix.height, pixels)))
        )
        assertEquals(address, decoded.text)
    }

    @Test
    fun encodesReachableAddressWithTokenQueryParameter() {
        val address = "http://192.168.1.42:8888/?token=0123456789abcdef0123456789abcdef"
        val matrix = TransferQrCode.encode(address, 256)

        assertEquals(256, matrix.width)
        assertEquals(256, matrix.height)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) 0xFF000000.toInt() else -1
        }
        val decoded = MultiFormatReader().decode(
            BinaryBitmap(HybridBinarizer(RGBLuminanceSource(matrix.width, matrix.height, pixels)))
        )
        assertEquals(address, decoded.text)
    }
}

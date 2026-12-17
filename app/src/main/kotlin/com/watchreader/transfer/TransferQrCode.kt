package com.watchreader.transfer

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter

object TransferQrCode {
    fun encode(contents: String, size: Int): BitMatrix {
        require(contents.isNotBlank())
        require(size >= 64)
        return QRCodeWriter().encode(
            contents,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(EncodeHintType.MARGIN to 4)
        )
    }
}

package com.xavior.baiyunkeys.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrImageDecoderTest {

    @Test
    fun decodesQrFromRgbPixels() {
        val text = "门禁名称：测试楼门禁\n门禁 MAC：AA:BB:CC:11:22:33\n门禁 Key：0123456789ABCDEF\n蓝牙名称："
        val size = 480
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1,
            ),
        )
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size, index / size]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }

        assertEquals(text, decodeQrPixels(size, size, pixels))
    }

    @Test
    fun returnsNullWhenThereIsNoQrCode() {
        val pixels = IntArray(80 * 80) { 0xFFFFFFFF.toInt() }

        assertNull(decodeQrPixels(80, 80, pixels))
    }
}

package com.kpoplibrary.si.pairing

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

@RunWith(RobolectricTestRunner::class)
class QrCodeGeneratorTest {
    @Test
    fun `integer scaled matrices decode to the same content`() {
        val content = "http://192.168.1.2:8899/#token"
        val matrix = requireNotNull(QrCodeGenerator.encode(content))
        for (scale in 2..4) {
            val side = matrix.width * scale
            val pixels = IntArray(side * side) { index ->
                if (matrix[index % side / scale, index / side / scale]) 0xff000000.toInt() else 0xffffffff.toInt()
            }
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))
            org.junit.Assert.assertEquals(content, QRCodeReader().decode(bitmap).text)
        }
    }
    @Test
    fun `encoded matrix includes four module quiet zone`() {
        val matrix = requireNotNull(QrCodeGenerator.encode("http://192.168.1.2:8899/#token"))
        val bounds = matrix.enclosingRectangle
        assertTrue(bounds[0] >= 4 && bounds[1] >= 4)
        assertTrue(matrix.width - bounds[0] - bounds[2] >= 4)
        assertTrue(matrix.height - bounds[1] - bounds[3] >= 4)
    }
    @Test
    fun `generates qr bitmap in memory`() {
        assertNotNull(QrCodeGenerator.generate("http://192.168.1.2:8899/#token"))
    }

    @Test
    fun `rejects blank content`() {
        assertNull(QrCodeGenerator.generate(""))
    }
}

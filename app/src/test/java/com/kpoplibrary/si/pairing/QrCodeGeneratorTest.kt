package com.kpoplibrary.si.pairing

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QrCodeGeneratorTest {
    @Test
    fun `generates qr bitmap in memory`() {
        assertNotNull(QrCodeGenerator.generate("http://192.168.1.2:8899/#token"))
    }

    @Test
    fun `rejects blank content`() {
        assertNull(QrCodeGenerator.generate(""))
    }
}

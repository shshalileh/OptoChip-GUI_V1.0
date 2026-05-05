package com.shahriar.st25dv_nfc.nfc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.StandardCharsets

class NdefTextCodecTest {
    @Test
    fun encodePayload_createsUtf8EnglishTextPayload() {
        val payload = NdefTextCodec.encodePayload("Hello tag")

        assertArrayEquals(
            byteArrayOf(0x02) +
                "en".toByteArray(StandardCharsets.US_ASCII) +
                "Hello tag".toByteArray(StandardCharsets.UTF_8),
            payload
        )
    }

    @Test
    fun decodePayload_readsUtf8TextPayload() {
        val payload = byteArrayOf(0x02) +
            "en".toByteArray(StandardCharsets.US_ASCII) +
            "ST25DV04KC ready".toByteArray(StandardCharsets.UTF_8)

        assertEquals("ST25DV04KC ready", NdefTextCodec.decodePayload(payload))
    }

    @Test
    fun decodePayload_returnsNullForEmptyPayload() {
        assertNull(NdefTextCodec.decodePayload(byteArrayOf()))
    }

    @Test
    fun decodePayload_returnsNullWhenLanguageCodeIsTruncated() {
        assertNull(NdefTextCodec.decodePayload(byteArrayOf(0x05, 0x65, 0x6E)))
    }
}

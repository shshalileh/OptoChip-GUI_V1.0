package com.shahriar.st25dv_nfc.nfc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RawNdefTextRecordParserTest {
    @Test
    fun decodeTextRecords_readsAckTextRecord() {
        val result = RawNdefTextRecordParser.decodeTextRecords(textRecord("F0"))

        assertEquals(listOf("F0"), result.getOrThrow())
    }

    @Test
    fun decodeTextRecords_readsRtcResponseTextRecord() {
        val result = RawNdefTextRecordParser.decodeTextRecords(textRecord("A008040B2233"))

        assertEquals(listOf("A008040B2233"), result.getOrThrow())
    }

    @Test
    fun decodeTextRecords_ignoresNonTextRecord() {
        val uriRecord = bytes(0xD1, 0x01, 0x01, 0x55, 0x00)

        val result = RawNdefTextRecordParser.decodeTextRecords(uriRecord)

        assertTrue(result.isSuccess)
        assertEquals(emptyList<String>(), result.getOrThrow())
    }

    @Test
    fun decodeTextRecords_rejectsMalformedNdefRecord() {
        val malformed = bytes(0xD1, 0x01, 0x05, 0x54, 0x02, 0x65)

        val result = RawNdefTextRecordParser.decodeTextRecords(malformed)

        assertTrue(result.isFailure)
    }

    private fun textRecord(text: String): ByteArray {
        val payload = NdefTextCodec.encodePayload(text)
        return bytes(0xD1, 0x01, payload.size, 0x54) + payload
    }

    private fun bytes(vararg values: Int): ByteArray {
        return values.map { it.toByte() }.toByteArray()
    }
}

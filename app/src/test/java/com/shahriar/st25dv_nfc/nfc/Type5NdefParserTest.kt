package com.shahriar.st25dv_nfc.nfc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Type5NdefParserTest {
    @Test
    fun extractNdefMessage_readsShortNdefTlv() {
        val ndef = textRecord("F0")
        val memory = type5Memory(0x03, ndef.size, *ndef.toUnsignedInts(), 0xFE)

        val result = Type5NdefParser.extractNdefMessage(memory)

        assertTrue(result.isSuccess)
        assertArrayEquals(ndef, result.getOrThrow().messageBytes)
    }

    @Test
    fun extractNdefMessage_readsExtendedNdefTlv() {
        val ndef = textRecord("A008040B2233")
        val memory = type5Memory(0x03, 0xFF, 0x00, ndef.size, *ndef.toUnsignedInts(), 0xFE)

        val result = Type5NdefParser.extractNdefMessage(memory)

        assertTrue(result.isSuccess)
        assertArrayEquals(ndef, result.getOrThrow().messageBytes)
    }

    @Test
    fun extractNdefMessage_skipsNullTlvBeforeNdefTlv() {
        val ndef = textRecord("F0")
        val memory = type5Memory(0x00, 0x00, 0x03, ndef.size, *ndef.toUnsignedInts(), 0xFE)

        val result = Type5NdefParser.extractNdefMessage(memory)

        assertTrue(result.isSuccess)
        assertArrayEquals(ndef, result.getOrThrow().messageBytes)
    }

    @Test
    fun extractNdefMessage_rejectsTerminatorBeforeNdefTlv() {
        val result = Type5NdefParser.extractNdefMessage(type5Memory(0xFE))

        assertTrue(result.isFailure)
    }

    @Test
    fun extractNdefMessage_rejectsIncompleteTlvPayload() {
        val result = Type5NdefParser.extractNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0x03, 0x10, 0xD1, 0x01)
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun locateNdefMessage_reportsShortTlvLocationWithoutPayload() {
        val result = Type5NdefParser.locateNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0x03, 0x09)
        )

        val location = result.getOrThrow()
        assertEquals(6, location.payloadOffset)
        assertEquals(9, location.payloadLength)
        assertEquals(15, location.requiredMemoryBytes)
        assertEquals(512, location.capacityBytes)
    }

    @Test
    fun locateNdefMessage_reportsExtendedTlvLocationWithoutPayload() {
        val result = Type5NdefParser.locateNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0x03, 0xFF, 0x00, 0x13)
        )

        val location = result.getOrThrow()
        assertEquals(8, location.payloadOffset)
        assertEquals(19, location.payloadLength)
        assertEquals(27, location.requiredMemoryBytes)
        assertEquals(512, location.capacityBytes)
    }

    @Test
    fun locateNdefMessage_skipsNullTlvsBeforeNdef() {
        val result = Type5NdefParser.locateNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0x00, 0x00, 0x03, 0x09)
        )

        val location = result.getOrThrow()
        assertEquals(8, location.payloadOffset)
        assertEquals(9, location.payloadLength)
        assertEquals(17, location.requiredMemoryBytes)
    }

    @Test
    fun locateNdefMessage_rejectsTerminatorBeforeNdef() {
        val result = Type5NdefParser.locateNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0xFE)
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun locateNdefMessage_rejectsIncompleteExtendedLength() {
        val result = Type5NdefParser.locateNdefMessage(
            bytes(0xE1, 0x40, 0x40, 0x05, 0x03, 0xFF, 0x00)
        )

        assertTrue(result.isFailure)
    }

    private fun type5Memory(vararg tlvBytes: Int): ByteArray {
        val memory = ByteArray(512)
        bytes(0xE1, 0x40, 0x40, 0x05).copyInto(memory)
        bytes(*tlvBytes).copyInto(memory, destinationOffset = 4)
        return memory
    }

    private fun textRecord(text: String): ByteArray {
        val payload = NdefTextCodec.encodePayload(text)
        return bytes(0xD1, 0x01, payload.size, 0x54) + payload
    }

    private fun ByteArray.toUnsignedInts(): IntArray {
        return map { it.toInt() and 0xFF }.toIntArray()
    }

    private fun bytes(vararg values: Int): ByteArray {
        return values.map { it.toByte() }.toByteArray()
    }
}

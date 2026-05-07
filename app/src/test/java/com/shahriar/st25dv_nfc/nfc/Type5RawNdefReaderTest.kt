package com.shahriar.st25dv_nfc.nfc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Type5RawNdefReaderTest {
    @Test
    fun readTextRecordsFromBlocks_readsTinyAckWithFewBlocks() {
        val memory = type5Memory(0x03, textRecord("F0").size, *textRecord("F0").toUnsignedInts(), 0xFE)

        val result = readFromMemory(memory).getOrThrow()

        assertEquals(listOf("F0"), result.textRecords)
        assertEquals(false, result.usedFallback)
        assertTrue(result.blocksRead < 128)
        assertEquals(4, result.blocksRead)
    }

    @Test
    fun readTextRecordsFromBlocks_readsRtcResponseOnlyThroughRequiredBlocks() {
        val ndef = textRecord("A008040B2233")
        val memory = type5Memory(0x03, ndef.size, *ndef.toUnsignedInts(), 0xFE)

        val result = readFromMemory(memory).getOrThrow()

        assertEquals(listOf("A008040B2233"), result.textRecords)
        assertEquals(false, result.usedFallback)
        assertTrue(result.blocksRead < 128)
        assertEquals(7, result.blocksRead)
    }

    @Test
    fun readTextRecordsFromBlocks_fallsBackWhenHeaderWindowCannotLocateNdef() {
        val ndef = textRecord("F0")
        val delayedTlv = IntArray(16) { 0x00 } +
            intArrayOf(0x03, ndef.size) +
            ndef.toUnsignedInts() +
            intArrayOf(0xFE)
        val memory = type5Memory(*delayedTlv)

        val result = readFromMemory(memory).getOrThrow()

        assertEquals(listOf("F0"), result.textRecords)
        assertEquals(true, result.usedFallback)
        assertEquals(128, result.blocksRead)
    }

    @Test
    fun readTextRecordsFromBlocks_returnsFailureWhenFallbackCannotDecode() {
        val memory = type5Memory(0x03, 0x03, 0xD1, 0x01, 0x05, 0xFE)

        val result = readFromMemory(memory)

        assertTrue(result.isFailure)
    }

    private fun readFromMemory(memory: ByteArray): Result<Type5RawNdefBlockRead> {
        return Type5RawNdefReader.readTextRecordsFromBlocks { blockNumber ->
            val start = blockNumber * BLOCK_SIZE
            if (start >= memory.size) {
                ByteArray(BLOCK_SIZE)
            } else {
                memory.copyOfRange(start, minOf(start + BLOCK_SIZE, memory.size))
                    .copyOf(BLOCK_SIZE)
            }
        }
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

    private companion object {
        const val BLOCK_SIZE = 4
    }
}

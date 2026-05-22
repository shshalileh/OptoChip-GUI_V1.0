package com.shahriar.st25dv_nfc.nfc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcResponseAwaiterTest {
    private val tagInfo = NfcTagInfo(
        id = "01:02",
        technologies = listOf("NfcV", "Ndef")
    )

    @Test
    fun awaitUpdatedTextRecord_returnsImmediatelyForAckResponse() {
        val clock = FakeClock()
        val reads = mutableListOf(success("F0"))

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "040014140A0F",
            timeoutMs = 1_000L,
            pollIntervalMs = 100L,
            initialDelayMs = 0L,
            readTextRecords = { reads.removeAt(0) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Success)
        assertEquals(listOf("F0"), (result as NfcResponseAwaitResult.Success).read.textRecords)
        assertEquals(0L, clock.now())
    }

    @Test
    fun awaitUpdatedTextRecord_returnsImmediatelyForNdefRepairText() {
        val clock = FakeClock()
        val reads = mutableListOf(success("ERR01"))

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "040014140A0F",
            timeoutMs = 1_000L,
            pollIntervalMs = 100L,
            initialDelayMs = 0L,
            readTextRecords = { reads.removeAt(0) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Success)
        assertEquals(listOf("ERR01"), (result as NfcResponseAwaitResult.Success).read.textRecords)
        assertEquals(0L, clock.now())
    }

    @Test
    fun awaitUpdatedTextRecord_ignoresBlankAndCommandTextUntilStableChangedText() {
        val clock = FakeClock()
        val reads = mutableListOf(
            success("20"),
            success(""),
            success("F0"),
            success("F0")
        )

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "20",
            timeoutMs = 1_000L,
            pollIntervalMs = 100L,
            initialDelayMs = 0L,
            readTextRecords = { reads.removeAt(0) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Success)
        assertEquals(listOf("F0"), (result as NfcResponseAwaitResult.Success).read.textRecords)
    }

    @Test
    fun awaitUpdatedTextRecord_retriesTransientReadErrorsAndRequiresFreshStableReads() {
        val clock = FakeClock()
        val reads = mutableListOf(
            NfcReadResult.Error(tagInfo, "Could not read the tag."),
            success("F0"),
            NfcReadResult.Error(tagInfo, "The tag contains malformed NDEF data."),
            success("F0"),
            success("F0")
        )

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "20",
            timeoutMs = 1_000L,
            pollIntervalMs = 100L,
            initialDelayMs = 0L,
            readTextRecords = { reads.removeAt(0) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Success)
        assertEquals(listOf("F0"), (result as NfcResponseAwaitResult.Success).read.textRecords)
    }

    @Test
    fun awaitUpdatedTextRecord_retriesMalformedRawMemoryUntilStableResponse() {
        val clock = FakeClock()
        val reads = mutableListOf(
            success("20"),
            NfcReadResult.Error(tagInfo, "Malformed raw Type 5 NDEF memory."),
            success("900EE2"),
            success("900EE2")
        )

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "20",
            timeoutMs = 1_000L,
            pollIntervalMs = 100L,
            initialDelayMs = 0L,
            readTextRecords = { reads.removeAt(0) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Success)
        assertEquals(listOf("900EE2"), (result as NfcResponseAwaitResult.Success).read.textRecords)
    }

    @Test
    fun awaitUpdatedTextRecord_timesOutWhenOnlyCommandTextIsRead() {
        val clock = FakeClock()

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "20",
            timeoutMs = 1_000L,
            pollIntervalMs = 250L,
            initialDelayMs = 300L,
            readTextRecords = { success("20") },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertTrue(result is NfcResponseAwaitResult.Timeout)
        assertEquals(tagInfo, (result as NfcResponseAwaitResult.Timeout).lastTagInfo)
        assertEquals(1_000L, clock.now())
    }

    @Test
    fun awaitUpdatedTextRecord_returnsUnsupportedImmediately() {
        val clock = FakeClock()

        val result = NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = "20",
            timeoutMs = 1_000L,
            pollIntervalMs = 250L,
            initialDelayMs = 0L,
            readTextRecords = { NfcReadResult.Unsupported(tagInfo) },
            elapsedRealtimeMs = clock::now,
            sleepMs = clock::sleep
        )

        assertEquals(NfcResponseAwaitResult.Unsupported(tagInfo), result)
        assertEquals(0L, clock.now())
    }

    private fun success(text: String): NfcReadResult.Success {
        return NfcReadResult.Success(NfcTextRead(tagInfo, listOf(text)))
    }

    private class FakeClock {
        private var currentMs = 0L

        fun now(): Long = currentMs

        fun sleep(durationMs: Long) {
            currentMs += durationMs
        }
    }
}

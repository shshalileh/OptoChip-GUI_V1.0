package com.shahriar.st25dv_nfc.nfc

import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolCodec
import com.shahriar.st25dv_nfc.nfc.protocol.NfcProtocolResponse

sealed interface NfcResponseAwaitResult {
    data class Success(val read: NfcTextRead) : NfcResponseAwaitResult
    data class Timeout(val lastTagInfo: NfcTagInfo?) : NfcResponseAwaitResult
    data class Unsupported(val tagInfo: NfcTagInfo) : NfcResponseAwaitResult
}

object NfcResponseAwaiter {
    const val DEFAULT_TIMEOUT_MS: Long = 10_000L
    const val DEFAULT_POLL_INTERVAL_MS: Long = 250L
    const val DEFAULT_INITIAL_DELAY_MS: Long = 300L

    fun awaitUpdatedTextRecord(
        commandText: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
        initialDelayMs: Long = DEFAULT_INITIAL_DELAY_MS,
        readTextRecords: () -> NfcReadResult,
        elapsedRealtimeMs: () -> Long,
        sleepMs: (Long) -> Unit
    ): NfcResponseAwaitResult {
        val boundedTimeoutMs = timeoutMs.coerceAtLeast(0L)
        val deadlineMs = elapsedRealtimeMs() + boundedTimeoutMs
        sleepIfPositive(minOf(initialDelayMs, boundedTimeoutMs), sleepMs)

        var lastTagInfo: NfcTagInfo? = null
        var candidateText: String? = null

        do {
            when (val result = readTextRecords()) {
                is NfcReadResult.Success -> {
                    lastTagInfo = result.read.tagInfo
                    val text = result.read.textRecords.firstOrNull().orEmpty()
                    when {
                        text.isBlank() || text == commandText -> candidateText = null
                        text.isRecognizedTerminalResponse() -> return NfcResponseAwaitResult.Success(result.read)
                        text == candidateText -> return NfcResponseAwaitResult.Success(result.read)
                        else -> candidateText = text
                    }
                }
                is NfcReadResult.Unsupported -> {
                    return NfcResponseAwaitResult.Unsupported(result.tagInfo)
                }
                is NfcReadResult.Error -> {
                    lastTagInfo = result.tagInfo
                    candidateText = null
                }
            }

            val remainingMs = deadlineMs - elapsedRealtimeMs()
            if (remainingMs <= 0L) break
            sleepIfPositive(minOf(pollIntervalMs, remainingMs), sleepMs)
        } while (elapsedRealtimeMs() <= deadlineMs)

        return NfcResponseAwaitResult.Timeout(lastTagInfo)
    }

    private fun sleepIfPositive(durationMs: Long, sleepMs: (Long) -> Unit) {
        if (durationMs > 0L) {
            sleepMs(durationMs)
        }
    }

    private fun String.isRecognizedTerminalResponse(): Boolean {
        return when (NfcProtocolCodec.decodeResponse(this)) {
            is NfcProtocolResponse.Malformed,
            is NfcProtocolResponse.Unknown -> false
            else -> true
        }
    }
}

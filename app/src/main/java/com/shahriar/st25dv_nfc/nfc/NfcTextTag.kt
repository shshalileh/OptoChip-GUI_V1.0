package com.shahriar.st25dv_nfc.nfc

import android.nfc.FormatException
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.SystemClock
import java.io.IOException

data class NfcTagInfo(
    val id: String,
    val technologies: List<String>,
    val isWritable: Boolean? = null,
    val maxSizeBytes: Int? = null,
    val messageSizeBytes: Int? = null
)

data class NfcTextRead(
    val tagInfo: NfcTagInfo,
    val textRecords: List<String>
)

sealed interface NfcReadResult {
    data class Success(val read: NfcTextRead) : NfcReadResult
    data class Unsupported(val tagInfo: NfcTagInfo) : NfcReadResult
    data class Error(val tagInfo: NfcTagInfo, val message: String) : NfcReadResult
}

sealed interface NfcWriteResult {
    data class Success(val read: NfcTextRead) : NfcWriteResult
    object EmptyText : NfcWriteResult
    data class Unsupported(val tagInfo: NfcTagInfo) : NfcWriteResult
    data class NotWritable(val tagInfo: NfcTagInfo) : NfcWriteResult
    data class PayloadTooLarge(
        val tagInfo: NfcTagInfo,
        val payloadSizeBytes: Int,
        val maxSizeBytes: Int
    ) : NfcWriteResult

    data class Error(val tagInfo: NfcTagInfo, val message: String) : NfcWriteResult
}

object NfcTextTag {
    const val READER_FLAGS: Int = NfcAdapter.FLAG_READER_NFC_V

    fun readTextRecords(tag: Tag): NfcReadResult {
        val ndef = Ndef.get(tag) ?: return NfcReadResult.Unsupported(tag.basicInfo())

        return try {
            ndef.connect()
            val message = ndef.ndefMessage
            val tagInfo = ndef.connectedInfo(tag, message)
            val texts = message?.records.orEmpty().mapNotNull(::decodeTextRecord)
            NfcReadResult.Success(NfcTextRead(tagInfo, texts))
        } catch (exception: Exception) {
            NfcReadResult.Error(tag.basicInfo(), exception.readableMessage("read"))
        } finally {
            ndef.closeQuietly()
        }
    }

    fun writeTextRecord(tag: Tag, text: String): NfcWriteResult {
        if (text.isBlank()) return NfcWriteResult.EmptyText

        val ndef = Ndef.get(tag) ?: return NfcWriteResult.Unsupported(tag.basicInfo())

        return try {
            ndef.connect()
            val currentMessage = ndef.ndefMessage
            val currentInfo = ndef.connectedInfo(tag, currentMessage)

            if (!ndef.isWritable) {
                return NfcWriteResult.NotWritable(currentInfo)
            }

            val message = NdefMessage(
                arrayOf(NdefRecord.createTextRecord("en", text))
            )
            val payloadSize = message.toByteArray().size
            if (payloadSize > ndef.maxSize) {
                return NfcWriteResult.PayloadTooLarge(
                    tagInfo = currentInfo,
                    payloadSizeBytes = payloadSize,
                    maxSizeBytes = ndef.maxSize
                )
            }

            ndef.writeNdefMessage(message)
            NfcWriteResult.Success(
                NfcTextRead(
                    tagInfo = ndef.connectedInfo(tag, message),
                    textRecords = listOf(text)
                )
            )
        } catch (exception: Exception) {
            NfcWriteResult.Error(tag.basicInfo(), exception.readableMessage("write"))
        } finally {
            ndef.closeQuietly()
        }
    }

    fun awaitUpdatedTextRecord(
        tag: Tag,
        commandText: String,
        timeoutMs: Long = NfcResponseAwaiter.DEFAULT_TIMEOUT_MS,
        pollIntervalMs: Long = NfcResponseAwaiter.DEFAULT_POLL_INTERVAL_MS,
        initialDelayMs: Long = NfcResponseAwaiter.DEFAULT_INITIAL_DELAY_MS
    ): NfcResponseAwaitResult {
        return NfcResponseAwaiter.awaitUpdatedTextRecord(
            commandText = commandText,
            timeoutMs = timeoutMs,
            pollIntervalMs = pollIntervalMs,
            initialDelayMs = initialDelayMs,
            readTextRecords = { Type5RawNdefReader.readTextRecords(tag) },
            elapsedRealtimeMs = SystemClock::elapsedRealtime,
            sleepMs = SystemClock::sleep
        )
    }

    private fun decodeTextRecord(record: NdefRecord): String? {
        val isTextRecord = record.tnf == NdefRecord.TNF_WELL_KNOWN &&
            record.type.contentEquals(NdefRecord.RTD_TEXT)
        if (!isTextRecord) return null

        return NdefTextCodec.decodePayload(record.payload)
    }

    private fun Ndef.connectedInfo(tag: Tag, message: NdefMessage?): NfcTagInfo {
        return tag.basicInfo(
            isWritable = isWritable,
            maxSizeBytes = maxSize,
            messageSizeBytes = message?.toByteArray()?.size ?: 0
        )
    }

    private fun Tag.basicInfo(
        isWritable: Boolean? = null,
        maxSizeBytes: Int? = null,
        messageSizeBytes: Int? = null
    ): NfcTagInfo {
        return NfcTagInfo(
            id = id.toHexString(),
            technologies = techList.map { it.substringAfterLast('.') },
            isWritable = isWritable,
            maxSizeBytes = maxSizeBytes,
            messageSizeBytes = messageSizeBytes
        )
    }

    private fun ByteArray.toHexString(): String {
        if (isEmpty()) return "Unknown"
        return joinToString(separator = ":") { byte -> "%02X".format(byte) }
    }

    private fun Exception.readableMessage(operation: String): String {
        return when (this) {
            is IOException -> "Could not $operation the tag. Hold the phone steady and try again."
            is FormatException -> "The tag contains malformed NDEF data."
            is IllegalStateException -> "The tag connection closed before the $operation finished."
            else -> localizedMessage ?: "Unexpected NFC $operation error."
        }
    }

    private fun Ndef.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
        }
    }
}

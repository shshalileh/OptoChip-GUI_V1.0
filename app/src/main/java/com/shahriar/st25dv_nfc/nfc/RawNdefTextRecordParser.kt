package com.shahriar.st25dv_nfc.nfc

object RawNdefTextRecordParser {
    private const val FLAG_MESSAGE_BEGIN = 0x80
    private const val FLAG_MESSAGE_END = 0x40
    private const val FLAG_CHUNKED = 0x20
    private const val FLAG_SHORT_RECORD = 0x10
    private const val FLAG_ID_LENGTH_PRESENT = 0x08
    private const val TNF_MASK = 0x07
    private const val TNF_WELL_KNOWN = 0x01
    private val RTD_TEXT = byteArrayOf(0x54)

    fun decodeTextRecords(messageBytes: ByteArray): Result<List<String>> {
        if (messageBytes.isEmpty()) {
            return Result.success(emptyList())
        }

        val texts = mutableListOf<String>()
        var offset = 0
        var recordIndex = 0

        while (offset < messageBytes.size) {
            val header = messageBytes[offset++].toUnsignedInt()
            if (recordIndex == 0 && (header and FLAG_MESSAGE_BEGIN) == 0) {
                return Result.failure(IllegalArgumentException("First NDEF record is missing the message-begin flag."))
            }
            if ((header and FLAG_CHUNKED) != 0) {
                return Result.failure(IllegalArgumentException("Chunked NDEF records are not supported."))
            }

            if (offset >= messageBytes.size) {
                return Result.failure(IllegalArgumentException("NDEF type length is missing."))
            }
            val typeLength = messageBytes[offset++].toUnsignedInt()

            val payloadLength = if ((header and FLAG_SHORT_RECORD) != 0) {
                if (offset >= messageBytes.size) {
                    return Result.failure(IllegalArgumentException("Short NDEF payload length is missing."))
                }
                messageBytes[offset++].toUnsignedInt()
            } else {
                if (offset + 4 > messageBytes.size) {
                    return Result.failure(IllegalArgumentException("NDEF payload length is truncated."))
                }
                val length = readUint32(messageBytes, offset)
                offset += 4
                if (length > Int.MAX_VALUE) {
                    return Result.failure(IllegalArgumentException("NDEF payload is too large."))
                }
                length.toInt()
            }

            val idLength = if ((header and FLAG_ID_LENGTH_PRESENT) != 0) {
                if (offset >= messageBytes.size) {
                    return Result.failure(IllegalArgumentException("NDEF ID length is missing."))
                }
                messageBytes[offset++].toUnsignedInt()
            } else {
                0
            }

            if (offset + typeLength + idLength + payloadLength > messageBytes.size) {
                return Result.failure(IllegalArgumentException("NDEF record exceeds message length."))
            }

            val type = messageBytes.copyOfRange(offset, offset + typeLength)
            offset += typeLength + idLength
            val payload = messageBytes.copyOfRange(offset, offset + payloadLength)
            offset += payloadLength

            if ((header and TNF_MASK) == TNF_WELL_KNOWN && type.contentEquals(RTD_TEXT)) {
                val text = NdefTextCodec.decodePayload(payload)
                    ?: return Result.failure(IllegalArgumentException("NDEF text record payload is malformed."))
                texts += text
            }

            recordIndex++
            if ((header and FLAG_MESSAGE_END) != 0) {
                return if (offset == messageBytes.size) {
                    Result.success(texts)
                } else {
                    Result.failure(IllegalArgumentException("NDEF message has trailing bytes after the final record."))
                }
            }
        }

        return Result.failure(IllegalArgumentException("NDEF message ended before the final record."))
    }

    private fun readUint32(bytes: ByteArray, offset: Int): Long {
        return (bytes[offset].toUnsignedInt().toLong() shl 24) or
            (bytes[offset + 1].toUnsignedInt().toLong() shl 16) or
            (bytes[offset + 2].toUnsignedInt().toLong() shl 8) or
            bytes[offset + 3].toUnsignedInt().toLong()
    }
}

package com.shahriar.st25dv_nfc.nfc

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

object NdefTextCodec {
    private const val UTF16_STATUS_MASK = 0x80
    private const val LANGUAGE_CODE_LENGTH_MASK = 0x3F

    fun encodePayload(text: String, languageCode: String = "en"): ByteArray {
        val languageBytes = languageCode.toByteArray(StandardCharsets.US_ASCII)
        require(languageBytes.isNotEmpty()) { "Language code cannot be empty." }
        require(languageBytes.size <= LANGUAGE_CODE_LENGTH_MASK) {
            "Language code must be 63 bytes or fewer."
        }

        return byteArrayOf(languageBytes.size.toByte()) +
            languageBytes +
            text.toByteArray(StandardCharsets.UTF_8)
    }

    fun decodePayload(payload: ByteArray): String? {
        if (payload.isEmpty()) return null

        val status = payload.first().toInt() and 0xFF
        val languageCodeLength = status and LANGUAGE_CODE_LENGTH_MASK
        val textStart = 1 + languageCodeLength
        if (textStart > payload.size) return null

        val charset: Charset = if ((status and UTF16_STATUS_MASK) == 0) {
            StandardCharsets.UTF_8
        } else {
            StandardCharsets.UTF_16
        }

        return payload.copyOfRange(textStart, payload.size).toString(charset)
    }
}

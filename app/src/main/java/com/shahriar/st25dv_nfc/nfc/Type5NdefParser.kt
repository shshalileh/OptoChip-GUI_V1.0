package com.shahriar.st25dv_nfc.nfc

data class Type5NdefMessage(
    val messageBytes: ByteArray,
    val capacityBytes: Int?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Type5NdefMessage) return false
        return messageBytes.contentEquals(other.messageBytes) &&
            capacityBytes == other.capacityBytes
    }

    override fun hashCode(): Int {
        var result = messageBytes.contentHashCode()
        result = 31 * result + (capacityBytes ?: 0)
        return result
    }
}

data class Type5NdefLocation(
    val payloadOffset: Int,
    val payloadLength: Int,
    val requiredMemoryBytes: Int,
    val capacityBytes: Int?
)

object Type5NdefParser {
    private const val CC_MAGIC_E1 = 0xE1
    private const val CC_MAGIC_E2 = 0xE2
    private const val TLV_NULL = 0x00
    private const val TLV_NDEF = 0x03
    private const val TLV_TERMINATOR = 0xFE
    private const val SHORT_CC_LENGTH = 4
    private const val EXTENDED_CC_LENGTH = 8

    fun extractNdefMessage(memory: ByteArray): Result<Type5NdefMessage> {
        val location = locateNdefMessage(memory).getOrElse { return Result.failure(it) }
        if (location.requiredMemoryBytes > memory.size) {
            return Result.failure(IllegalArgumentException("NDEF TLV length exceeds available Type 5 memory."))
        }

        return Result.success(
            Type5NdefMessage(
                messageBytes = memory.copyOfRange(
                    location.payloadOffset,
                    location.payloadOffset + location.payloadLength
                ),
                capacityBytes = location.capacityBytes
            )
        )
    }

    fun locateNdefMessage(memory: ByteArray): Result<Type5NdefLocation> {
        if (memory.size < SHORT_CC_LENGTH) {
            return Result.failure(IllegalArgumentException("Type 5 memory is too short for a CC file."))
        }

        val magic = memory[0].toUnsignedInt()
        if (magic != CC_MAGIC_E1 && magic != CC_MAGIC_E2) {
            return Result.failure(IllegalArgumentException("Type 5 CC magic is not recognized."))
        }

        val cc = parseCapabilityContainer(memory)
        var index = cc.tlvOffset
        while (index < memory.size) {
            when (val tlvType = memory[index++].toUnsignedInt()) {
                TLV_NULL -> Unit
                TLV_TERMINATOR -> {
                    return Result.failure(IllegalArgumentException("No NDEF TLV was found before the terminator."))
                }
                TLV_NDEF -> {
                    val length = readTlvLength(memory, index).getOrElse { return Result.failure(it) }
                    index = length.nextOffset
                    return Result.success(
                        Type5NdefLocation(
                            payloadOffset = index,
                            payloadLength = length.value,
                            requiredMemoryBytes = index + length.value,
                            capacityBytes = cc.capacityBytes
                        )
                    )
                }
                else -> {
                    val length = readTlvLength(memory, index).getOrElse { return Result.failure(it) }
                    index = length.nextOffset + length.value
                    if (index > memory.size) {
                        return Result.failure(IllegalArgumentException("TLV 0x%02X exceeds available memory.".format(tlvType)))
                    }
                }
            }
        }

        return Result.failure(IllegalArgumentException("No NDEF TLV was found."))
    }

    fun capacityBytesFromCapabilityContainer(firstBytes: ByteArray): Int? {
        if (firstBytes.size < SHORT_CC_LENGTH) return null
        return parseCapabilityContainer(firstBytes).capacityBytes
    }

    private fun parseCapabilityContainer(memory: ByteArray): CapabilityContainer {
        val memorySizeCode = memory[2].toUnsignedInt()
        if (memorySizeCode != 0) {
            return CapabilityContainer(
                capacityBytes = memorySizeCode * 8,
                tlvOffset = SHORT_CC_LENGTH
            )
        }

        if (memory.size >= EXTENDED_CC_LENGTH) {
            val extendedSizeCode = (memory[6].toUnsignedInt() shl 8) or memory[7].toUnsignedInt()
            return CapabilityContainer(
                capacityBytes = extendedSizeCode.takeIf { it > 0 }?.let { it * 8 },
                tlvOffset = EXTENDED_CC_LENGTH
            )
        }

        return CapabilityContainer(capacityBytes = null, tlvOffset = SHORT_CC_LENGTH)
    }

    private fun readTlvLength(memory: ByteArray, offset: Int): Result<TlvLength> {
        if (offset >= memory.size) {
            return Result.failure(IllegalArgumentException("TLV length byte is missing."))
        }

        val first = memory[offset].toUnsignedInt()
        if (first != 0xFF) {
            return Result.success(TlvLength(value = first, nextOffset = offset + 1))
        }

        if (offset + 2 >= memory.size) {
            return Result.failure(IllegalArgumentException("Extended TLV length bytes are missing."))
        }

        return Result.success(
            TlvLength(
                value = (memory[offset + 1].toUnsignedInt() shl 8) or memory[offset + 2].toUnsignedInt(),
                nextOffset = offset + 3
            )
        )
    }

    private data class CapabilityContainer(
        val capacityBytes: Int?,
        val tlvOffset: Int
    )

    private data class TlvLength(
        val value: Int,
        val nextOffset: Int
    )
}

internal fun Byte.toUnsignedInt(): Int = toInt() and 0xFF

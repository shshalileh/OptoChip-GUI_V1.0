package com.shahriar.st25dv_nfc.nfc

import android.nfc.Tag
import android.nfc.tech.NfcV
import java.io.IOException
import kotlin.math.ceil

data class Type5RawNdefBlockRead(
    val textRecords: List<String>,
    val capacityBytes: Int?,
    val messageSizeBytes: Int,
    val blocksRead: Int,
    val usedFallback: Boolean
)

object Type5RawNdefReader {
    private const val DEFAULT_ST25DV04KC_CAPACITY_BYTES = 512
    private const val MAX_ST25DV04KC_BLOCKS = 128
    private const val INITIAL_HEADER_BYTES = 16
    private const val ISO15693_FLAG_HIGH_DATA_RATE = 0x02
    private const val ISO15693_CMD_READ_SINGLE_BLOCK = 0x20
    private const val ISO15693_RESPONSE_ERROR_MASK = 0x01

    fun readTextRecords(tag: Tag): NfcReadResult {
        val nfcV = NfcV.get(tag) ?: return NfcReadResult.Unsupported(tag.basicInfo())

        return try {
            nfcV.connect()
            val rawRead = readTextRecordsFromBlocks { blockNumber -> readSingleBlock(nfcV, blockNumber) }
                .getOrElse { throw IOException(it.message) }

            NfcReadResult.Success(
                NfcTextRead(
                    tagInfo = tag.basicInfo(
                        maxSizeBytes = rawRead.capacityBytes,
                        messageSizeBytes = rawRead.messageSizeBytes
                    ),
                    textRecords = rawRead.textRecords
                )
            )
        } catch (exception: Exception) {
            NfcReadResult.Error(tag.basicInfo(), exception.readableRawReadMessage())
        } finally {
            nfcV.closeQuietly()
        }
    }

    internal fun readTextRecordsFromBlocks(readBlock: (Int) -> ByteArray): Result<Type5RawNdefBlockRead> {
        val cache = linkedMapOf<Int, ByteArray>()
        val cachedReadBlock: (Int) -> ByteArray = { blockNumber ->
            cache.getOrPut(blockNumber) { readBlock(blockNumber) }
        }

        val optimized = readOptimized(cachedReadBlock)
        if (optimized.isSuccess) {
            return Result.success(
                optimized.getOrThrow().copy(
                    blocksRead = cache.size,
                    usedFallback = false
                )
            )
        }

        val fallback = readFullMemory(cachedReadBlock)
        return fallback.map {
            it.copy(
                blocksRead = cache.size,
                usedFallback = true
            )
        }
    }

    private fun readOptimized(readBlock: (Int) -> ByteArray): Result<Type5RawNdefBlockRead> {
        return runCatching {
            val firstBlock = readBlock(0).requireBlockData()
            val blockSize = firstBlock.size
            val headerBlockCount = blocksNeeded(INITIAL_HEADER_BYTES, blockSize)
            val headerMemory = readContiguousBlocks(headerBlockCount, blockSize, readBlock)
            val location = Type5NdefParser.locateNdefMessage(headerMemory).getOrThrow()
            val requiredBlockCount = blocksNeeded(location.requiredMemoryBytes, blockSize)
                .coerceAtMost(MAX_ST25DV04KC_BLOCKS)
            val memory = readContiguousBlocks(requiredBlockCount, blockSize, readBlock)
            if (location.requiredMemoryBytes > memory.size) {
                throw IOException("Optimized Type 5 read did not include the full NDEF message.")
            }

            decodeLocatedMessage(memory, location)
        }
    }

    private fun readFullMemory(readBlock: (Int) -> ByteArray): Result<Type5RawNdefBlockRead> {
        return runCatching {
            val firstBlock = readBlock(0).requireBlockData()
            val blockSize = firstBlock.size
            val capacityBytes = Type5NdefParser.capacityBytesFromCapabilityContainer(firstBlock)
                ?: DEFAULT_ST25DV04KC_CAPACITY_BYTES
            val blockCount = blocksNeeded(capacityBytes, blockSize)
                .coerceIn(1, MAX_ST25DV04KC_BLOCKS)
            val memory = readContiguousBlocks(blockCount, blockSize, readBlock)
            val ndef = Type5NdefParser.extractNdefMessage(memory).getOrThrow()
            decodeMessage(ndef)
        }
    }

    private fun readContiguousBlocks(
        blockCount: Int,
        blockSize: Int,
        readBlock: (Int) -> ByteArray
    ): ByteArray {
        require(blockCount in 1..MAX_ST25DV04KC_BLOCKS) { "Invalid Type 5 block count: $blockCount." }
        val memory = ByteArray(blockCount * blockSize)
        for (blockNumber in 0 until blockCount) {
            val blockBytes = readBlock(blockNumber).requireBlockData()
            blockBytes.copyInto(
                destination = memory,
                destinationOffset = blockNumber * blockSize,
                endIndex = minOf(blockBytes.size, blockSize)
            )
        }
        return memory
    }

    private fun decodeLocatedMessage(
        memory: ByteArray,
        location: Type5NdefLocation
    ): Type5RawNdefBlockRead {
        return decodeMessage(
            Type5NdefMessage(
                messageBytes = memory.copyOfRange(
                    location.payloadOffset,
                    location.payloadOffset + location.payloadLength
                ),
                capacityBytes = location.capacityBytes
            )
        )
    }

    private fun decodeMessage(ndef: Type5NdefMessage): Type5RawNdefBlockRead {
        val texts = RawNdefTextRecordParser.decodeTextRecords(ndef.messageBytes).getOrThrow()
        return Type5RawNdefBlockRead(
            textRecords = texts,
            capacityBytes = ndef.capacityBytes ?: DEFAULT_ST25DV04KC_CAPACITY_BYTES,
            messageSizeBytes = ndef.messageBytes.size,
            blocksRead = 0,
            usedFallback = false
        )
    }

    private fun blocksNeeded(byteCount: Int, blockSize: Int): Int {
        require(blockSize > 0) { "Type 5 block size must be positive." }
        return ceil(byteCount.coerceAtLeast(1) / blockSize.toDouble())
            .toInt()
            .coerceAtLeast(1)
    }

    private fun ByteArray.requireBlockData(): ByteArray {
        if (isEmpty()) {
            throw IOException("Type 5 block read returned no data.")
        }
        return this
    }

    private fun readSingleBlock(nfcV: NfcV, blockNumber: Int): ByteArray {
        require(blockNumber in 0..0xFF) { "ISO 15693 single block number out of range." }
        val response = nfcV.transceive(
            byteArrayOf(
                ISO15693_FLAG_HIGH_DATA_RATE.toByte(),
                ISO15693_CMD_READ_SINGLE_BLOCK.toByte(),
                blockNumber.toByte()
            )
        )
        if (response.isEmpty()) {
            throw IOException("ISO 15693 read returned an empty response.")
        }
        if ((response[0].toUnsignedInt() and ISO15693_RESPONSE_ERROR_MASK) != 0) {
            val code = response.getOrNull(1)?.toUnsignedInt()
            throw IOException("ISO 15693 read failed${code?.let { " with error 0x%02X".format(it) }.orEmpty()}.")
        }
        if (response.size == 1) {
            throw IOException("ISO 15693 read did not return block data.")
        }
        return response.copyOfRange(1, response.size)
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

    private fun Exception.readableRawReadMessage(): String {
        return when (this) {
            is IOException -> "Could not refresh the tag through ISO 15693. Keep the phone steady and try again."
            is IllegalStateException -> "The tag connection closed before the ISO 15693 read finished."
            else -> localizedMessage ?: "Unexpected ISO 15693 read error."
        }
    }

    private fun NfcV.closeQuietly() {
        try {
            close()
        } catch (_: IOException) {
        }
    }
}

package com.shahriar.st25dv_nfc.nfc.protocol

object NfcProtocolCodec {
    private const val NDEF_REPAIR_TEXT = "ERR01"
    private const val MAX_FRAME_LEN = 64
    private const val LEGACY_SCHEDULE_STATUS_LEN = 12
    private const val EXTENDED_SCHEDULE_STATUS_HEADER_LEN = 6
    private const val SCHEDULE_STATUS_FORMAT_WITH_TIMES = 0x01
    private const val SCHEDULE_STATUS_ENTRY_LEN = 7
    private const val SCHEDULE_SLOT_COUNT = 8

    fun encodeCommand(command: NfcProtocolCommand): String {
        val bytes = when (command) {
            is NfcProtocolCommand.SetChargerCurrent -> listOf(command.code, command.currentMa)
            is NfcProtocolCommand.SetLedCurrent -> listOf(command.code, command.ledId, command.currentMa)
            is NfcProtocolCommand.SetLedPulse -> listOf(
                command.code,
                command.ledId,
                command.frequencyHz,
                command.dutyPercent
            )
            is NfcProtocolCommand.SetLedFullSetup -> listOf(
                command.code,
                command.ledId,
                command.currentMa,
                command.frequencyHz,
                command.dutyPercent,
                command.durationSeconds
            )
            NfcProtocolCommand.ReadBatteryVoltage -> listOf(command.code)
            NfcProtocolCommand.ReadLedStatus -> listOf(command.code)
            NfcProtocolCommand.ReadMcuTime -> listOf(command.code)
            is NfcProtocolCommand.SetMcuTime -> listOf(
                command.code,
                decimalToBcd(command.month),
                decimalToBcd(command.day),
                decimalToBcd(command.hour),
                decimalToBcd(command.minute),
                decimalToBcd(command.second)
            )
            is NfcProtocolCommand.SetLedSession -> listOf(
                command.code,
                command.slot,
                command.ledId,
                decimalToBcd(command.month),
                decimalToBcd(command.day),
                decimalToBcd(command.hour),
                decimalToBcd(command.minute),
                decimalToBcd(command.second),
                command.currentMa,
                command.frequencyHz,
                command.dutyPercent,
                (command.durationValue shr 8) and 0xFF,
                command.durationValue and 0xFF,
                command.durationUnit.code
            )
            is NfcProtocolCommand.ClearSession -> listOf(command.code, command.slot)
            NfcProtocolCommand.ReadScheduleStatus -> listOf(command.code)
            is NfcProtocolCommand.StopActiveLed -> listOf(command.code, command.ledId)
            NfcProtocolCommand.ClearAllSessions -> listOf(command.code)
        }

        bytes.forEach { require(it in 0..0xFF) { "Protocol byte out of range: $it" } }
        return bytes.joinToString(separator = "") { "%02X".format(it) }
    }

    fun decodeResponse(text: String): NfcProtocolResponse {
        val trimmedText = text.trim()
        if (trimmedText == NDEF_REPAIR_TEXT) {
            return NfcProtocolResponse.NdefRepairRequired(trimmedText)
        }

        val parsed = parseHexText(text)
        if (parsed.isFailure) {
            return NfcProtocolResponse.Malformed(
                reason = parsed.exceptionOrNull()?.message ?: "invalid hex text",
                raw = text
            )
        }

        val bytes = parsed.getOrThrow()
        val raw = bytesToHex(bytes)
        if (bytes.isEmpty()) {
            return NfcProtocolResponse.Malformed("Response is empty.", text)
        }

        val code = bytes[0]
        val payload = bytes.drop(1)
        return when (code) {
            0x90 -> decodeBattery(payload, raw)
            0x91 -> decodeLedStatus(payload, raw)
            0xA0 -> decodeRtcTime(payload, raw)
            0xB0 -> decodeScheduleStatus(payload, raw)
            0xF0 -> if (payload.isEmpty()) {
                NfcProtocolResponse.Ack(raw)
            } else {
                NfcProtocolResponse.Malformed("ACK response must not include payload bytes.", raw)
            }
            0xF1 -> if (payload.size == 1) {
                NfcProtocolResponse.Error(payload[0], raw)
            } else {
                NfcProtocolResponse.Malformed("Error response must include exactly one error byte.", raw)
            }
            else -> NfcProtocolResponse.Unknown(code, payload, raw)
        }
    }

    fun parseHexText(text: String): Result<List<Int>> {
        val bytes = mutableListOf<Int>()
        var highNibble: Int? = null

        text.forEach { char ->
            if (char == ' ' || char == '\r' || char == '\n' || char == '\t' || char == '-' || char == ':') {
                return@forEach
            }

            val nibble = char.digitToIntOrNull(16)
                ?: return Result.failure(IllegalArgumentException("Invalid hex character '$char'."))

            if (highNibble == null) {
                highNibble = nibble
            } else {
                if (bytes.size >= MAX_FRAME_LEN + 1) {
                    return Result.failure(IllegalArgumentException("Protocol frame is longer than ${MAX_FRAME_LEN + 1} bytes."))
                }
                bytes += (highNibble!! shl 4) or nibble
                highNibble = null
            }
        }

        if (highNibble != null) {
            return Result.failure(IllegalArgumentException("Odd number of hex digits."))
        }
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("No protocol bytes found."))
        }

        return Result.success(bytes)
    }

    fun decimalToBcd(value: Int): Int {
        require(value in 0..99) { "BCD value must be between 0 and 99." }
        return ((value / 10) shl 4) or (value % 10)
    }

    fun bcdToDecimal(value: Int): Int? {
        val high = (value shr 4) and 0x0F
        val low = value and 0x0F
        if (high > 9 || low > 9) return null
        return high * 10 + low
    }

    fun bytesToHex(bytes: List<Int>, separator: String = ""): String {
        return bytes.joinToString(separator = separator) { "%02X".format(it and 0xFF) }
    }

    private fun decodeBattery(payload: List<Int>, raw: String): NfcProtocolResponse {
        if (payload.size != 2) {
            return NfcProtocolResponse.Malformed("Battery response must include two voltage bytes.", raw)
        }
        return NfcProtocolResponse.BatteryVoltage((payload[0] shl 8) or payload[1], raw)
    }

    private fun decodeLedStatus(payload: List<Int>, raw: String): NfcProtocolResponse {
        if (payload.size != 4) {
            return NfcProtocolResponse.Malformed("LED status response must include four bytes.", raw)
        }
        return NfcProtocolResponse.LedStatus(
            led0CurrentCode = payload[0],
            led0Enabled = payload[1] != 0,
            led1CurrentCode = payload[2],
            led1Enabled = payload[3] != 0,
            raw = raw
        )
    }

    private fun decodeRtcTime(payload: List<Int>, raw: String): NfcProtocolResponse {
        if (payload.size != 5) {
            return NfcProtocolResponse.Malformed("RTC time response must include MM DD HH MIN SS.", raw)
        }
        val values = payload.map { bcdToDecimal(it) }
        if (values.any { it == null }) {
            return NfcProtocolResponse.Malformed("RTC time includes invalid BCD bytes.", raw)
        }

        return NfcProtocolResponse.RtcTime(
            month = values[0]!!,
            day = values[1]!!,
            hour = values[2]!!,
            minute = values[3]!!,
            second = values[4]!!,
            raw = raw
        )
    }

    private fun decodeScheduleStatus(payload: List<Int>, raw: String): NfcProtocolResponse {
        if (payload.size == LEGACY_SCHEDULE_STATUS_LEN) {
            return NfcProtocolResponse.ScheduleStatus(
                activeMask = payload[0],
                nextValid = payload[1] != 0,
                nextSlot = payload[2],
                tableValid = payload[3] != 0,
                slotStates = payload.drop(4).map(SessionState::fromCode),
                scheduledSessions = emptyList(),
                raw = raw
            )
        }

        if (payload.size < EXTENDED_SCHEDULE_STATUS_HEADER_LEN) {
            return NfcProtocolResponse.Malformed("Schedule status response is too short.", raw)
        }

        val format = payload[4]
        if (format != SCHEDULE_STATUS_FORMAT_WITH_TIMES) {
            return NfcProtocolResponse.Malformed("Schedule status format 0x%02X is not supported.".format(format), raw)
        }

        val entryCount = payload[5]
        if (entryCount !in 0..SCHEDULE_SLOT_COUNT) {
            return NfcProtocolResponse.Malformed("Schedule status entry count must be between 0 and 8.", raw)
        }

        val expectedPayloadSize = EXTENDED_SCHEDULE_STATUS_HEADER_LEN + (entryCount * SCHEDULE_STATUS_ENTRY_LEN)
        if (payload.size != expectedPayloadSize) {
            return NfcProtocolResponse.Malformed(
                "Schedule status with times must include $expectedPayloadSize payload bytes.",
                raw
            )
        }

        val slotStates = MutableList(SCHEDULE_SLOT_COUNT) { SessionState.Empty }
        val scheduledSessions = mutableListOf<ScheduledSession>()
        var offset = EXTENDED_SCHEDULE_STATUS_HEADER_LEN
        repeat(entryCount) {
            val slot = payload[offset]
            val state = SessionState.fromCode(payload[offset + 1])
            if (slot !in 0 until SCHEDULE_SLOT_COUNT) {
                return NfcProtocolResponse.Malformed("Schedule status includes invalid slot ${byteText(slot)}.", raw)
            }

            val month = bcdToDecimal(payload[offset + 2])
            val day = bcdToDecimal(payload[offset + 3])
            val hour = bcdToDecimal(payload[offset + 4])
            val minute = bcdToDecimal(payload[offset + 5])
            val second = bcdToDecimal(payload[offset + 6])
            if (month == null || day == null || hour == null || minute == null || second == null) {
                return NfcProtocolResponse.Malformed("Schedule status includes invalid BCD date/time bytes.", raw)
            }
            if (!isValidDateTime(month, day, hour, minute, second)) {
                return NfcProtocolResponse.Malformed("Schedule status includes out-of-range date/time values.", raw)
            }

            slotStates[slot] = state
            scheduledSessions += ScheduledSession(
                slot = slot,
                state = state,
                month = month,
                day = day,
                hour = hour,
                minute = minute,
                second = second
            )
            offset += SCHEDULE_STATUS_ENTRY_LEN
        }

        return NfcProtocolResponse.ScheduleStatus(
            activeMask = payload[0],
            nextValid = payload[1] != 0,
            nextSlot = payload[2],
            tableValid = payload[3] != 0,
            slotStates = slotStates,
            scheduledSessions = scheduledSessions,
            raw = raw
        )
    }

    private fun isValidDateTime(month: Int, day: Int, hour: Int, minute: Int, second: Int): Boolean {
        if (month !in 1..12 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return false
        }
        return day in 1..daysInMonth(month)
    }

    private fun daysInMonth(month: Int): Int {
        return when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> 28
            else -> 31
        }
    }

    private fun byteText(value: Int): String = "0x%02X".format(value and 0xFF)
}

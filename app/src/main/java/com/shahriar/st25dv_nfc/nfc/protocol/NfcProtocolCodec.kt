package com.shahriar.st25dv_nfc.nfc.protocol

object NfcProtocolCodec {
    private const val MAX_FRAME_LEN = 32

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
        if (payload.size != 12) {
            return NfcProtocolResponse.Malformed("Schedule status response must include 12 payload bytes.", raw)
        }
        return NfcProtocolResponse.ScheduleStatus(
            activeMask = payload[0],
            nextValid = payload[1] != 0,
            nextSlot = payload[2],
            tableValid = payload[3] != 0,
            slotStates = payload.drop(4).map(SessionState::fromCode),
            raw = raw
        )
    }
}

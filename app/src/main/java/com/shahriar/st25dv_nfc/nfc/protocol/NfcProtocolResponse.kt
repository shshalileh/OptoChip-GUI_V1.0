package com.shahriar.st25dv_nfc.nfc.protocol

sealed class NfcProtocolResponse(
    val code: Int?,
    val rawHex: String,
    val title: String
) {
    data class BatteryVoltage(val millivolts: Int, val raw: String) :
        NfcProtocolResponse(0x90, raw, "Battery voltage")

    data class LedStatus(
        val led0CurrentCode: Int,
        val led0Enabled: Boolean,
        val led1CurrentCode: Int,
        val led1Enabled: Boolean,
        val raw: String
    ) : NfcProtocolResponse(0x91, raw, "LED status")

    data class RtcTime(
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int,
        val raw: String
    ) : NfcProtocolResponse(0xA0, raw, "MCU RTC time")

    data class ScheduleStatus(
        val activeMask: Int,
        val nextValid: Boolean,
        val nextSlot: Int,
        val tableValid: Boolean,
        val slotStates: List<SessionState>,
        val raw: String
    ) : NfcProtocolResponse(0xB0, raw, "Schedule status")

    data class Ack(val raw: String) :
        NfcProtocolResponse(0xF0, raw, "Command succeeded")

    data class Error(val errorCode: Int, val raw: String) :
        NfcProtocolResponse(0xF1, raw, "Command failed")

    data class Unknown(val responseCode: Int, val payload: List<Int>, val raw: String) :
        NfcProtocolResponse(responseCode, raw, "Unknown response")

    data class Malformed(val reason: String, val raw: String) :
        NfcProtocolResponse(null, raw, "Malformed protocol text")

    fun details(): List<Pair<String, String>> = when (this) {
        is BatteryVoltage -> listOf("Voltage" to "$millivolts mV")
        is LedStatus -> listOf(
            "LED0 current code" to byteText(led0CurrentCode),
            "LED0 enabled" to led0Enabled.yesNo(),
            "LED1 current code" to byteText(led1CurrentCode),
            "LED1 enabled" to led1Enabled.yesNo()
        )
        is RtcTime -> listOf("RTC time" to "%02d/%02d %02d:%02d:%02d".format(month, day, hour, minute, second))
        is ScheduleStatus -> buildList {
            add("Active LEDs" to activeLedText(activeMask))
            add("Table valid" to tableValid.yesNo())
            add("Next slot" to if (nextValid) nextSlot.toString() else "None")
            slotStates.forEachIndexed { index, state ->
                add("Slot $index" to state.label)
            }
        }
        is Ack -> listOf("Result" to "Command succeeded")
        is Error -> listOf(
            "Reason" to errorMeaning(errorCode)
        )
        is Unknown -> listOf(
            "Response code" to byteText(responseCode),
            "Payload bytes" to payload.joinToString(" ") { byteText(it) }
        )
        is Malformed -> listOf("Reason" to reason)
    }

    fun summary(): String = when (this) {
        is BatteryVoltage -> "Battery voltage is $millivolts mV."
        is LedStatus -> "LED0 is ${led0Enabled.enabledText()} and LED1 is ${led1Enabled.enabledText()}."
        is RtcTime -> "MCU RTC time is %02d/%02d %02d:%02d:%02d.".format(month, day, hour, minute, second)
        is ScheduleStatus -> {
            val next = if (nextValid) "next slot $nextSlot" else "no next slot"
            "Scheduler table is ${tableValid.validText()}, $next, active LEDs: ${activeLedText(activeMask)}."
        }
        is Ack -> "Command succeeded."
        is Error -> "Command failed: ${errorMeaning(errorCode)}."
        is Unknown -> "Response code ${byteText(responseCode)} is not in the Android protocol table."
        is Malformed -> "This NDEF text is not a valid protocol response."
    }

    companion object {
        fun byteText(value: Int): String = "0x%02X".format(value and 0xFF)

        fun errorMeaning(errorCode: Int): String = when (errorCode and 0xFF) {
            0x01 -> "parse error"
            0x02 -> "validation or command execution error"
            0x03 -> "unknown command"
            0x04 -> "immediate LED setup failed"
            0x10 -> "battery read failed"
            0x20 -> "RTC read/write failed"
            0x21 -> "RTC set failed"
            0x30 -> "schedule session failed"
            0x31 -> "clear session failed"
            0x32 -> "schedule status read failed"
            0x33 -> "stop active LED failed"
            0x34 -> "clear all sessions failed"
            else -> "firmware error ${byteText(errorCode)}"
        }

        private fun activeLedText(mask: Int): String {
            val active = (0..2).filter { led -> (mask and (1 shl led)) != 0 }
            return if (active.isEmpty()) "none" else active.joinToString { "LED$it" }
        }

        private fun Boolean.yesNo(): String = if (this) "Yes" else "No"
        private fun Boolean.enabledText(): String = if (this) "enabled" else "disabled"
        private fun Boolean.validText(): String = if (this) "valid" else "not valid"
    }
}

enum class SessionState(val code: Int, val label: String) {
    Empty(0x00, "Empty"),
    Scheduled(0x01, "Scheduled"),
    Running(0x02, "Running"),
    Completed(0x03, "Completed"),
    Cancelled(0x04, "Cancelled"),
    Error(0x05, "Error"),
    Unknown(-1, "Unknown");

    companion object {
        fun fromCode(code: Int): SessionState {
            return entries.firstOrNull { it.code == code } ?: Unknown
        }
    }
}

package com.shahriar.st25dv_nfc.nfc.protocol

object NfcProtocolInputMapper {
    const val DISPLAY_LED_MIN = 1
    const val DISPLAY_LED_MAX = 2
    const val PAYLOAD_LED_MIN = 0
    const val PAYLOAD_LED_MAX = 1

    fun displayLedToPayload(displayLed: Int): Int {
        require(displayLed in DISPLAY_LED_MIN..DISPLAY_LED_MAX) { "LED must be between 1 and 2." }
        return displayLed - 1
    }

    fun payloadLedToDisplay(payloadLed: Int): Int {
        require(payloadLed in PAYLOAD_LED_MIN..PAYLOAD_LED_MAX) { "LED payload must be between 0 and 1." }
        return payloadLed + 1
    }

    fun displaySlotToPayload(displaySlot: Int): Int {
        require(displaySlot in 1..8) { "Slot must be between 1 and 8." }
        return displaySlot - 1
    }

    fun payloadSlotToDisplay(payloadSlot: Int): Int {
        require(payloadSlot in 0..7) { "Slot payload must be between 0 and 7." }
        return payloadSlot + 1
    }

    fun mmSsToSeconds(minutes: Int, seconds: Int): Int {
        require(minutes in 0..1440) { "Minutes must be between 0 and 1440." }
        require(seconds in 0..59) { "Seconds must be between 0 and 59." }
        val totalSeconds = minutes * 60 + seconds
        require(totalSeconds in 1..65535) { "Duration must be between 00:01 and 1092:15." }
        return totalSeconds
    }
}

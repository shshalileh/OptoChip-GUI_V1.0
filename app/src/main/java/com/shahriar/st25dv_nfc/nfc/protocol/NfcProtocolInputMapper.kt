package com.shahriar.st25dv_nfc.nfc.protocol

object NfcProtocolInputMapper {
    fun displayLedToPayload(displayLed: Int): Int {
        require(displayLed in 1..3) { "LED must be between 1 and 3." }
        return displayLed - 1
    }

    fun payloadLedToDisplay(payloadLed: Int): Int {
        require(payloadLed in 0..2) { "LED payload must be between 0 and 2." }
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

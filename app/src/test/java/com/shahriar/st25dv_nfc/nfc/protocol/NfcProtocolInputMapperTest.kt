package com.shahriar.st25dv_nfc.nfc.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NfcProtocolInputMapperTest {
    @Test
    fun displayLedToPayload_mapsHumanLedNumbersToFirmwarePayload() {
        assertEquals(0, NfcProtocolInputMapper.displayLedToPayload(1))
        assertEquals(1, NfcProtocolInputMapper.displayLedToPayload(2))

        assertThrows(IllegalArgumentException::class.java) {
            NfcProtocolInputMapper.displayLedToPayload(3)
        }
    }

    @Test
    fun payloadLedToDisplay_mapsFirmwareLedNumbersToHumanLedNumbers() {
        assertEquals(1, NfcProtocolInputMapper.payloadLedToDisplay(0))
        assertEquals(2, NfcProtocolInputMapper.payloadLedToDisplay(1))

        assertThrows(IllegalArgumentException::class.java) {
            NfcProtocolInputMapper.payloadLedToDisplay(2)
        }
    }

    @Test
    fun displaySlotToPayload_mapsHumanSlotNumbersToFirmwarePayload() {
        assertEquals(0, NfcProtocolInputMapper.displaySlotToPayload(1))
        assertEquals(4, NfcProtocolInputMapper.displaySlotToPayload(5))
        assertEquals(7, NfcProtocolInputMapper.displaySlotToPayload(8))
    }

    @Test
    fun mmSsToSeconds_convertsDurationAndRejectsInvalidValues() {
        assertEquals(1, NfcProtocolInputMapper.mmSsToSeconds(0, 1))
        assertEquals(900, NfcProtocolInputMapper.mmSsToSeconds(15, 0))
        assertEquals(65535, NfcProtocolInputMapper.mmSsToSeconds(1092, 15))

        assertThrows(IllegalArgumentException::class.java) {
            NfcProtocolInputMapper.mmSsToSeconds(0, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NfcProtocolInputMapper.mmSsToSeconds(1, 60)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NfcProtocolInputMapper.mmSsToSeconds(1092, 16)
        }
    }
}

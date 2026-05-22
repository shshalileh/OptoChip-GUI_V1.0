package com.shahriar.st25dv_nfc.nfc.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NfcProtocolCodecTest {
    @Test
    fun visibleActions_useFriendlyLabelsForRequestedCommandSubset() {
        assertEquals(
            listOf(
                "Set charger current",
                "Read battery voltage",
                "Read MCU RTC time",
                "Set MCU RTC time",
                "Schedule LED session",
                "Clear one session",
                "Read schedule status",
                "Stop active LED",
                "Clear all sessions",
                "Set immediate LED stimulation"
            ),
            ProtocolAction.visibleActions.map { it.label }
        )
        assertTrue(ProtocolAction.visibleActions.none { it.label.contains(Regex("0x[0-9A-Fa-f]{2}")) })
    }

    @Test
    fun encodeCommand_encodesEveryFirmwareCommand() {
        val cases = listOf(
            NfcProtocolCommand.SetChargerCurrent(20) to "0114",
            NfcProtocolCommand.SetChargerCurrent(5) to "0105",
            NfcProtocolCommand.SetChargerCurrent(100) to "0164",
            NfcProtocolCommand.SetLedCurrent(1, 20) to "020114",
            NfcProtocolCommand.SetLedPulse(1, 50, 30) to "0301321E",
            NfcProtocolCommand.SetLedFullSetup(0, 20, 20, 10, 15) to "040014140A0F",
            NfcProtocolCommand.ReadBatteryVoltage to "10",
            NfcProtocolCommand.ReadLedStatus to "11",
            NfcProtocolCommand.ReadMcuTime to "20",
            NfcProtocolCommand.SetMcuTime(8, 4, 11, 0, 0) to "210804110000",
            NfcProtocolCommand.SetLedSession(
                slot = 0,
                ledId = 0,
                month = 8,
                day = 4,
                hour = 11,
                minute = 0,
                second = 0,
                currentMa = 20,
                frequencyHz = 20,
                dutyPercent = 10,
                durationValue = 15,
                durationUnit = DurationUnit.Minutes
            ) to "300000080411000014140A000F01",
            NfcProtocolCommand.SetLedSession(
                slot = NfcProtocolInputMapper.displaySlotToPayload(1),
                ledId = NfcProtocolInputMapper.displayLedToPayload(1),
                month = 8,
                day = 4,
                hour = 11,
                minute = 0,
                second = 0,
                currentMa = 20,
                frequencyHz = 20,
                dutyPercent = 10,
                durationValue = NfcProtocolInputMapper.mmSsToSeconds(15, 0),
                durationUnit = DurationUnit.Seconds
            ) to "300000080411000014140A038400",
            NfcProtocolCommand.ClearSession(5) to "3105",
            NfcProtocolCommand.ReadScheduleStatus to "32",
            NfcProtocolCommand.StopActiveLed(1) to "3301",
            NfcProtocolCommand.ClearAllSessions to "34"
        )

        cases.forEach { (command, expectedHex) ->
            assertEquals(expectedHex, NfcProtocolCodec.encodeCommand(command))
        }
    }

    @Test
    fun bcdConversion_roundTripsValidValuesAndRejectsInvalidBcd() {
        assertEquals(0x08, NfcProtocolCodec.decimalToBcd(8))
        assertEquals(0x59, NfcProtocolCodec.decimalToBcd(59))
        assertEquals(8, NfcProtocolCodec.bcdToDecimal(0x08))
        assertEquals(59, NfcProtocolCodec.bcdToDecimal(0x59))
        assertNull(NfcProtocolCodec.bcdToDecimal(0x7A))
    }

    @Test
    fun decodeResponse_decodesAckAndError() {
        val ack = NfcProtocolCodec.decodeResponse("F0")
        val error = NfcProtocolCodec.decodeResponse("F1 20")

        assertTrue(ack is NfcProtocolResponse.Ack)
        assertTrue(error is NfcProtocolResponse.Error)
        assertEquals("RTC read/write failed", NfcProtocolResponse.errorMeaning((error as NfcProtocolResponse.Error).errorCode))
    }

    @Test
    fun decodeResponse_decodesFirmwareNdefRepairText() {
        val repair = NfcProtocolCodec.decodeResponse("ERR01")

        assertTrue(repair is NfcProtocolResponse.NdefRepairRequired)
        assertEquals("The firmware repaired malformed NDEF data. Retry the command.", repair.summary())
        assertEquals("ERR01", repair.rawHex)
    }

    @Test
    fun decodeResponse_decodesBatteryLedAndRtcResponses() {
        val battery = NfcProtocolCodec.decodeResponse("90 0E-EC")
        val led = NfcProtocolCodec.decodeResponse("9164013200")
        val rtc = NfcProtocolCodec.decodeResponse("A0:08:04:11:00:00")

        assertTrue(battery is NfcProtocolResponse.BatteryVoltage)
        assertEquals(3820, (battery as NfcProtocolResponse.BatteryVoltage).millivolts)

        assertTrue(led is NfcProtocolResponse.LedStatus)
        led as NfcProtocolResponse.LedStatus
        assertEquals(0x64, led.led0CurrentCode)
        assertEquals(true, led.led0Enabled)
        assertEquals(0x32, led.led1CurrentCode)
        assertEquals(false, led.led1Enabled)

        assertTrue(rtc is NfcProtocolResponse.RtcTime)
        rtc as NfcProtocolResponse.RtcTime
        assertEquals(8, rtc.month)
        assertEquals(4, rtc.day)
        assertEquals(11, rtc.hour)
        assertEquals(0, rtc.minute)
        assertEquals(0, rtc.second)
    }

    @Test
    fun decodeResponse_decodesScheduleStatusAndStateLabels() {
        val response = NfcProtocolCodec.decodeResponse("B0030102010001020304050900")

        assertTrue(response is NfcProtocolResponse.ScheduleStatus)
        response as NfcProtocolResponse.ScheduleStatus
        assertEquals(0x03, response.activeMask)
        assertEquals(true, response.nextValid)
        assertEquals(2, response.nextSlot)
        assertEquals(true, response.tableValid)
        assertEquals(
            listOf(
                SessionState.Empty,
                SessionState.Scheduled,
                SessionState.Running,
                SessionState.Completed,
                SessionState.Cancelled,
                SessionState.Error,
                SessionState.Unknown,
                SessionState.Empty
            ),
            response.slotStates
        )
        assertEquals(emptyList<ScheduledSession>(), response.scheduledSessions)
        assertTrue(response.details().contains("Slot 1" to "Empty"))
        assertTrue(response.details().contains("Slot 8" to "Empty"))
    }

    @Test
    fun decodeResponse_decodesExtendedScheduleStatusWithScheduledTimes() {
        val response = NfcProtocolCodec.decodeResponse(
            "B0 03 01 02 01 01 02 00 01 08 04 11 00 00 04 05 12 31 23 59 58"
        )

        assertTrue(response is NfcProtocolResponse.ScheduleStatus)
        response as NfcProtocolResponse.ScheduleStatus
        assertEquals(0x03, response.activeMask)
        assertEquals(true, response.nextValid)
        assertEquals(2, response.nextSlot)
        assertEquals(true, response.tableValid)
        assertEquals(SessionState.Scheduled, response.slotStates[0])
        assertEquals(SessionState.Empty, response.slotStates[1])
        assertEquals(SessionState.Error, response.slotStates[4])
        assertEquals(
            listOf(
                ScheduledSession(
                    slot = 0,
                    state = SessionState.Scheduled,
                    month = 8,
                    day = 4,
                    hour = 11,
                    minute = 0,
                    second = 0
                ),
                ScheduledSession(
                    slot = 4,
                    state = SessionState.Error,
                    month = 12,
                    day = 31,
                    hour = 23,
                    minute = 59,
                    second = 58
                )
            ),
            response.scheduledSessions
        )
        assertTrue(response.details().contains("Slot 1" to "Scheduled at 08/04 11:00:00"))
        assertTrue(response.details().contains("Slot 5" to "Error at 12/31 23:59:58"))
    }

    @Test
    fun decodeResponse_reportsMalformedAndUnknownResponses() {
        assertTrue(NfcProtocolCodec.decodeResponse("A008041A0000") is NfcProtocolResponse.Malformed)
        assertTrue(NfcProtocolCodec.decodeResponse("ZZ") is NfcProtocolResponse.Malformed)
        assertTrue(NfcProtocolCodec.decodeResponse("A") is NfcProtocolResponse.Malformed)
        assertTrue(NfcProtocolCodec.decodeResponse("B000000001010100017A04110000") is NfcProtocolResponse.Malformed)
        assertTrue(NfcProtocolCodec.decodeResponse("B000000001010108010804110000") is NfcProtocolResponse.Malformed)
        assertTrue(NfcProtocolCodec.decodeResponse("EF0102") is NfcProtocolResponse.Unknown)
    }
}

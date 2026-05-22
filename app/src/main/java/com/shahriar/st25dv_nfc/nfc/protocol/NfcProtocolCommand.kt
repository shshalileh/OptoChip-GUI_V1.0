package com.shahriar.st25dv_nfc.nfc.protocol

sealed class NfcProtocolCommand(
    val code: Int,
    val title: String,
    val category: CommandCategory
) {
    data class SetChargerCurrent(val currentMa: Int) :
        NfcProtocolCommand(0x01, "Set charger current", CommandCategory.Charger)

    data class SetLedCurrent(val ledId: Int, val currentMa: Int) :
        NfcProtocolCommand(0x02, "Set LED current", CommandCategory.Led)

    data class SetLedPulse(val ledId: Int, val frequencyHz: Int, val dutyPercent: Int) :
        NfcProtocolCommand(0x03, "Set LED pulse", CommandCategory.Led)

    data class SetLedFullSetup(
        val ledId: Int,
        val currentMa: Int,
        val frequencyHz: Int,
        val dutyPercent: Int,
        val durationSeconds: Int
    ) : NfcProtocolCommand(0x04, "Set immediate LED stimulation", CommandCategory.Led)

    object ReadBatteryVoltage :
        NfcProtocolCommand(0x10, "Read battery voltage", CommandCategory.Status)

    object ReadLedStatus :
        NfcProtocolCommand(0x11, "Read LED status", CommandCategory.Status)

    object ReadMcuTime :
        NfcProtocolCommand(0x20, "Read MCU RTC time", CommandCategory.Rtc)

    data class SetMcuTime(
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int
    ) : NfcProtocolCommand(0x21, "Set MCU RTC time", CommandCategory.Rtc)

    data class SetLedSession(
        val slot: Int,
        val ledId: Int,
        val month: Int,
        val day: Int,
        val hour: Int,
        val minute: Int,
        val second: Int,
        val currentMa: Int,
        val frequencyHz: Int,
        val dutyPercent: Int,
        val durationValue: Int,
        val durationUnit: DurationUnit
    ) : NfcProtocolCommand(0x30, "Schedule LED session", CommandCategory.Scheduler)

    data class ClearSession(val slot: Int) :
        NfcProtocolCommand(0x31, "Clear one session", CommandCategory.Scheduler)

    object ReadScheduleStatus :
        NfcProtocolCommand(0x32, "Read schedule status", CommandCategory.Scheduler)

    data class StopActiveLed(val ledId: Int) :
        NfcProtocolCommand(0x33, "Stop active LED", CommandCategory.Scheduler)

    object ClearAllSessions :
        NfcProtocolCommand(0x34, "Clear all sessions", CommandCategory.Scheduler)

    fun summary(): String = when (this) {
        is SetChargerCurrent -> "Set charger current to $currentMa mA"
        is SetLedCurrent -> "Set ${displayLedText(ledId)} current to $currentMa mA"
        is SetLedPulse -> "Configure ${displayLedText(ledId)} pulse at $frequencyHz Hz, $dutyPercent% duty"
        is SetLedFullSetup -> "Start ${displayLedText(ledId)} at $currentMa mA, $frequencyHz Hz, $dutyPercent% duty for $durationSeconds s"
        ReadBatteryVoltage -> "Read battery voltage"
        ReadLedStatus -> "Read LED status"
        ReadMcuTime -> "Read MCU RTC time"
        is SetMcuTime -> "Set MCU RTC time to ${formatDateTime(month, day, hour, minute, second)}"
        is SetLedSession -> {
            val unit = if (durationUnit == DurationUnit.Minutes) "min" else "s"
            "Schedule slot ${slot + 1}: ${displayLedText(ledId)} at ${formatDateTime(month, day, hour, minute, second)}, " +
                "$currentMa mA, $frequencyHz Hz, $dutyPercent%, $durationValue $unit"
        }
        is ClearSession -> "Clear schedule slot ${slot + 1}"
        ReadScheduleStatus -> "Read schedule status"
        is StopActiveLed -> "Stop active ${displayLedText(ledId)}"
        ClearAllSessions -> "Clear all scheduled sessions"
    }

    companion object {
        private fun displayLedText(payloadLed: Int): String {
            return "LED ${NfcProtocolInputMapper.payloadLedToDisplay(payloadLed)}"
        }

        private fun formatDateTime(month: Int, day: Int, hour: Int, minute: Int, second: Int): String {
            return "%02d/%02d %02d:%02d:%02d".format(month, day, hour, minute, second)
        }
    }
}

enum class CommandCategory(val label: String) {
    Status("Status"),
    Rtc("RTC"),
    Scheduler("Scheduler"),
    Led("LED"),
    Charger("Charger")
}

enum class DurationUnit(val code: Int, val label: String) {
    Seconds(0x00, "seconds"),
    Minutes(0x01, "minutes")
}

enum class ProtocolAction(
    val label: String,
    val category: CommandCategory,
    val description: String
) {
    ReadBatteryVoltage("Read battery voltage", CommandCategory.Status, "Ask the MCU to report VBAT in millivolts."),
    ReadLedStatus("Read LED status", CommandCategory.Status, "Ask the MCU to report LED0 and LED1 current/enabled state."),
    ReadMcuTime("Read MCU RTC time", CommandCategory.Rtc, "Ask the MCU to report its RTC month, day, and time."),
    SetMcuTime("Set MCU RTC time", CommandCategory.Rtc, "Write a new BCD RTC value from friendly date/time fields."),
    ReadScheduleStatus("Read schedule status", CommandCategory.Scheduler, "Read active LEDs, next slot, table flag, and slot states."),
    SetLedSession("Schedule LED session", CommandCategory.Scheduler, "Program one stimulation session into a scheduler slot."),
    ClearSession("Clear one session", CommandCategory.Scheduler, "Clear a single scheduler slot."),
    StopActiveLed("Stop active LED", CommandCategory.Scheduler, "Stop an LED currently running under the scheduler."),
    ClearAllSessions("Clear all sessions", CommandCategory.Scheduler, "Clear the whole scheduler table."),
    SetLedCurrent("Set LED current", CommandCategory.Led, "Set one LP5817 output current in milliamps."),
    SetLedPulse("Set LED pulse", CommandCategory.Led, "Send the reserved LED pulse command."),
    SetLedFullSetup("Set immediate LED stimulation", CommandCategory.Led, "Start an immediate session using current RTC time."),
    SetChargerCurrent("Set charger current", CommandCategory.Charger, "Set the BQ25155 fast-charge current.");

    companion object {
        val visibleActions: List<ProtocolAction> = listOf(
            SetChargerCurrent,
            ReadBatteryVoltage,
            ReadMcuTime,
            SetMcuTime,
            SetLedSession,
            ClearSession,
            ReadScheduleStatus,
            StopActiveLed,
            ClearAllSessions,
            SetLedFullSetup
        )
    }
}

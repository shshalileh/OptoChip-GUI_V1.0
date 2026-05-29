# OptoChip-GUI_V1.0

OptoChip-GUI_V1.0 is the Android smartphone companion app for the OptoChip V2.1 firmware. OptoChip is a wireless, implantable optoelectronic neurostimulator, and this app provides the phone-side interface for sending NFC commands, reading firmware responses, and translating the hexadecimal command protocol into a usable graphical workflow.

The app is designed for an NFC-capable Android phone communicating with the OptoChip dynamic NFC tag. It writes command text records, waits for the firmware response, parses the returned hex data, and displays the result in a user-friendly dashboard.

## Features

- Write OptoChip NFC commands from guided controls instead of manually typing hex strings.
- Read and decode firmware responses from the NFC tag.
- Parse battery voltage, MCU RTC time, scheduler status, ACK, error, and NDEF repair responses.
- Configure charger current for the OptoChip power-management circuit.
- Program immediate optical stimulation sessions.
- Schedule stimulation sessions by slot, LED channel, date/time, current, frequency, duty cycle, and duration.
- Clear one schedule slot, clear all schedule slots, stop an active LED, and read scheduler state.
- Show command summaries, raw command hex, raw response text, and diagnostics for debugging.

## Project Details

- Platform: Android
- Language/UI stack: Kotlin with Jetpack Compose
- Application ID: `com.shahriar.st25dv_nfc`
- Minimum SDK: Android 12 / API 31
- Target SDK: Android API 36
- Firmware companion: `OptoChip_V2.1_Firmware`
- NFC workflow: NDEF text records containing hexadecimal command and response data

The Android protocol table is implemented in `app/src/main/java/com/shahriar/st25dv_nfc/nfc/protocol/`. The lower-level NFC reading and writing helpers are implemented in `app/src/main/java/com/shahriar/st25dv_nfc/nfc/`.

## NFC Command Protocol

The command and response format used by the app is documented in [COMMAND_PROTOCOL.md](COMMAND_PROTOCOL.md). The same protocol is used by the OptoChip V2.1 firmware so that the app and MCU firmware stay aligned.

## Requirements

- Android Studio with a compatible Android Gradle Plugin setup.
- NFC-capable Android phone.
- NFC enabled in Android settings.
- OptoChip hardware running compatible OptoChip V2.1 firmware.

## Build

Open this folder in Android Studio and build the `app` module.

From a terminal:

```powershell
.\gradlew.bat :app:assembleDebug
```

To run local unit tests:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## Extra Notes

- The app expects firmware-compatible hexadecimal command and response text.
- Keep the phone steady on the NFC tag during write/read command exchange.
- Firmware-side command behavior, scheduler limits, LED limits, and response formats should be kept in sync with `COMMAND_PROTOCOL.md`.

## License

This project is licensed under the Apache License 2.0. See the LICENSE file for details.
